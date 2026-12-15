#!/usr/bin/env bash
# Prueba de punta a punta en un emulador Android real:
#   app VelocidadYT de L  +  "YouTube de prueba" (imita el menú de velocidad de YouTube).
# Uso: bash ci/emulator-test.sh <VelocidadYT.apk> <fakeyt.apk> <carpeta-salida>
set -uo pipefail

APP="$1"; FAKE="$2"; OUT="${3:-shots}"
mkdir -p "$OUT"
# Guarda toda la salida de la prueba y, pase lo que pase, el registro al terminar.
exec > >(tee -a "$OUT/salida.txt") 2>&1
trap 'kill $SRV 2>/dev/null; adb logcat -d -v brief -s VYT:I FAKEYT:I > "$OUT/logcat.txt" 2>/dev/null; adb logcat -d -v brief AndroidRuntime:E "*:S" > "$OUT/crash.txt" 2>/dev/null' EXIT
echo "inicio $(date -u)"
YT=com.google.android.youtube
PASS=0

shot() { adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true; }
MARK=0
COVER=0
# Todo el registro (no se borra nunca; cada paso deja una marca).
alllogs() { adb logcat -d -v brief -s VYT:I FAKEYT:I; }
# Solo lo ocurrido desde la última marca.
logs() { alllogs | awk -v m="VYT_MARK_$MARK" 'f; index($0, m) {f=1}'; }
save_logs() { alllogs > "$OUT/logcat.txt"; }
fail() {
  echo "::error::FALLO: $*"
  echo "FALLO: $*" > "$OUT/resultado.txt"
  save_logs
  adb logcat -d -v brief AndroidRuntime:E '*:S' >> "$OUT/crash.txt" || true
  adb logcat -d -v brief -t 3000 > "$OUT/logcat-completo.txt" || true
  adb shell dumpsys accessibility > "$OUT/dumpsys-accessibility.txt" 2>&1 || true
  adb shell settings get secure enabled_accessibility_services > "$OUT/a11y-settings.txt" 2>&1 || true
  adb shell dumpsys window windows > "$OUT/dumpsys-window.txt" 2>&1 || true
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1 || true
  shot "fallo"
  exit 1
}
ok() { PASS=$((PASS+1)); echo "✔ $*"; }
clear_logs() {
  MARK=$((MARK+1))
  adb shell log -p i -t VYT "VYT_MARK_$MARK"
  local i; for ((i=0; i<20; i++)); do alllogs | grep -q "VYT_MARK_$MARK" && return 0; sleep 0.1; done
}
wait_for() { # patrón, segundos
  local pat="$1" t="${2:-20}" i
  for ((i=0; i<t*4; i++)); do
    if logs | grep -qE "$pat"; then return 0; fi
    sleep 0.25
  done
  return 1
}
last() { logs | grep -E "$1" | tail -1; }
last_any() { alllogs | grep -E "$1" | tail -1; }
xy() { echo "$2" | grep -oE "$1=[0-9]+,[0-9]+" | head -1 | cut -d= -f2 | tr ',' ' '; }
tap() { adb shell input tap "$1" "$2"; }
no_decoys() {
  if logs | grep -qE "FAKEYT (decoy|pause|seek[^_]|seek$|wrong)"; then
    fail "tocó algo que no debía: $(logs | grep -E 'FAKEYT (decoy|pause|seek[^_]|seek$|wrong)' | head -3)"
  fi
}
menus_closed() {
  sleep 1
  local d; d=$(last "FAKEYT dialogs=")
  [[ -z "$d" || "$d" == *"dialogs=0"* ]] || fail "quedó un menú abierto ($d)"
}
read_pos() {
  local i; for ((i=0; i<32; i++)); do alllogs | grep -q "VYT_POS mode=expanded" && break; sleep 0.25; done
  sleep 0.3
  local P; P=$(last_any "VYT_POS mode=expanded")
  [[ -n "$P" ]] || fail "no se publicó la posición de los botones"
  read -r MX MY <<<"$(xy minus "$P")"
  read -r LX LY <<<"$(xy label "$P")"
  read -r PX PY <<<"$(xy plus "$P")"
  read -r NX NY <<<"$(xy min "$P")"
  read -r CX CY <<<"$(xy close "$P")"
  read -r FX FY <<<"$(xy shot "$P")"
  read -r GX GY <<<"$(xy shott "$P")"
  read -r KX KY <<<"$(xy cover "$P")"
  read -r M5X M5Y <<<"$(xy m5 "$P")"
  read -r P10X P10Y <<<"$(xy p10 "$P")"
  read -r QX QY <<<"$(xy list "$P")"
  read -r SX SY <<<"$(xy start "$P")"
  read -r XX XY <<<"$(xy next "$P")"
}
# El menú de YouTube debe abrirse y cerrarse SIEMPRE con la cubierta puesta (que no se vea).
cover_ok() {
  logs | grep -E "VYT_COVER (on|off)|FAKEYT dialogs=" | awk '
    /VYT_COVER on/  { c=1; ons++ }
    /VYT_COVER off/ { c=0 }
    /dialogs=[1-9]/ { opened++; if (!c) bad=1 }
    /dialogs=0/     { if (!c) bad=1 }
    END { if (ons==0 || opened==0 || bad || c) exit 1 }' \
    || fail "el menú de YouTube se vio (no estaba tapado): $(logs | grep -E 'VYT_COVER|dialogs=' | tr '\n' ' ')"
}
# Si está en burbuja, la toca para abrir los controles.
expand() {
  sleep 0.6
  local P; P=$(last_any "VYT_POS mode=")
  if [[ "$P" == *"mode=bubble"* ]]; then
    local X Y; read -r X Y <<<"$(xy bubble "$P")"
    clear_logs
    tap "$X" "$Y"
    wait_for "VYT_MODE expanded" 5 || fail "tocar la burbuja no abrió los controles"
    wait_for "VYT_POS mode=expanded" 5 || fail "sin posición tras abrir la burbuja"
  fi
}
EXTRA=0
# Tras una ráfaga de toques: si alguno no se registró en el botón, se repite (y se cuenta).
ensure_target() { # objetivo, X, Y
  local goal="$1" i cur
  for i in 1 2 3 4; do
    sleep 1
    cur=$(last_any "VYT_STEP target=" | grep -oE 'target=[0-9.]+' | cut -d= -f2)
    [[ "$cur" == "$goal" ]] && return 0
    EXTRA=$((EXTRA+1))
    echo "toque no registrado (va en $cur, esperado $goal): se repite"
    { echo "--- esperado $goal, va en $cur"; adb logcat -d -v time -s InputDispatcher:* VYT:I FAKEYT:I | tail -60; } >> "$OUT/toques-perdidos.txt"
    tap "$2" "$3"
  done
}
last_state_is() {
  local st; st=$(last "VYT_STATE overlay=")
  [[ "$st" == *"overlay=$1"* ]]
}
expect_speed() { # objetivo con 2 decimales, segundos
  local s="$1" t="${2:-25}"
  wait_for "VYT_APPLY target=$s result=$s ok=true" "$t" || fail "no llegó a ${s}x  [$(last VYT_APPLY)]"
  local f; f=$(last "FAKEYT speed=")
  [[ "$f" == *"speed=$s"* ]] || fail "YouTube de prueba quedó en otra velocidad: $f (esperado $s)"
  no_decoys
  menus_closed
  if [[ $COVER == 1 ]]; then cover_ok; elif logs | grep -q "VYT_COVER on"; then fail "tapó el menú con la opción apagada"; fi
}

