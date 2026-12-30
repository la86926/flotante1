// ==UserScript==
// @name         VelocidadYT de L
// @description  Botón flotante para YouTube en Safari (iPad): velocidad, fotos del frame, portada, saltos y secciones
// @version      1.0.2
// @author       Luis Anto
// @match        *://www.youtube.com/*
// @match        *://m.youtube.com/*
// @icon         https://raw.githubusercontent.com/la86926/flotante1/main/logo.svg
// @updateURL    https://raw.githubusercontent.com/la86926/flotante1/main/safari/VelocidadYT.user.js
// @downloadURL  https://raw.githubusercontent.com/la86926/flotante1/main/safari/VelocidadYT.user.js
// @grant        none
// @inject-into  content
// @run-at       document-end
// @noframes
// ==/UserScript==

(() => {
  'use strict';
  if (window.top !== window || document.getElementById('velyt-host')) return;

  const MIN = 0.25, MAX = 4, STEP = 0.25;
  const BUBBLE = 56, DOCK_W = 24, DOCK_H = 64;

  // ---------- Preferencias (posición, borde y lista abierta) ----------

  const prefs = {
    get(k, d) { try { const v = localStorage.getItem('velyt.' + k); return v === null ? d : JSON.parse(v); } catch { return d; } },
    set(k, v) { try { localStorage.setItem('velyt.' + k, JSON.stringify(v)); } catch { /* sin almacenamiento */ } },
  };

  // ---------- Construcción sin innerHTML (YouTube lo bloquea) ----------

  function el(tag, cls, text, label) {
    const e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    if (label) { e.setAttribute('aria-label', label); e.setAttribute('role', 'button'); }
    return e;
  }

  const S = (d, w, a = 1) => ({ d, stroke: `rgba(255,255,255,${a})`, w });
  const F = (d, c = '#fff') => ({ d, fill: c });
  const ICONS = {
    chevDown: [S('M6 9.5L12 15.5L18 9.5', 2.4)],
    chevUp: [S('M6 14.5L12 8.5L18 14.5', 2.4)],
    close: [S('M7 7L17 17M17 7L7 17', 2, 0.85)],
    minus: [S('M6 12H18', 2, 0.85)],
    cover: [S('M7 3H19V21H7a3 3 0 0 1 -3 -3V6a3 3 0 0 1 3 -3zM19 7H7a3 2.4 0 0 1 -3 -1.6M7.6 7V21M8 5H16.5M10.6 10.5h5.6v3.6h-5.6z', 1.7)],
    frame: [S('M4 5h16a1 1 0 0 1 1 1v12a1 1 0 0 1 -1 1h-16a1 1 0 0 1 -1 -1v-12a1 1 0 0 1 1 -1z', 1.8),
      F('M8.5 8a1.5 1.5 0 1 1 0 3a1.5 1.5 0 1 1 0 -3z'), F('M5 17l4.5 -5 3 3 2.5 -2.5 4 4.5z')],
    frameTime: [S('M5 2.5h14a1 1 0 0 1 1 1v10a1 1 0 0 1 -1 1h-14a1 1 0 0 1 -1 -1v-10a1 1 0 0 1 1 -1z', 1.6),
      F('M9 5.5a1.3 1.3 0 1 1 0 2.6a1.3 1.3 0 1 1 0 -2.6z'), F('M6 13l3.5 -4 2.5 2.5 2 -2 3.5 3.5z'),
      S('M3 19.5h18', 1.4, 0.6), F('M9 18a1.5 1.5 0 1 1 0 3a1.5 1.5 0 1 1 0 -3z')],
    restart: [F('M5 5h2.4v14H5z'), F('M19 5.2v13.6L8.6 12z')],
    next: [F('M16.6 5H19v14h-2.4z'), F('M5 5.2v13.6L15.4 12z')],
    logo: [F('M5 5L12.4 12L5 19z'), F('M12.4 5L19.8 12L12.4 19z', '#FFB547')],
  };

  function icon(name, size = 24) {
    const NS = 'http://www.w3.org/2000/svg';
    const s = document.createElementNS(NS, 'svg');
    s.setAttribute('viewBox', '0 0 24 24');
    s.setAttribute('width', size);
    s.setAttribute('height', size);
    for (const p of ICONS[name]) {
      const x = document.createElementNS(NS, 'path');
      x.setAttribute('d', p.d);
      x.setAttribute('fill', p.fill || 'none');
      if (p.stroke) {
        x.setAttribute('stroke', p.stroke);
        x.setAttribute('stroke-width', p.w);
        x.setAttribute('stroke-linecap', 'round');
        x.setAttribute('stroke-linejoin', 'round');
      }
      s.append(x);
    }
    return s;
  }

  const CSS = `
    :host { all: initial; position: fixed; inset: 0; z-index: 2147483647; pointer-events: none; display: block; }
    * { box-sizing: border-box; -webkit-user-select: none; user-select: none; -webkit-touch-callout: none;
        -webkit-tap-highlight-color: transparent; touch-action: none; }
    .box { position: absolute; left: 0; top: 0; pointer-events: auto; color: #fff; cursor: pointer;
           font-family: -apple-system, system-ui, sans-serif; line-height: 1; }
    [hidden] { display: none !important; }
    svg { display: block; pointer-events: none; }
    .c { display: flex; align-items: center; justify-content: center; }
    .panel { width: 380px; max-width: calc(100vw - 8px); padding: 5px; border-radius: 26px; background: rgba(28,28,30,.92); }
    .row { display: flex; align-items: center; }
    .r1 { justify-content: space-between; }
    .r1 > * { height: 42px; flex: none; }
    .round { width: 42px; border-radius: 50%; background: rgba(255,255,255,.15); font-size: 24px; }
    .speed { min-width: 52px; padding: 0 4px; font-size: 16px; font-weight: 700; }
    .w38 { width: 38px; } .w42 { width: 42px; } .w36 { width: 36px; }
    .ft { flex-direction: column; }
    .ft span { font-size: 9px; color: rgba(255,255,255,.85); font-variant-numeric: tabular-nums; }
    .r1 > .sep { width: 1px; height: 24px; background: rgba(255,255,255,.2); margin: 0 2px 0 4px; }
    .r2 { margin-top: 2px; }
    .r2 > * { flex: 1 1 0; height: 34px; font-size: 11.5px; color: rgba(255,255,255,.9); white-space: nowrap; }
    .r2 > .ic { flex-grow: 1.15; }
    .r2 > .mid { flex: none; width: 1px; height: 18px; background: rgba(255,255,255,.2); margin: 0 2px; }
    .bar { position: relative; height: 24px; margin: 0 1px; }
    .bar i { position: absolute; left: 9px; top: 10px; height: 4px; border-radius: 4px; }
    .bar .track { right: 9px; background: rgba(255,255,255,.25); }
    .bar .done { background: #FF0033; min-width: 4px; }
    .bar .thumb { width: 12px; height: 12px; top: 6px; margin-left: -6px; border-radius: 50%; background: #fff; box-shadow: 0 .5px 2px rgba(0,0,0,.4); }
    .bar.on .track, .bar.on .done { top: 9px; height: 6px; }
    .bar.on .thumb { width: 16px; height: 16px; top: 4px; margin-left: -8px; }
    .r3 { padding: 0 2px 0 8px; height: 30px; }
    .time { font: 700 12.5px ui-monospace, Menlo, monospace; white-space: nowrap; }
    .sec { flex: 1 1 0; min-width: 0; padding: 8px 4px 8px 10px; font-size: 12.5px; line-height: 14px; color: rgba(255,255,255,.8);
           white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .sec.dim { opacity: .55; }
    .lst { width: 40px; height: 26px; border-radius: 12px; background: rgba(255,255,255,.15); }
    .chs { margin-top: 4px; max-height: min(200px, 35vh); overflow-y: auto; -webkit-overflow-scrolling: touch;
           overscroll-behavior: contain; touch-action: pan-y; }
    .chs div { padding: 8px 10px; font-size: 13px; line-height: 16px; color: rgba(255,255,255,.9); border-radius: 10px;
               white-space: pre; overflow: hidden; text-overflow: ellipsis; touch-action: pan-y; }
    .chs div.on { background: rgba(255,255,255,.2); font-weight: 700; }
    .r4 { gap: 6px; margin-top: 4px; }
    .r4 > * { flex: 1; height: 32px; border-radius: 12px; background: rgba(255,255,255,.15); }
    :host(:not([fs])) .r4, .chs[hidden] + .r4 { display: none; }
    .spot { position: absolute; inset: 0; pointer-events: auto; background: rgba(0,0,0,.25); }
    .box.pick { animation: pick .7s ease-in-out infinite alternate; }
    @keyframes pick { to { opacity: .45; } }
    .bubble { width: 56px; height: 56px; border-radius: 50%; background: rgba(28,28,30,.92); border: 2px solid rgba(255,255,255,.4);
              font-size: 13px; font-weight: 700; }
    .dock { width: 24px; height: 64px; background: rgba(28,28,30,.92); border: 1.5px solid rgba(255,255,255,.4); font-size: 22px; font-weight: 700; }
    .dock.l { border-radius: 0 14px 14px 0; border-left: 0; }
    .dock.r { border-radius: 14px 0 0 14px; border-right: 0; }
    .card { padding: 10px 14px 14px; border-radius: 18px; background: rgba(28,28,30,.92); width: 190px; }
    .card p { margin: 0; padding: 2px 0 8px 2px; font-size: 12px; color: rgba(255,255,255,.6); }
    .card .opt { padding: 13px 8px; border-radius: 14px; background: rgba(255,255,255,.15); font-size: 15px; font-weight: 700; white-space: nowrap; }
    .card .opt + .opt { margin-top: 8px; }
    .back { width: 36px; height: 36px; border-radius: 50%; background: #1B2A4A; }
    .toast { left: 50%; top: auto; bottom: 12%; transform: translateX(-50%); padding: 12px 18px; border-radius: 22px;
             background: rgba(28,28,30,.95); font-size: 15px; white-space: nowrap; }
    .toast.info { pointer-events: none; }
    .toast.ask { font-weight: 700; border: 1.5px solid rgba(255,255,255,.4); }
  `;

  const host = document.createElement('div');
  host.id = 'velyt-host';
  const root = host.attachShadow({ mode: 'open' });
  try {
    const sheet = new CSSStyleSheet();
    sheet.replaceSync(CSS);
    root.adoptedStyleSheets = [sheet];
  } catch {
    const st = document.createElement('style');
    st.textContent = CSS;
    root.append(st);
  }

  // ---------- Vistas: panel, burbuja, pestaña y tarjeta de la X ----------

  const box = el('div', 'box');
  const panel = el('div', 'panel');

  const r1 = el('div', 'row r1');
  const minusB = el('div', 'c round', '−', 'Bajar velocidad');
  const label = el('div', 'c speed', '1x', 'Velocidad (tocar: volver a 1x)');
  const plusB = el('div', 'c round', '+', 'Subir velocidad');
  const shotB = el('div', 'c w38', null, 'Foto del frame');
  shotB.append(icon('frame'));
  const shotTB = el('div', 'c w42 ft', null, 'Foto del frame con tiempo');
  const shotTL = el('span', '', '0:00');
  shotTB.append(icon('frameTime'), shotTL);
  const coverB = el('div', 'c w38', null, 'Portada del video');
  coverB.append(icon('cover'));
  const minB = el('div', 'c w36', null, 'Minimizar');
  minB.append(icon('minus'));
  const closeB = el('div', 'c w36', null, 'Cerrar');
  closeB.append(icon('close'));
  r1.append(minusB, label, plusB, el('div', 'sep'), shotB, shotTB, coverB, el('div', 'sep'), minB, closeB);

  const r2 = el('div', 'row r2');
  const startB = el('div', 'c ic', null, 'Volver al inicio del video');
  startB.append(icon('restart', 20));
  r2.append(startB);
  const jumps = [];
  for (const j of [-60, -30, -20, -15, -10, -5, 5, 10, 15, 20, 30, 60]) {
    if (j === 5) r2.append(el('div', 'mid'));
    const b = el('div', 'c', (j < 0 ? '−' : '+') + Math.abs(j), (j < 0 ? 'Retroceder ' : 'Adelantar ') + Math.abs(j) + ' segundos');
    r2.append(b);
    jumps.push([b, j]);
  }
  const nextB = el('div', 'c ic', null, 'Siguiente video');
  nextB.append(icon('next', 20));
  r2.append(nextB);

  const bar = el('div', 'bar');
  bar.setAttribute('aria-label', 'Barra de avance del video');
  const done = el('i', 'done'), thumb = el('i', 'thumb');
  bar.append(el('i', 'track'), done, thumb);

  const r3 = el('div', 'row r3');
  const timeT = el('div', 'time', '0:00');
  const secT = el('div', 'sec', '');
  const listB = el('div', 'c lst', null, 'Secciones del video');
  r3.append(timeT, secT, listB);
  const chs = el('div', 'chs');
  // A pantalla completa Safari cierra el video si el dedo baja: la lista se recorre con flechas
  const r4 = el('div', 'row r4');
  const upB = el('div', 'c', null, 'Secciones anteriores'), downB = el('div', 'c', null, 'Más secciones');
  upB.append(icon('chevUp', 20));
  downB.append(icon('chevDown', 20));
  r4.append(upB, downB);
  panel.append(r1, r2, bar, r3, chs, r4);

  const bubble = el('div', 'c bubble', '1x', 'Abrir controles de velocidad');
  const dock = el('div', 'c dock', '›', 'Mostrar botón de velocidad');

  const card = el('div', 'card');
  const optNext = el('div', 'c opt', 'Próximo video', 'Próximo video');
  const optReopen = el('div', 'c opt', 'Al reabrir YouTube', 'Al reabrir YouTube');
  card.append(el('p', '', 'Volver a mostrar'), optNext, optReopen);

  const views = { panel, bubble, dock, close: card };
  box.append(panel, bubble, dock, card);
  box.hidden = true;

  // Reemplaza a la notificación de Android: ícono junto a la barra superior de YouTube
  const back = el('div', 'box c back', null, 'Volver a mostrar VelocidadYT');
  back.append(icon('logo', 22));
  back.hidden = true;

  const toastE = el('div', 'box toast');
  toastE.hidden = true;
  const spot = el('div', 'spot'); // recibe el toque que indica dónde poner el botón
  spot.hidden = true;
  root.append(box, back, spot, toastE);

  // Los toques en el botón no deben llegar a YouTube (pausar, abrir enlaces, etc.)
  for (const t of ['click', 'dblclick', 'pointerdown', 'pointerup', 'pointermove', 'pointercancel', 'mousedown', 'mouseup',
    'mousemove', 'touchstart', 'touchmove', 'touchend', 'contextmenu', 'wheel']) {
    host.addEventListener(t, (e) => e.stopPropagation());
  }
  // En el borde, Safari usaría el gesto para retroceder de página
  dock.addEventListener('touchstart', (e) => { if (e.cancelable) e.preventDefault(); }, { passive: false });
  root.addEventListener('gesturestart', (e) => e.preventDefault());

  // ---------- Posición y formas ----------

  let vw = innerWidth, vh = innerHeight;
  let x = prefs.get('x', vw - 250), y = prefs.get('y', Math.round(vh * 0.42));
  let dockSide = prefs.get('dock', 0); // 0 = no, 1 = izquierdo, 2 = derecho
  let mode = dockSide ? 'dock' : 'bubble';
  let shown = false;

  const place = () => { box.style.transform = `translate(${x}px, ${y}px)`; };
  const savePos = () => { prefs.set('x', x); prefs.set('y', y); };
  function clampXY(nx, ny) {
    const w = box.offsetWidth || BUBBLE, h = box.offsetHeight || BUBBLE;
    return [Math.max(0, Math.min(nx, vw - w)), Math.max(0, Math.min(ny, vh - h))];
  }
  function reclamp() {
    if (!shown) return;
    if (mode === 'dock') x = dockSide === 1 ? 0 : vw - DOCK_W;
    [x, y] = clampXY(x, y);
    place();
  }
  function render() {
    for (const k in views) views[k].hidden = k !== mode;
    if (mode === 'dock') {
      dock.className = 'c dock ' + (dockSide === 1 ? 'l' : 'r');
      dock.textContent = dockSide === 1 ? '›' : '‹';
    }
    reclamp();
  }
  function setMode(m) {
    if (m === mode) return;
    const oldW = shown ? box.offsetWidth : 0, prev = mode;
    mode = m;
    for (const k in views) views[k].hidden = k !== mode;
    if (m === 'dock') y += (BUBBLE - DOCK_H) / 2;
    else if (prev === 'dock') {
      x = dockSide === 1 ? 8 : vw - BUBBLE - 8;
      y += (DOCK_H - BUBBLE) / 2;
      dockSide = 0;
      prefs.set('dock', 0);
    } else if (oldW) x += oldW - box.offsetWidth; // mantiene alineado el borde derecho
    render();
    if (m === 'panel') tick();
  }
  function goDock(side) { dockSide = side; prefs.set('dock', side); setMode('dock'); savePos(); }
  function undock() { if (mode === 'dock') { setMode('bubble'); savePos(); } }

  // Al girar el iPad (o entrar a pantalla completa) queda en el mismo lugar relativo
  function resized() {
    const w = innerWidth, h = innerHeight;
    if (w === vw && h === vh) return;
    const bw = box.offsetWidth || BUBBLE, bh = box.offsetHeight || BUBBLE;
    x = (x + bw / 2) / vw * w - bw / 2;
    y = (y + bh / 2) / vh * h - bh / 2;
    vw = w; vh = h;
    reclamp();
    savePos();
  }
  addEventListener('resize', resized);

  // ---------- Arrastrar / tocar ----------

  // En iPad, a pantalla completa, bajar el dedo cierra el video (protección de Safari que la página no puede quitar).
  // Ahí el botón se coloca sin arrastrar: mantener presionado y luego tocar el lugar.
  const inFs = () => host.hasAttribute('fs') && navigator.maxTouchPoints > 0;
  let abortDrag = null, spotT = 0;
  function pickSpot() {
    spot.hidden = false;
    box.classList.add('pick');
    toast('Toca dónde ponerlo');
    clearTimeout(spotT);
    spotT = setTimeout(endPick, 8000);
  }
  function endPick() { clearTimeout(spotT); spot.hidden = true; box.classList.remove('pick'); }
  spot.addEventListener('click', (e) => {
    endPick();
    if (mode === 'dock') setMode('bubble');
    if (mode === 'bubble' && (e.clientX < BUBBLE / 2 || e.clientX > vw - BUBBLE / 2)) {
      y = clampXY(x, e.clientY - BUBBLE / 2)[1];
      return goDock(e.clientX < vw / 2 ? 1 : 2);
    }
    [x, y] = clampXY(e.clientX - box.offsetWidth / 2, e.clientY - box.offsetHeight / 2);
    place();
    savePos();
  });

  /** Toque = acción; mover el dedo = arrastrar el botón completo. */
  function drag(e0, onTap) {
    let sx, sy, ox, oy, moved = false, gone = false, id = null, skipClick = false, holdT = 0;
    e0.addEventListener('pointerdown', (e) => {
      if (id !== null || e.button > 0) return;
      e.stopPropagation();
      id = e.pointerId; sx = e.clientX; sy = e.clientY; ox = x; oy = y;
      moved = gone = skipClick = false;
      try { e0.setPointerCapture(id); } catch { /* puntero ya terminado */ }
      if (onTap) e0.style.opacity = 0.55;
      clearTimeout(holdT);
      if (inFs()) {
        holdT = setTimeout(() => { if (id !== null && !moved) { gone = skipClick = true; e0.style.opacity = ''; pickSpot(); } }, 450);
        // Si Safari cierra la pantalla completa a mitad del gesto, el botón vuelve a donde estaba
        abortDrag = () => {
          if (id === null) return;
          id = null; clearTimeout(holdT); e0.style.opacity = ''; skipClick = true;
          if (mode === 'dock' && ox > 0 && ox < vw - BUBBLE) setMode('bubble');
          x = ox; y = oy; place(); savePos();
        };
      }
    });
    e0.addEventListener('pointermove', (e) => {
      if (e.pointerId !== id || gone) return;
      const dx = e.clientX - sx, dy = e.clientY - sy;
      if (!moved && Math.hypot(dx, dy) > (onTap ? 16 : 8)) {
        moved = skipClick = true;
        clearTimeout(holdT);
        if (inFs()) toast('Mantén presionado para moverlo');
        e0.style.opacity = onTap ? 0.85 : '';
      }
      if (!moved) return;
      if (mode === 'dock') {
        // Escondido: solo sube o baja; un pequeño jalón hacia adentro lo devuelve
        if ((dockSide === 1 ? dx : -dx) > 12 && Math.abs(dx) > Math.abs(dy)) { gone = true; e0.style.opacity = ''; undock(); return; }
        y = clampXY(x, oy + dy)[1];
        place();
        return;
      }
      if (mode === 'bubble') {
        const want = ox + dx, side = want <= 0 && dx < 0 ? 1 : want >= vw - BUBBLE && dx > 0 ? 2 : 0;
        if (side) { gone = true; e0.style.opacity = ''; y = clampXY(x, oy + dy)[1]; goDock(side); return; }
      }
      [x, y] = clampXY(ox + dx, oy + dy);
      place();
    });
    const end = (e) => {
      if (e.pointerId !== id) return;
      id = null;
      clearTimeout(holdT);
      e0.style.opacity = '';
      if (moved) savePos();
      else if (e0 === dock && !gone && e.type === 'pointerup') onTap(); // la pestaña no recibe "click" (se anula el gesto del borde)
    };
    e0.addEventListener('pointerup', end);
    e0.addEventListener('pointercancel', end);
    if (onTap && e0 !== dock) e0.addEventListener('click', () => { if (!skipClick) onTap(); skipClick = false; });
  }

  // ---------- Video de YouTube ----------

  let video = null;
  const $ = (s) => document.querySelector(s);

  function findVideo() {
    let best = null;
    for (const v of document.querySelectorAll('video')) {
      if (v.readyState < 1 || !v.offsetWidth || !v.offsetHeight) continue;
      if (v.closest('#inline-preview-player, #inline-player, ytd-video-preview, ytm-inline-video-player, ytd-channel-video-player-renderer')) continue;
      if (!best || (!v.paused && best.paused)) best = v;
    }
    return best;
  }
  const adShowing = () => !!$('.html5-video-player.ad-showing');
  function videoId() {
    const p = new URLSearchParams(location.search).get('v');
    if (p && location.pathname === '/watch') return p;
    const m = location.pathname.match(/^\/(?:shorts|live)\/([\w-]{11})/);
    if (m) return m[1];
    const a = $('#movie_player a.ytp-title-link'); // minirreproductor
    const q = a && a.href.match(/[?&]v=([\w-]{11})/);
    return q ? q[1] : null;
  }
  const title = () => document.title.replace(/^\(\d+\+?\)\s*/, '').replace(/\s*-\s*YouTube$/, '').trim() || 'YouTube';
  const dur = () => (video && isFinite(video.duration) ? video.duration : -1);

  // ---------- Velocidad ----------

  let target = 1, ytRate = 1, enforcing = false, menuAt = 0, holding = false, fights = [];

  const fmt = (v) => String(Math.round(v * 100) / 100) + 'x';
  function showSpeed() { label.textContent = bubble.textContent = fmt(target); }
  function applyRate() {
    if (!video || !enforcing || adShowing()) return;
    if (Math.abs(video.playbackRate - target) > 0.01) {
      try { video.playbackRate = target; } catch { flash(); }
    }
  }
  function setSpeed(v) {
    target = Math.max(MIN, Math.min(MAX, Math.round(v * 100) / 100));
    enforcing = true;
    fights = [];
    showSpeed();
    applyRate();
  }
  function step(dir) {
    const n = Math.max(MIN, Math.min(MAX, dir > 0
      ? Math.floor(target / STEP + 1e-3) * STEP + STEP
      : Math.ceil(target / STEP - 1e-3) * STEP - STEP));
    if (Math.abs(n - target) < 0.001) return flash();
    setSpeed(n);
  }
  function onRate() {
    evaluate();
    if (!video || adShowing()) return;
    const r = video.playbackRate;
    if (Math.abs(r - target) < 0.01) return;
    if (holding) return; // dejar presionado el video = 2x momentáneo de YouTube
    const now = Date.now();
    if (enforcing && now - menuAt > 2500) {
      // YouTube repuso su velocidad por su cuenta: se mantiene la elegida
      fights = fights.filter((t) => now - t < 3000);
      fights.push(now);
      if (fights.length < 12) return applyRate();
    }
    enforcing = false; // el cambio lo hizo Luis desde el menú de YouTube
    target = ytRate = r;
    showSpeed();
  }
  document.addEventListener('pointerdown', (e) => {
    const t = e.target;
    if (t === host || !(t instanceof Element)) return;
    if (t.closest('.ytp-popup, .ytp-settings-menu, [role=menu], [role=dialog], [role=listbox], bottom-sheet-container, ytm-menu, .player-controls-top')) menuAt = Date.now();
    else if (t.closest('.html5-video-player, #player-control-container')) holding = true;
  }, true);
  for (const t of ['pointerup', 'pointercancel']) {
    document.addEventListener(t, () => { if (holding) { holding = false; setTimeout(onRate, 400); } }, true);
  }
  document.addEventListener('keydown', (e) => { if (e.key === '<' || e.key === '>') menuAt = Date.now(); }, true);

  function flash() {
    const v = mode === 'bubble' ? bubble : mode === 'dock' ? dock : label;
    v.animate([{ opacity: 0.3 }, { opacity: 1 }], 350);
  }

  // ---------- Tiempo, saltos y siguiente ----------

  function clock(s) {
    if (!(s >= 0)) return '0:00';
    s = Math.floor(s);
    const h = Math.floor(s / 3600), m = Math.floor(s % 3600 / 60), p = (n) => String(n).padStart(2, '0');
    return h ? `${h}:${p(m)}:${p(s % 60)}` : `${m}:${p(s % 60)}`;
  }
  function seekTo(s) {
    if (!video || adShowing()) return flash();
    const d = dur();
    let end = d > 0 ? d - 0.5 : Infinity;
    if (d <= 0 && video.seekable.length) end = video.seekable.end(video.seekable.length - 1); // en vivo
    video.currentTime = Math.max(0, Math.min(s, end));
    setTimeout(tick, 60);
  }
  /** Versión móvil: el último de los botones anterior / siguiente. */
  function mobileNext() {
    const all = document.querySelectorAll('.player-controls-middle .player-middle-controls-prev-next-button, player-middle-controls .player-middle-controls-prev-next-button');
    const b = all[all.length - 1];
    return b && (b.matches('button') ? b : b.querySelector('button') || b);
  }
  function nextVideo() {
    const shorts = location.pathname.startsWith('/shorts');
    const b = shorts
      ? $('#navigation-button-down button')
      : $('#movie_player .ytp-next-button') || mobileNext();
    if (!b || b.getAttribute('aria-disabled') === 'true' || b.disabled) return flash();
    b.click();
  }

  let scrubbing = false;
  function setBar(f) {
    f = Math.max(0, Math.min(1, f || 0));
    done.style.width = `calc((100% - 18px) * ${f})`;
    thumb.style.left = `calc(9px + (100% - 18px) * ${f})`;
  }
  {
    let id = null, f = 0;
    const move = (e) => {
      const r = bar.getBoundingClientRect();
      f = Math.max(0, Math.min(1, (e.clientX - r.left - 9) / Math.max(1, r.width - 18)));
      setBar(f);
      timeT.textContent = clock(f * dur()) + ' / ' + clock(dur());
      showChapterAt(f * dur());
    };
    bar.addEventListener('pointerdown', (e) => {
      e.stopPropagation();
      if (dur() <= 0 || adShowing()) return flash();
      id = e.pointerId;
      try { bar.setPointerCapture(id); } catch { /* puntero ya terminado */ }
      scrubbing = true;
      bar.classList.add('on');
      move(e);
    });
    bar.addEventListener('pointermove', (e) => { if (e.pointerId === id) move(e); });
    const end = (e) => {
      if (e.pointerId !== id) return;
      id = null;
      scrubbing = false;
      bar.classList.remove('on');
      if (e.type === 'pointerup') seekTo(f * dur());
      else tick();
    };
    bar.addEventListener('pointerup', end);
    bar.addEventListener('pointercancel', end);
  }

  // ---------- Secciones ----------

  let chItems = null, chFor = null, chRows = [], chCur = -2, listOpen = prefs.get('lista', false), chRetry = 0;

  function setIcon(b, n) { b.replaceChildren(icon(n)); }
  function setChapters(items, status) {
    chItems = items;
    chCur = -2;
    chRows = (items || []).map((it) => {
      const r = el('div', '', clock(it.t) + '   ' + it.title, it.title);
      r.addEventListener('click', () => seekTo(it.t));
      return r;
    });
    chs.replaceChildren(...chRows);
    secT.textContent = status || '';
    secT.classList.toggle('dim', !!status);
    listB.hidden = !items;
    r4.hidden = !items || items.length < 7;
    setIcon(listB, listOpen ? 'chevUp' : 'chevDown');
    chs.hidden = !(items && listOpen);
    reclamp();
  }
  function showChapterAt(s) {
    if (!chItems) return;
    let i = 0;
    chItems.forEach((c, j) => { if (c.t <= s + 0.3) i = j; });
    if (i === chCur) return;
    chCur = i;
    secT.textContent = chItems[i].title;
    chRows.forEach((r, j) => r.classList.toggle('on', j === i));
    if (listOpen) chs.scrollTo({ top: Math.max(0, chRows[i].offsetTop - chs.offsetTop - 40), behavior: 'smooth' });
  }
  let blind = null;
  function toggleList() {
    if (!chItems) return;
    listOpen = !listOpen;
    prefs.set('lista', listOpen);
    setIcon(listB, listOpen ? 'chevUp' : 'chevDown');
    const from = chs.hidden ? 0 : chs.offsetHeight;
    if (blind) blind.cancel();
    chs.hidden = false;
    const to = listOpen ? chs.offsetHeight : 0;
    // Persiana: la altura cambia suavemente, con un leve desvanecido
    const a = blind = chs.animate([
      { height: from + 'px', opacity: listOpen ? 0.35 : 1 }, { height: to + 'px', opacity: listOpen ? 1 : 0.35 },
    ], { duration: 220, easing: 'cubic-bezier(.2,.7,.3,1)' });
    a.onfinish = () => { blind = null; chs.hidden = !listOpen; reclamp(); };
    if (listOpen) { chCur = -2; showChapterAt(video ? video.currentTime : 0); }
  }

  /** Objeto JSON asignado a una variable en el HTML de YouTube (directo o como texto escapado en la web móvil). */
  function jsonVar(html, name) {
    const re = new RegExp(name + '["\\]]*\\s*=\\s*([{\'])', 'g');
    for (let m; (m = re.exec(html));) {
      const i = m.index + m[0].length - 1;
      try {
        if (m[1] === "'") {
          let j = i + 1;
          while (j < html.length && html[j] !== "'") j += html[j] === '\\' ? 2 : 1;
          return JSON.parse(html.slice(i + 1, j)
            .replace(/\\(?:x([0-9a-f]{2})|u([0-9a-f]{4})|([\s\S]))/gi, (_, a, b, c) => (a || b ? String.fromCharCode(parseInt(a || b, 16)) : c === 'n' ? '\n' : c)));
        }
        for (let j = i, depth = 0, str = false; j < html.length; j++) {
          const c = html[j];
          if (str) { if (c === '\\') j++; else if (c === '"') str = false; continue; }
          if (c === '"') str = true;
          else if (c === '{') depth++;
          else if (c === '}' && !--depth) return JSON.parse(html.slice(i, j + 1));
        }
      } catch { /* se prueba la siguiente aparición */ }
    }
    return null;
  }
  const txt = (o) => (typeof o === 'string' ? o : !o ? '' : o.simpleText || (o.runs || []).map((r) => r.text || '').join('') || o.content || '');
  function secs(s) {
    const m = /\d+(?::\d{1,2}){1,2}/.exec(s || '');
    return m ? m[0].split(':').reduce((t, p) => t * 60 + +p, 0) : -1;
  }
  function parseChapters(html) {
    const data = jsonVar(html, 'ytInitialData');
    for (const key of ['chapterRenderer', 'macroMarkersListItemRenderer']) {
      const out = [];
      (function walk(o, d) {
        if (!o || typeof o !== 'object' || d > 80 || out.length > 300) return;
        const c = !Array.isArray(o) && o[key];
        if (c) {
          const t = c.timeRangeStartMillis >= 0 ? c.timeRangeStartMillis / 1000 : secs(txt(c.timeDescription));
          if (t >= 0) out.push({ t, title: txt(c.title).trim() });
          return;
        }
        for (const k in o) walk(o[k], d + 1);
      })(data, 0);
      const r = clean(out);
      if (r) return r;
    }
    const pr = jsonVar(html, 'ytInitialPlayerResponse');
    const desc = (pr && pr.videoDetails && pr.videoDetails.shortDescription) || '';
    const out = [];
    for (const line of desc.split('\n')) {
      const m = /^\s*(?:[•\-–—*]\s*)?\(?((?:\d{1,2}:)?\d{1,2}:\d{2})\)?\s*[-–—:|.]?\s*(.{1,120})$/.exec(line.trim());
      if (m) out.push({ t: secs(m[1]), title: m[2].trim() });
    }
    return out.length && out[0].t === 0 ? clean(out) : null; // YouTube exige empezar en 0:00
  }
  function clean(list) {
    let last = -1;
    const r = list.filter((c) => c.title && c.t > last && ((last = c.t), true));
    return r.length >= 2 ? r : null;
  }
  async function loadChapters() {
    const id = videoId();
    if (!id || id === chFor || Date.now() < chRetry) return;
    chFor = id;
    setChapters(null, '…');
    try {
      const res = await fetch('/watch?v=' + id, { credentials: 'same-origin' });
      if (!res.ok) throw new Error(res.status);
      const items = parseChapters(await res.text());
      if (chFor !== id) return;
      setChapters(items, items ? '' : 'Sin secciones');
      tick();
    } catch {
      if (chFor !== id) return;
      setChapters(null, 'Sin conexión');
      chFor = null;
      chRetry = Date.now() + 30000;
    }
  }

  // ---------- Fotos y portada ----------

  let toastT = 0;
  function toast(text, onTap) {
    clearTimeout(toastT);
    toastE.textContent = text;
    toastE.className = 'box toast ' + (onTap ? 'ask' : 'info');
    toastE.onclick = onTap ? () => { toastE.hidden = true; onTap(); } : null;
    toastE.hidden = false;
    toastT = setTimeout(() => { toastE.hidden = true; }, onTap ? 12000 : 1800);
  }

  function canvasOf(src, w, h) {
    const c = document.createElement('canvas');
    c.width = w; c.height = h;
    c.getContext('2d', { willReadFrequently: true }).drawImage(src, 0, 0, w, h);
    return c;
  }

  /** Quita franjas negras solo si son parejas (videos o portadas con bandas). */
  function trim(c) {
    const w = c.width, h = c.height, px = c.getContext('2d').getImageData(0, 0, w, h).data;
    const dark = (i) => (px[i] * 3 + px[i + 1] * 6 + px[i + 2]) / 10 <= 14;
    const row = (yy, a, b) => { for (let i = a; i < b; i += 3) if (!dark((yy * w + i) * 4)) return false; return true; };
    const col = (xx, a, b) => { for (let i = a; i < b; i += 3) if (!dark((i * w + xx) * 4)) return false; return true; };
    let t = 0, b = h, l = 0, r = w;
    while (b - t > h * 0.3 && row(t, 0, w)) t++;
    while (b - t > h * 0.3 && row(b - 1, 0, w)) b--;
    if (Math.abs(t - (h - b)) > Math.max(4, h / 50)) { t = 0; b = h; }
    while (r - l > w * 0.3 && col(l, t, b)) l++;
    while (r - l > w * 0.3 && col(r - 1, t, b)) r--;
    if (Math.abs(l - (w - r)) > Math.max(4, w / 50)) { l = 0; r = w; }
    if (!t && !l && b === h && r === w) return c;
    const o = document.createElement('canvas');
    o.width = r - l; o.height = b - t;
    o.getContext('2d').drawImage(c, -l, -t);
    return o;
  }

  /** Barra, punto rojo, reproducir/pausa, volumen y tiempo, como en YouTube. */
  function drawTime(cv, i) {
    const w = cv.width, h = cv.height, c = cv.getContext('2d'), u = Math.max(1, Math.min(h / 100, w / 180)), T = Math.PI * 2;
    const g = c.createLinearGradient(0, h - 24 * u, 0, h);
    g.addColorStop(0, 'rgba(0,0,0,0)');
    g.addColorStop(1, 'rgba(0,0,0,.55)');
    c.fillStyle = g;
    c.fillRect(0, h - 24 * u, w, 24 * u);
    const rr = (a, b, ww, hh, r, col) => {
      r = Math.min(r, ww / 2, hh / 2);
      c.fillStyle = col;
      c.beginPath();
      c.moveTo(a + r, b); c.arcTo(a + ww, b, a + ww, b + hh, r); c.arcTo(a + ww, b + hh, a, b + hh, r);
      c.arcTo(a, b + hh, a, b, r); c.arcTo(a, b, a + ww, b, r);
      c.fill();
    };
    const circ = (a, b, r, col) => { c.fillStyle = col; c.beginPath(); c.arc(a, b, r, 0, T); c.fill(); };
    const poly = (p) => { c.fillStyle = '#fff'; c.beginPath(); p.forEach((q, k) => (k ? c.lineTo(...q) : c.moveTo(...q))); c.closePath(); c.fill(); };
    const m = 2.2 * u, barY = h - 9.8 * u, th = 0.6 * u, frac = i.dur > 0 ? Math.min(1, i.pos / i.dur) : 0, xp = m + (w - 2 * m) * frac;
    rr(m, barY - th / 2, w - 2 * m, th, th / 2, 'rgba(255,255,255,.3)');
    rr(m, barY - th / 2, Math.max(th, xp - m), th, th / 2, '#FF0033');
    circ(xp, barY, 1.2 * u, '#FF0033');

    const r = 3.6 * u, cy = h - 4.4 * u, bg = 'rgba(0,0,0,.45)', cx = m + r;
    circ(cx, cy, r, bg);
    if (i.playing) {
      const bw = 0.22 * r, bh = 0.85 * r;
      rr(cx - 0.3 * r - bw / 2, cy - bh / 2, bw, bh, bw / 3, '#fff');
      rr(cx + 0.3 * r - bw / 2, cy - bh / 2, bw, bh, bw / 3, '#fff');
    } else poly([[cx - 0.32 * r, cy - 0.48 * r], [cx - 0.32 * r, cy + 0.48 * r], [cx + 0.5 * r, cy]]);

    const vx = cx + 2 * r + u, k = 0.4 * r, s = vx - 0.25 * r;
    circ(vx, cy, r, bg);
    poly([[s - k * 1.1, cy - k * 0.45], [s - k * 0.45, cy - k * 0.45], [s + k * 0.25, cy - k * 1.1], [s + k * 0.25, cy + k * 1.1],
      [s - k * 0.45, cy + k * 0.45], [s - k * 1.1, cy + k * 0.45]]);
    c.strokeStyle = '#fff';
    c.lineWidth = 0.45 * u;
    c.lineCap = 'round';
    c.beginPath();
    if (i.muted) {
      const a = s + k, d = k * 0.55;
      c.moveTo(a, cy - d); c.lineTo(a + 2 * d, cy + d); c.moveTo(a, cy + d); c.lineTo(a + 2 * d, cy - d);
    } else {
      const a = s + k * 0.25, A = 50 * Math.PI / 180;
      for (const q of [0.7, 1.35]) { c.moveTo(a + k * q * Math.cos(-A), cy + k * q * Math.sin(-A)); c.arc(a, cy, k * q, -A, A); }
    }
    c.stroke();

    const text = clock(i.pos) + (i.dur > 0 ? ' / ' + clock(i.dur) : '');
    c.font = `${2.7 * u}px -apple-system, system-ui, sans-serif`;
    c.textBaseline = 'middle';
    const pl = vx + r + u, pad = 2.4 * u;
    rr(pl, cy - r, c.measureText(text).width + 2 * pad, 2 * r, r, bg);
    c.fillStyle = '#fff';
    c.fillText(text, pl + pad, cy);
  }

  function fileName(pos, extra) {
    let t = title().replace(/[\\/:*?"<>|\n\r\t]/g, ' ').replace(/\s+/g, ' ').trim();
    t = Array.from(t).slice(0, 60).join('').trim() || 'YouTube';
    if (pos >= 0) {
      const s = Math.floor(pos), h = Math.floor(s / 3600), p = (n) => String(n).padStart(2, '0');
      t += h ? ` ${h}h${p(Math.floor(s % 3600 / 60))}m${p(s % 60)}s` : ` ${Math.floor(s / 60)}m${p(s % 60)}s`;
    }
    return t + extra + '.png';
  }

  /** iPad: hoja de compartir ("Guardar imagen" la deja en Fotos). Mac: descarga directa. */
  async function deliver(canvas, name, msg) {
    const blob = await new Promise((ok) => canvas.toBlob(ok, 'image/png'));
    if (!blob) throw new Error('png');
    const file = new File([blob], name, { type: 'image/png' });
    const download = () => {
      const a = document.createElement('a');
      a.href = URL.createObjectURL(blob);
      a.download = name;
      root.append(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(a.href), 60000);
    };
    if (!navigator.maxTouchPoints || !navigator.canShare || !navigator.canShare({ files: [file] })) { download(); toast(msg); return; }
    try {
      await navigator.share({ files: [file] });
      toast(msg);
    } catch (e) {
      if (e.name === 'AbortError') return; // cerró la hoja sin guardar
      // Safari exige un toque reciente para compartir: se pide uno más
      toast('Tocar para guardar', () => navigator.share({ files: [file] }).then(() => toast(msg), (x) => { if (x.name !== 'AbortError') download(); }));
    }
  }

  let busy = false;
  async function capture(withTime) {
    if (busy || !video || !video.videoWidth) return flash();
    busy = true;
    try {
      const i = { pos: video.currentTime, dur: dur(), playing: !video.paused, muted: video.muted || video.volume === 0 };
      const c = trim(canvasOf(video, video.videoWidth, video.videoHeight));
      if (withTime) drawTime(c, i);
      await deliver(c, fileName(i.pos, withTime ? ' (con tiempo)' : ''), 'Guardada');
    } catch { toast('No se pudo guardar'); }
    busy = false;
  }

  async function getImage(url) {
    try {
      const r = await fetch(url);
      return r.ok ? await createImageBitmap(await r.blob()) : null;
    } catch { return null; }
  }
  async function saveCover() {
    const id = videoId();
    if (busy || !id) return flash();
    busy = true;
    try {
      let img = null;
      for (const q of ['maxresdefault', 'sddefault', 'hqdefault']) {
        img = await getImage(`https://i.ytimg.com/vi/${id}/${q}.jpg`);
        if (img && img.width > 200) break;
        img = null;
      }
      if (!img) toast('Sin portada');
      else await deliver(trim(canvasOf(img, img.width, img.height)), fileName(-1, ' (portada)'), 'Portada guardada');
    } catch { toast('No se pudo guardar'); }
    busy = false;
  }

  // ---------- Mostrar / ocultar ----------

  let hideVideo = false, hideReopen = false, hiddenKey = null, curKey = null, needBubble = true, goneAt = 0, leftAt = 0;

  function dismiss(untilReopen) {
    setMode('panel');
    if (untilReopen) hideReopen = true;
    else { hideVideo = true; hiddenKey = curKey; }
    evaluate();
  }
  function restore() { hideVideo = hideReopen = false; evaluate(); }

  function onVideoEl(v) {
    if (video) video.removeEventListener('ratechange', onRate);
    video = v;
    if (video) { video.addEventListener('ratechange', onRate); applyRate(); }
  }

  function evaluate() {
    const fs = document.fullscreenElement || document.webkitFullscreenElement;
    const parent = fs && fs.tagName !== 'VIDEO' ? fs : document.documentElement;
    if (host.parentNode !== parent) parent.append(host);
    host.toggleAttribute('fs', parent === fs);

    const v = findVideo();
    if (v !== video && v) onVideoEl(v);
    const now = Date.now();
    if (v) goneAt = 0;
    else if (!goneAt) goneAt = now;
    const active = !!v || (shown && now - goneAt < 1500); // margen para que no parpadee
    const key = v ? videoId() || title() : curKey;

    if (v && key !== curKey) {
      // Otro video: vuelve a la velocidad con la que YouTube lo arranca y empieza en burbuja
      if (curKey !== null && enforcing) {
        enforcing = false;
        if (Math.abs(v.playbackRate - ytRate) > 0.01) v.playbackRate = ytRate;
      }
      target = enforcing ? target : ytRate = v.playbackRate;
      showSpeed();
      curKey = key;
      needBubble = true;
    }
    if (hideVideo && key !== hiddenKey) hideVideo = false;
    if (!active) needBubble = true;

    const want = active && !hideVideo && !hideReopen;
    if (want && needBubble) {
      needBubble = false;
      if (mode !== 'dock') setMode('bubble');
    }
    if (want !== shown) {
      shown = want;
      box.hidden = !want;
      if (want) render();
      else if (mode === 'close') mode = 'panel';
    }
    const showBack = active && (hideVideo || hideReopen) && !fs;
    back.hidden = !showBack;
    if (showBack) {
      const e = $('ytd-masthead #end, .mobile-topbar-header .topbar-button-search-button'), r = e && e.getBoundingClientRect();
      const ok = r && r.width && r.left > 60 && r.top >= 0;
      back.style.transform = `translate(${ok ? r.left - 44 : vw - 44}px, ${ok ? r.top + r.height / 2 - 18 : 8}px)`;
    }
  }

  function tick() {
    if (!shown || !video) return;
    if (mode !== 'panel') return;
    loadChapters();
    if (scrubbing) return;
    const p = video.currentTime, d = dur();
    timeT.textContent = clock(p) + (d > 0 ? ' / ' + clock(d) : '');
    shotTL.textContent = clock(p);
    setBar(d > 0 ? p / d : 0);
    showChapterAt(p);
  }

  // ---------- Pantalla completa en la versión móvil ----------

  // En iPad, m.youtube.com manda solo el <video> a pantalla completa y Apple no deja poner nada encima.
  // Aquí se manda el reproductor entero, como hace YouTube en Android; su página ya trae los estilos para eso.
  const fsNow = () => document.fullscreenElement || document.webkitFullscreenElement;
  const pageCss = document.createElement('style');
  pageCss.textContent = `
    html.velyt-fs #player-container-id { position: fixed !important; inset: 0 !important; width: 100% !important; height: 100% !important;
      max-width: none !important; max-height: none !important; margin: 0 !important; background: #000 !important; }
    html.velyt-fs #player-container-id #player { position: absolute !important; inset: 0 !important; width: 100% !important; height: 100% !important;
      max-height: none !important; padding: 0 !important; aspect-ratio: auto !important; }
    html.velyt-fs #player-container-id .html5-video-container { width: 100% !important; height: 100% !important; }
    html.velyt-fs #player-container-id video { width: 100% !important; height: 100% !important; left: 0 !important; top: 0 !important; object-fit: contain !important; }
    html.velyt-fs #player-control-container { position: absolute !important; inset: 0 !important; }`;
  (document.head || document.documentElement).append(pageCss);
  const fsClass = (on) => document.documentElement.classList.toggle('velyt-fs', on);
  let fsNative = false; // si Safari lo rechaza, el siguiente toque usa el modo normal de YouTube
  addEventListener('click', (e) => {
    const b = e.target instanceof Element && e.target.closest('.fullscreen-icon');
    const c = b && document.getElementById('player-container-id');
    if (!c || fsNative) return;
    const enter = c.requestFullscreen || c.webkitRequestFullscreen;
    if (!enter || !(document.fullscreenEnabled || document.webkitFullscreenEnabled)) return; // iPhone
    e.preventDefault();
    e.stopImmediatePropagation();
    if (fsNow()) { (document.exitFullscreen || document.webkitExitFullscreen).call(document); return; }
    fsClass(true);
    const p = enter.call(c);
    if (p && p.catch) p.catch(() => { fsClass(false); fsNative = true; });
  }, true);
  function fsChanged() {
    const f = fsNow();
    if (!f) { if (abortDrag) abortDrag(); endPick(); }
    fsClass(!!f && f.id === 'player-container-id');
    evaluate();
    setTimeout(resized, 50);
    if (!f) setTimeout(() => dispatchEvent(new Event('resize')), 300); // YouTube vuelve a medir su reproductor
  }

  // ---------- Conexión de botones ----------

  drag(minusB, () => step(-1));
  drag(plusB, () => step(1));
  drag(label, () => setSpeed(1));
  drag(shotB, () => capture(false));
  drag(shotTB, () => capture(true));
  drag(coverB, saveCover);
  drag(minB, () => setMode('bubble'));
  drag(closeB, () => setMode('close'));
  drag(startB, () => seekTo(0));
  for (const [b, s] of jumps) drag(b, () => (video ? seekTo(video.currentTime + s) : flash()));
  drag(nextB, nextVideo);
  drag(secT, toggleList);
  drag(listB, toggleList);
  drag(upB, () => chs.scrollBy({ top: 40 - chs.clientHeight, behavior: 'smooth' }));
  drag(downB, () => chs.scrollBy({ top: chs.clientHeight - 40, behavior: 'smooth' }));
  drag(panel, null);
  drag(bubble, () => setMode('panel'));
  drag(dock, undock);
  optNext.addEventListener('click', () => dismiss(false));
  optReopen.addEventListener('click', () => dismiss(true));
  back.addEventListener('click', restore);
  document.addEventListener('pointerdown', (e) => { if (mode === 'close' && shown && e.target !== host) setMode('panel'); }, true);

  // "Al reabrir YouTube": cuenta si se salió de YouTube de verdad (1.5 s)
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) { leftAt = Date.now(); return; }
    if (hideReopen && Date.now() - leftAt > 1500) hideReopen = false;
    evaluate();
  });
  for (const t of ['fullscreenchange', 'webkitfullscreenchange']) document.addEventListener(t, fsChanged);

  setChapters(null, '');
  setBar(0);
  showSpeed();
  place();
  document.documentElement.append(host);
  evaluate();
  setInterval(() => { if (!document.hidden) { evaluate(); tick(); } }, 250);
})();
