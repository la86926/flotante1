<p align="center"><img src="logo.svg" width="96" alt="VelocidadYT de L"></p>

# VelocidadYT de L

App Android con un botón flotante para subir o bajar la velocidad de los videos en la app oficial de YouTube, sin entrar al menú.

- Aparece solo cuando hay un video en YouTube; se oculta al salir.
- `−` / `+` cambian de 0.25x en 0.25x (de 0.25x a 4x; hasta donde tu YouTube lo permita).
- Cada video empieza en burbuja.
- Gira con el teléfono. El cambio de velocidad usa el menú de YouTube lo más rápido posible; si vuelves a tocar, se ajusta en el mismo menú.
- Foto del frame y Foto del frame con tiempo (barra, reproducir/pausa, volumen y tiempo): se guardan en Imágenes/VelocidadYT de L (Android 11 o más).
- Tocar el número vuelve a 1x. `⌄` lo minimiza en una burbuja. Ambos se arrastran con el dedo.
- Botón de portada (ícono de libro): guarda la portada del video en la misma carpeta, con "(portada)" al final del nombre.
- Segunda fila: ⏮ volver al inicio, retroceder o adelantar 5, 10, 15, 20, 30 y 60 segundos, y ⏭ siguiente video.
- Tercera fila: tiempo transcurrido / total y nombre de la sección del video; su botón despliega todas las secciones para saltar a cualquiera.
- Arrastra la burbuja a un borde y se esconde como pestaña con flecha; tócala o jálala para traerla de vuelta.
- Al empezar otro video, el número vuelve a la velocidad con la que YouTube lo arranca.
- Si lo cierras, una notificación permite volver a mostrarlo.
- `×` lo quita: *Próximo video* (vuelve en el siguiente video) o *Al reabrir YouTube*.

## Instalar

1. Descarga **VelocidadYT.apk** desde [Releases](https://github.com/la86926/flotante1/releases/latest) e instálalo.
2. Abre la app y activa los dos permisos (Accesibilidad y Acceso a notificaciones).
3. Si Android bloquea el interruptor: Información de la app → ⋮ → *Permitir ajustes restringidos*.

## Safari en iPad

La misma burbuja para YouTube en Safari, con la app gratuita [Userscripts](https://apps.apple.com/app/userscripts/id1463298887).

1. Instala Userscripts y actívala en Ajustes → Apps → Safari → Extensiones, con permiso para youtube.com.
2. Abre en Safari [VelocidadYT.user.js](https://raw.githubusercontent.com/la86926/flotante1/main/safari/VelocidadYT.user.js), toca la extensión Userscripts e instala.
3. Mira YouTube en Safari, no en la app de YouTube.

La prueba en un iPad simulado está en la rama `safari-prueba`.

## Cómo se prueba

Cada cambio se compila y se prueba en emuladores Android 11 y 14 con una "YouTube de prueba" (`android-app/fakeyt`) que imita el menú de velocidad. Solo si pasa la prueba se publica el APK.

Sin los secretos `ANDROID_KEYSTORE_B64` / `ANDROID_KEYSTORE_PASSWORD` / `ANDROID_KEY_ALIAS` se firma con una clave de prueba: para instalar una versión nueva hay que desinstalar la anterior.