echo "== Instalación"
adb install -r "$APP" || fail "no se pudo instalar VelocidadYT de L"
adb install -r "$FAKE" || fail "no se pudo instalar la YouTube de prueba"
adb logcat -G 16M || true
adb logcat -c
clear_logs
adb shell cmd notification allow_listener com.luis.velyt/com.luis.velyt.MediaListener || true
adb shell pm grant com.luis.velyt android.permission.POST_NOTIFICATIONS 2>/dev/null || true
# Servidor local que imita las páginas de YouTube (búsqueda y video con secciones)
python3 -m http.server 8765 --directory "$(dirname "$0")/yt" >/dev/null 2>&1 </dev/null &
SRV=$!
sleep 1
adb shell settings put secure enabled_accessibility_services com.luis.velyt/com.luis.velyt.SpeedService
adb shell settings put secure accessibility_enabled 1
wait_for "VYT_READY" 30 || fail "el servicio de accesibilidad no arrancó"
ok "app instalada y servicio activo"
adb shell am start -W -n com.luis.velyt/.MainActivity --es yt_base http://10.0.2.2:8765 >/dev/null
sleep 1
adb shell input keyevent KEYCODE_HOME
sleep 1

echo "== 1. Sin video: no debe aparecer"
adb shell am start -W -n $YT/com.test.fakeyt.HomeActivity >/dev/null
sleep 5
logs | grep -q "overlay=shown" && fail "el botón apareció sin ningún video"
shot 01-inicio-sin-boton
ok "en el inicio (sin video) el botón no aparece"

echo "== 2. Al abrir un video: aparece solo"
clear_logs
adb shell am start -W -n $YT/com.test.fakeyt.PlayerActivity >/dev/null
wait_for "VYT_STATE overlay=shown" 15 || fail "el botón no apareció al reproducir el video"
[[ "$(last 'VYT_STATE overlay=shown')" == *"mode=bubble"* ]] || fail "el video no empezó en burbuja"
sleep 0.5
shot 02-video-con-burbuja
expand
read_pos
ok "con video aparece en burbuja, y al tocarla se abren los controles"

echo "== 2c. Sin tapar (por defecto): + y −"
clear_logs
tap "$PX" "$PY"
expect_speed 1.25
clear_logs
tap "$MX" "$MY"
expect_speed 1.00
ok "sin tapar: cambia la velocidad sin poner nada encima"

echo "== 3. + una vez → 1.25x (valor rápido del panel)"
clear_logs
tap "$PX" "$PY"
expect_speed 1.25
ok "1.25x aplicado ($(last VYT_APPLY | grep -oE 'ms=[0-9]+'))"

echo "== 4. + seis veces seguidas → 2.75x (barra del panel)"
clear_logs
for i in 1 2 3 4 5 6; do tap "$PX" "$PY"; sleep 0.15; done
ensure_target 2.75 "$PX" "$PY"
expect_speed 2.75 35
shot 03-275x
ok "2.75x aplicado"

echo "== 5. + seis veces más → tope 4x"
clear_logs
for i in 1 2 3 4 5 6; do tap "$PX" "$PY"; sleep 0.15; done
ensure_target 4.00 "$PX" "$PY"
expect_speed 4.00 35
ok "4x aplicado (no pasa de 4x)"

echo "== 6. − quince veces → mínimo 0.25x"
clear_logs
for i in $(seq 1 15); do tap "$MX" "$MY"; sleep 0.15; done
ensure_target 0.25 "$MX" "$MY"
expect_speed 0.25 40
ok "0.25x aplicado"

echo "== 7. Tocar el número → vuelve a 1x"
clear_logs
tap "$LX" "$LY"
expect_speed 1.00
ok "volvió a 1x"

echo "== 8. Minimizar → burbuja, arrastrar, abrir"
clear_logs
tap "$NX" "$NY"
wait_for "VYT_MODE bubble" 5 || fail "no se minimizó"
wait_for "VYT_POS mode=bubble" 5 || fail "no se publicó la posición de la burbuja"
read -r BX BY <<<"$(xy bubble "$(last 'VYT_POS mode=bubble')")"
shot 04-burbuja
read -r SW SH <<<"$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr 'x' ' ')"
TX=$((BX > SW / 2 ? BX - SW / 3 : BX + SW / 3)); TY=$((BY < SH / 2 ? BY + SH / 4 : BY - SH / 4))
echo "pantalla ${SW}x${SH}: arrastrar burbuja $BX,$BY → $TX,$TY"
adb shell input swipe "$BX" "$BY" "$TX" "$TY" 600
wait_for "VYT_MOVED" 5 || fail "la burbuja no se pudo arrastrar"
logs | grep -q "VYT_MODE expanded" && fail "arrastrar no debe abrir la burbuja"
sleep 0.5
read -r B2X B2Y <<<"$(xy bubble "$(last 'VYT_POS mode=bubble')")"
DX=$(( B2X - BX )); DY=$(( B2Y - BY ))
(( ${DX#-} > SW / 5 && ${DY#-} > SH / 6 )) || fail "la burbuja no se movió lo suficiente ($BX,$BY → $B2X,$B2Y)"
shot 05-burbuja-movida
tap "$B2X" "$B2Y"
wait_for "VYT_MODE expanded" 5 || fail "tocar la burbuja no abrió los controles"
ok "minimizar, arrastrar y volver a abrir funcionan"

echo "== 8b. Esconder en el borde: pestaña, subir/bajar y volver"
clear_logs
read_pos
tap "$NX" "$NY"
wait_for "VYT_POS mode=bubble" 5 || fail "no se minimizó"
read -r BX BY <<<"$(xy bubble "$(last 'VYT_POS mode=bubble')")"
adb shell input swipe "$BX" "$BY" $((SW-2)) "$BY" 500
wait_for "VYT_MODE dock" 5 || fail "la burbuja no se escondió en el borde derecho"
wait_for "VYT_POS mode=dock" 5 || fail "sin posición de la pestaña"
D=$(last "VYT_POS mode=dock"); read -r DX DY <<<"$(xy dock "$D")"
[[ "$D" == *"side=right"* ]] && (( DX > SW - SW/8 )) || fail "la pestaña no quedó en el borde derecho: $D"
sleep 0.4
shot 05b-escondido-en-el-borde
clear_logs
DY2=$((DY > SH/2 ? DY - SH/5 : DY + SH/5))
adb shell input swipe "$DX" "$DY" "$DX" "$DY2" 500
wait_for "VYT_MOVED" 5 || fail "la pestaña no se pudo subir/bajar"
wait_for "VYT_POS mode=dock" 5 || fail "la pestaña dejó de estar escondida al moverla"
read -r D2X D2Y <<<"$(xy dock "$(last 'VYT_POS mode=dock')")"
DD=$((D2Y - DY)); (( ${DD#-} > SH/8 )) || fail "la pestaña no se movió en vertical ($DY → $D2Y)"
logs | grep -q "VYT_MODE bubble" && fail "subir/bajar la pestaña no debe sacarla"
clear_logs
tap "$D2X" "$D2Y"
wait_for "VYT_MODE bubble" 5 || fail "tocar la pestaña no devolvió la burbuja"
wait_for "VYT_POS mode=bubble" 5 || fail "sin posición de la burbuja"
read -r BX BY <<<"$(xy bubble "$(last 'VYT_POS mode=bubble')")"
(( BX > SW/2 && BX < SW )) || fail "la burbuja no volvió junto al borde derecho ($BX)"
clear_logs
adb shell input swipe "$BX" "$BY" 2 "$BY" 600
wait_for "VYT_MODE dock" 5 || fail "no se escondió en el borde izquierdo"
wait_for "VYT_POS mode=dock" 5 || fail "sin posición de la pestaña izquierda"
D=$(last "VYT_POS mode=dock"); read -r DX DY <<<"$(xy dock "$D")"
[[ "$D" == *"side=left"* ]] || fail "la pestaña no quedó en el borde izquierdo: $D"
clear_logs
adb shell input swipe "$DX" "$DY" $((DX + SW/3)) "$DY" 400
wait_for "VYT_MODE bubble" 5 || fail "jalar la pestaña hacia adentro no devolvió la burbuja"
wait_for "VYT_POS mode=bubble" 5 || fail "sin posición de la burbuja"
read -r BX BY <<<"$(xy bubble "$(last 'VYT_POS mode=bubble')")"
tap "$BX" "$BY"
wait_for "VYT_MODE expanded" 5 || fail "la burbuja no abrió los controles después de volver"
no_decoys
ok "se esconde en los dos bordes, la pestaña sube/baja y vuelve al tocarla o jalarla"

echo "== 9. Con los controles reabiertos, + sigue funcionando"
clear_logs
read_pos
tap "$PX" "$PY"
expect_speed 1.25
shot 06-tras-reabrir
ok "funciona después de mover y reabrir"

echo "== 9b. Foto del frame y foto con tiempo"
adb shell rm -rf "/sdcard/Pictures/VelocidadYT\ de\ L" >/dev/null 2>&1
clear_logs
read_pos
tap "$FX" "$FY"
wait_for "VYT_SHOT ok" 12 || fail "no se guardó la foto del frame ($(last 'VYT_SHOT'))"
N1=$(last "VYT_SHOT ok")
[[ "$N1" == *"Video 1 "*".png"* && "$N1" != *"(con tiempo)"* ]] || fail "nombre inesperado: $N1"
wait_for "VYT_STATE overlay=shown" 5 || fail "el botón no volvió después de la foto"
sleep 1.5
clear_logs
read_pos
tap "$GX" "$GY"
wait_for "VYT_SHOT ok" 12 || fail "no se guardó la foto con tiempo ($(last 'VYT_SHOT'))"
N2=$(last "VYT_SHOT ok")
[[ "$N2" == *"(con tiempo).png"* ]] || fail "el nombre no termina en (con tiempo): $N2"
sleep 1
mkdir -p "$OUT/fotos"
adb shell ls "/sdcard/Pictures/VelocidadYT\ de\ L/" > "$OUT/fotos.txt" 2>&1
[[ $(grep -c "\.png" "$OUT/fotos.txt") -ge 2 ]] || fail "las fotos no están en Imágenes/VelocidadYT de L: $(cat "$OUT/fotos.txt")"
adb pull "/sdcard/Pictures/VelocidadYT de L/." "$OUT/fotos/" >/dev/null 2>&1 || true
no_decoys
ok "fotos guardadas: $(echo "$N1" | grep -oE 'size=[0-9x]+') y con tiempo"

echo "== 9c. Portada del video"
clear_logs
read_pos
tap "$KX" "$KY"
wait_for "VYT_PORTADA ok" 12 || fail "no se guardó la portada ($(last 'VYT_PORTADA'))"
N3=$(last "VYT_PORTADA ok")
[[ "$N3" == *"(portada).png"* && "$N3" == *"src=sesion"* ]] || fail "portada inesperada: $N3"
sleep 1
adb shell ls "/sdcard/Pictures/VelocidadYT\ de\ L/" | grep -q "(portada).png" || fail "la portada no está en la carpeta de fotos"
no_decoys
ok "portada guardada ($(echo "$N3" | grep -oE 'size=[0-9x]+'))"

echo "== 9d. Tiempo real, saltos y secciones"
wait_for_any() { local i; for ((i=0; i<$2*4; i++)); do alllogs | grep -qE "$1" && return 0; sleep 0.25; done; return 1; }
wait_for_any "VYT_CHAPTERS n=4 src=capitulos id=abcdefghijk" 20 || fail "no cargó las secciones ($(last_any VYT_CHAPTERS))"
sleep 1
clear_logs
adb shell input keyevent KEYCODE_HOME >/dev/null; sleep 0.3
adb shell am start -W -n $YT/com.test.fakeyt.PlayerActivity >/dev/null
wait_for "VYT_STATE overlay=shown" 10 || true
expand
read_pos
P=$(last_any "VYT_POS mode=expanded")
[[ "$P" =~ time=[0-9]+:[0-9]{2}/10:00 ]] || fail "el tiempo no tiene la forma transcurrido/total: $P"
PR=$(echo "$P" | grep -oE 'prog=[0-9.]+' | cut -d= -f2)
python3 -c "import sys; p=float('$PR' or 0); sys.exit(0 if 0.15 < p < 0.4 else 1)" || fail "la barra de avance no corresponde al tiempo ($PR): $P"
[[ -n "$QX" ]] || fail "no aparece el botón de secciones: $P"
clear_logs
tap "$QX" "$QY"
wait_for "VYT_LIST open" 5 || fail "el botón no abrió la lista de secciones"
sleep 0.6
read -r HX HY <<<"$(xy ch2 "$(last_any 'VYT_POS mode=expanded')")"
[[ -n "$HX" ]] || fail "no se ve la lista de secciones: $(last_any 'VYT_POS mode=expanded')"
shot 06b-secciones
clear_logs
tap "$HX" "$HY"
wait_for "FAKEYT seek_to=180000" 5 || fail "tocar 'Segunda parte' no llevó a 3:00 ($(last 'FAKEYT seek_to'))"
sleep 1
read_pos
P=$(last_any "VYT_POS mode=expanded")
[[ "$P" == *"lista=open"* ]] || fail "la lista se cerró al elegir una sección"
clear_logs
tap "$M5X" "$M5Y"
wait_for "FAKEYT seek_to=" 5 || fail "−5 no retrocedió"
S=$(last "FAKEYT seek_to=" | grep -oE '[0-9]+$')
(( S >= 174000 && S <= 179000 )) || fail "−5 llevó a $S (esperado cerca de 175000)"
clear_logs
tap "$P10X" "$P10Y"
wait_for "FAKEYT seek_to=" 5 || fail "+10 no adelantó"
S2=$(last "FAKEYT seek_to=" | grep -oE '[0-9]+$')
(( S2 >= S + 9000 && S2 <= S + 12000 )) || fail "+10 llevó a $S2 (desde $S)"
ok "tiempo transcurrido/total, −5 y +10 funcionan, y elegir una sección lleva a su inicio sin cerrar la lista"

echo "== 9e. La lista sigue abierta tras minimizar y volver; solo su botón la cierra"
clear_logs
read_pos
tap "$NX" "$NY"
wait_for "VYT_POS mode=bubble" 5 || fail "no se minimizó"
read -r BX BY <<<"$(xy bubble "$(last 'VYT_POS mode=bubble')")"
clear_logs
tap "$BX" "$BY"
wait_for "VYT_POS mode=expanded" 5 || fail "la burbuja no abrió los controles"
sleep 0.4
P=$(last_any "VYT_POS mode=expanded")
[[ "$P" == *"lista=open"* ]] || fail "al volver de la burbuja la lista no estaba abierta: $P"
[[ "$P" =~ section=(Primera|Segunda)_parte ]] || fail "no muestra el nombre de la sección actual: $P"
read_pos
clear_logs
tap "$QX" "$QY"
wait_for "VYT_LIST closed" 5 || fail "el botón no cerró la lista"
ok "la lista se conserva al minimizar y se oculta solo con su botón"

echo "== 9f. Volver al inicio y siguiente video"
clear_logs
read_pos
tap "$SX" "$SY"
wait_for "FAKEYT seek_to=0" 5 || fail "⏮ no volvió al inicio ($(last 'FAKEYT seek_to'))"
clear_logs
tap "$XX" "$XY"
wait_for "FAKEYT skip_next" 5 || fail "⏭ no pasó al siguiente video ($(last 'VYT_NEXT'))"
no_decoys
ok "⏮ vuelve al inicio y ⏭ pasa al siguiente video"

echo "== 9g. Deslizar el círculo de la barra para moverse por el video"
clear_logs
read_pos
P=$(last_any "VYT_POS mode=expanded")
read -r BLX BLY <<<"$(xy barL "$P")"
read -r BRX BRY <<<"$(xy barR "$P")"
[[ -n "$BLX" && -n "$BRX" ]] || fail "no se ubicó la barra: $P"
X0=$((BLX + (BRX-BLX)/10)); X1=$((BLX + (BRX-BLX)*7/10))
adb shell input swipe "$X0" "$BLY" "$X1" "$BLY" 1500
wait_for "FAKEYT seek_to=" 6 || fail "deslizar la barra no movió el video"
S=$(last "FAKEYT seek_to=" | grep -oE '[0-9]+$')
(( S >= 390000 && S <= 450000 )) || fail "la barra llevó a $S (esperado cerca de 420000)"
N=$(logs | grep -c "VYT_SCRUB preview=")
(( N >= 3 )) || fail "el reloj no mostró el tiempo mientras se deslizaba ($N)"
logs | grep "VYT_SCRUB preview=" | grep -qE "preview=[0-9]+:[0-9]{2}/10:00" || fail "el reloj de la vista previa no tiene la forma transcurrido/total"
logs | grep -q "VYT_MOVED" && fail "deslizar la barra movió el panel"
no_decoys
ok "la barra se desliza, el reloj muestra el punto elegido y el video salta ahí ($S ms)"

echo "== 10. X → tocar fuera cancela"
clear_logs
read_pos
tap "$CX" "$CY"
wait_for "VYT_MODE close" 5 || fail "la X no abrió las opciones"
wait_for "VYT_POS mode=close" 5 || fail "no se publicó la posición de las opciones"
P=$(last "VYT_POS mode=close")
read -r OX OY <<<"$(xy next "$P")"
read -r RX RY <<<"$(xy reopen "$P")"
shot 07-x-opciones
tap 8 30
wait_for "VYT_MODE expanded" 5 || fail "tocar fuera no cerró las opciones"
no_decoys
ok "la X muestra las dos opciones y tocar fuera las cancela"

echo "== 11. X → Próximo video"
clear_logs
read_pos
tap "$CX" "$CY"
wait_for "VYT_POS mode=close" 5 || fail "no se abrieron las opciones"
P=$(last "VYT_POS mode=close"); read -r OX OY <<<"$(xy next "$P")"
tap "$OX" "$OY"
wait_for "VYT_DISMISS video" 5 || fail "Próximo video no respondió"
sleep 3
last_state_is hidden || fail "el botón no se quitó con Próximo video"
shot 08-cerrado-este-video
clear_logs
adb shell am start -W -n $YT/com.test.fakeyt.PlayerActivity --es video "Video 2" >/dev/null
wait_for "VYT_RESTORE otro_video" 10 || fail "no detectó el video nuevo"
wait_for "VYT_NEWVIDEO speed=1.00" 5 || fail "no actualizó el número a la velocidad del video nuevo"
wait_for "VYT_STATE overlay=shown" 10 || fail "no reapareció en el video siguiente"
[[ "$(last 'VYT_STATE overlay=shown')" == *"mode=bubble"* ]] || fail "el video siguiente no empezó en burbuja"
ok "Próximo video: se oculta y vuelve (en burbuja) en el siguiente video"

echo "== 11b. Cerrado con la X → la notificación lo devuelve"
clear_logs
expand
read_pos
tap "$CX" "$CY"
wait_for "VYT_POS mode=close" 5 || fail "no se abrieron las opciones"
P=$(last "VYT_POS mode=close"); read -r OX OY <<<"$(xy next "$P")"
tap "$OX" "$OY"
wait_for "VYT_DISMISS video" 5 || fail "Próximo video no respondió"
wait_for "VYT_NOTIF on" 5 || fail "no apareció la notificación para volver a mostrarlo ($(last VYT_NOTIF))"
adb shell dumpsys notification --noredact 2>/dev/null | grep -q "pkg=com.luis.velyt" || fail "la notificación no está en la barra de notificaciones"
sleep 1
last_state_is hidden || fail "el botón no se quitó"
clear_logs
adb shell am broadcast -n com.luis.velyt/.RestoreReceiver >/dev/null
wait_for "VYT_RESTORE notificacion" 5 || fail "la notificación no devolvió el botón"
wait_for "VYT_STATE overlay=shown" 8 || fail "el botón no reapareció tras la notificación"
wait_for "VYT_NOTIF off" 5 || fail "la notificación no se quitó al volver el botón"
ok "al cerrarlo aparece la notificación, y con ella vuelve el botón"

echo "== 12. X → Al reabrir YouTube"
clear_logs
expand
read_pos
tap "$CX" "$CY"
wait_for "VYT_POS mode=close" 5 || fail "no se abrieron las opciones"
P=$(last "VYT_POS mode=close"); read -r RX RY <<<"$(xy reopen "$P")"
tap "$RX" "$RY"
wait_for "VYT_DISMISS reabrir" 5 || fail "Al reabrir YouTube no respondió"
adb shell am start -W -n $YT/com.test.fakeyt.PlayerActivity --es video "Video 3" >/dev/null
sleep 4
last_state_is hidden || fail "reapareció en otro video aunque se eligió Al reabrir YouTube"
clear_logs
adb shell input keyevent KEYCODE_HOME
wait_for "VYT_RESTORE reabrir" 10 || fail "no se reactivó al salir de YouTube"
adb shell am start -W -n $YT/com.test.fakeyt.PlayerActivity >/dev/null
wait_for "VYT_STATE overlay=shown" 10 || fail "no reapareció al reabrir YouTube"
ok "Al reabrir YouTube: sigue oculto en otros videos y vuelve al reabrir YouTube"

echo "== 12b. Horizontal: se reubica, + funciona y el menú se tapa"
clear_logs
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
wait_for "VYT_ROTATED" 10 || fail "el botón no se reubicó al girar"
sleep 1.5
shot 09-horizontal
expand
read_pos
read -r SW SH <<<"$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr 'x' ' ')"
(( PX < (SW > SH ? SW : SH) )) || fail "botón fuera de pantalla en horizontal"
for v in 1.25 1.50; do
  clear_logs
  tap "$PX" "$PY"
  expect_speed $v
done
adb shell settings put system user_rotation 0
wait_for "VYT_ROTATED" 10 || fail "no se reubicó al volver a vertical"
sleep 1
ok "en horizontal funciona"

echo "== 13. Salir de YouTube → desaparece; volver → reaparece"
clear_logs
adb shell input keyevent KEYCODE_HOME
wait_for "VYT_STATE overlay=hidden" 10 || fail "el botón siguió visible fuera de YouTube"
shot 07-fuera-de-youtube
clear_logs
adb shell am start -W -n $YT/com.test.fakeyt.PlayerActivity >/dev/null
wait_for "VYT_STATE overlay=shown" 10 || fail "no reapareció al volver al video"
ok "se oculta fuera de YouTube y reaparece al volver"

echo "== 14. Cerrar el video → desaparece"
clear_logs
adb shell input keyevent KEYCODE_BACK
wait_for "FAKEYT player closed" 10 || fail "no se cerró el video de prueba"
wait_for "VYT_STATE overlay=hidden" 10 || fail "el botón siguió visible después de cerrar el video"
sleep 2
shot 08-video-cerrado
ok "al cerrar el video el botón desaparece"

save_logs
adb logcat -d -v brief AndroidRuntime:E '*:S' > "$OUT/crash.txt" || true
if grep -q "com.luis.velyt" "$OUT/crash.txt"; then fail "hubo un cierre inesperado de la app"; fi
(( EXTRA <= 3 )) || fail "demasiados toques sin registrar: $EXTRA"
echo "TODAS LAS PRUEBAS PASARON ($PASS) toques_repetidos=$EXTRA"
echo "TODAS LAS PRUEBAS PASARON ($PASS) toques_repetidos=$EXTRA" > "$OUT/resultado.txt"
