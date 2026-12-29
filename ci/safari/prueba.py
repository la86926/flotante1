import sys,time,subprocess,threading,re,os,json,traceback
from http.server import ThreadingHTTPServer,BaseHTTPRequestHandler
from selenium import webdriver
from selenium.webdriver.common.actions.action_builder import ActionBuilder
from selenium.webdriver.common.actions.pointer_input import PointerInput
from selenium.webdriver.safari.options import Options
U=sys.argv[1]; D='ci/safari/'
import faulthandler,builtins
faulthandler.dump_traceback_later(900,exit=True)
T0=time.time(); _p=builtins.print
def print(*a,**k): _p(f'{time.time()-T0:5.0f}s',*a,**{**k,'flush':True})
html=open(D+'fake.html','rb').read(); mp4=open(D+'v.mp4','rb').read(); js=open('safari/VelocidadYT.user.js').read()
class H(BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(s,*a): pass
    def do_GET(s):
        try:
            if s.path.startswith('/v.mp4'):
                a,e=0,len(mp4)-1; m=re.match(r'bytes=(\d+)-(\d*)',s.headers.get('Range') or '')
                if m: a=int(m[1]); e=int(m[2]) if m[2] else e
                s.send_response(206 if m else 200); s.send_header('Content-Type','video/mp4'); s.send_header('Accept-Ranges','bytes')
                if m: s.send_header('Content-Range',f'bytes {a}-{e}/{len(mp4)}')
                s.send_header('Content-Length',str(e-a+1)); s.end_headers(); s.wfile.write(mp4[a:e+1])
            else:
                s.send_response(200); s.send_header('Content-Type','text/html; charset=utf-8'); s.send_header('Content-Security-Policy',"require-trusted-types-for 'script'"); s.send_header('Content-Length',str(len(html))); s.end_headers(); s.wfile.write(html)
        except Exception: pass
threading.Thread(target=ThreadingHTTPServer(('127.0.0.1',8123),H).serve_forever,daemon=True).start()
sd=subprocess.Popen(['safaridriver','-p','4455']); 
import socket
for i in range(60):
    try: socket.create_connection(('localhost',4455),2).close(); print('driver listo',i); break
    except OSError: time.sleep(1)
o=Options(); o.set_capability('platformName','iOS'); o.set_capability('safari:useSimulator',True); o.set_capability('safari:deviceUDID',U)
d=None
for i in range(5):
    try: print(time.strftime('%X'),'abriendo Safari',flush=True); d=webdriver.Remote('http://localhost:4455',options=o); break
    except Exception as e: print('sesion',i,str(e)[:400]); time.sleep(15)
print('CAP',d.capabilities.get('browserVersion'),d.capabilities.get('safari:deviceName'),d.capabilities.get('safari:platformVersion'))
d.set_script_timeout(20); d.command_executor.client_config.timeout=110
ok=0;bad=[];n=0
def chk(t,c,x=''):
    global ok
    if c: ok+=1; print('OK   ',t)
    else: bad.append(t); print('FALLA',t,x)
def shot(t):
    global n; n+=1
    f=f'r/{n:02d}-{t}.png'; subprocess.run(['xcrun','simctl','io',U,'screenshot',f],capture_output=True); subprocess.run(['sips','-Z','1300',f],capture_output=True)
E=d.execute_script
G="const R=document.getElementById('velyt-host')&&document.getElementById('velyt-host').shadowRoot;"
def rect(sel): return E(G+"const e=R.querySelector(arguments[0]);if(!e)return null;const r=e.getBoundingClientRect();return r.width?[r.x,r.y,r.width,r.height]:null",sel)
def tx(sel): return E(G+"const e=R.querySelector(arguments[0]);return e?e.textContent:null",sel)
def path(pts,wait=.05):
    a=ActionBuilder(d,mouse=PointerInput('touch','dedo'),duration=60); p=a.pointer_action
    p.move_to_location(int(pts[0][0]),int(pts[0][1])); p.pointer_down()
    for q in pts[1:]: p.move_to_location(int(q[0]),int(q[1])); p.pause(wait)
    p.pause(.05); p.pointer_up(); p.pause(.1); a.perform(); a.clear_actions()
def tap(sel,page=False):
    r=E("const r=document.querySelector(arguments[0]).getBoundingClientRect();return [r.x,r.y,r.width,r.height]",sel) if page else rect(sel)
    if not r: print('  (no visible:',sel,')'); return False
    path([(r[0]+r[2]/2,r[1]+r[3]/2)]); time.sleep(.45); return True
A=lambda s:f'[aria-label="{s}"]'
V="const v=[...document.querySelectorAll('video')].find(v=>v.offsetWidth&&v.readyState>0);"
rate=lambda:E(V+"return v?v.playbackRate:null"); ct=lambda:E(V+"return v?v.currentTime:null")
def inject(): d.execute_script("(0,Function)" if False else js)
LOG="window.ev=[];for(const t of ['pointerdown','pointermove','pointerup','pointercancel','touchstart','touchend','click','mousedown'])window.addEventListener(t,e=>ev.push([t,e.pointerId,Math.round(e.clientX||0),Math.round(e.clientY||0),(e.composedPath()[0].className||e.composedPath()[0].tagName)+'',Math.round(performance.now())]),true)"
def core(tag,fssel):
    E(LOG)
    chk(tag+' burbuja',rect('.bubble')); shot(tag+'-burbuja')
    print('  rect',rect('.bubble')); tap('.bubble'); print('  eventos',json.dumps(E('return ev')))
    chk(tag+' panel abre con toque',rect('.panel'))
    r0=rate(); tap(A('Subir velocidad')); tap(A('Subir velocidad')); time.sleep(1.2)
    chk(tag+' velocidad sube y se queda',rate()==r0+.5 and tx('.speed')==f'{r0+.5:g}x',(r0,rate(),tx('.speed')))
    for _ in range(12): tap(A('Subir velocidad'))
    t0=ct(); time.sleep(3); t1=ct(); chk(tag+' 4x real',rate()==4 and t1-t0>6,(rate(),t0,t1))
    tap('.speed'); time.sleep(.6); chk(tag+' numero=1x',rate()==1,rate())
    a=ct(); tap(A('Adelantar 10 segundos')); time.sleep(.6); b=ct(); chk(tag+' +10',9<b-a<14,(a,b))
    a=ct(); tap(A('Retroceder 5 segundos')); time.sleep(.6); b=ct(); chk(tag+' -5',-6<b-a<-1,(a,b))
    print('  seccion:',tx('.sec'),'| tiempo:',tx('.time')); 
    if rect('.lst'):
        if not rect('.chs'): tap('.lst')
        time.sleep(.5); chk(tag+' lista',rect('.chs')); shot(tag+'-lista')
        tap('.chs div:nth-child(2)'); time.sleep(1); chk(tag+' salta seccion',tx('.chs div.on')==tx('.chs div:nth-child(2)'),(tx('.chs div.on'),ct()))
        tap('.lst')
    r=rect('.bar'); path([(r[0]+30,r[1]+12),(r[0]+100,r[1]+12),(r[0]+r[2]/2,r[1]+12)]); time.sleep(1)
    chk(tag+' barra',E(V+"return Math.abs(v.currentTime/v.duration-.5)")<.12,(ct(),tx('.time')))
    # pantalla completa
    if fssel:
        E("const m=document.querySelector('#movie_player');m&&m.dispatchEvent(new MouseEvent('mousemove',{bubbles:true}))")
        tap(fssel,True); time.sleep(2.5)
        fs=E("const f=document.fullscreenElement||document.webkitFullscreenElement;const v=document.querySelector('video');return [f&&f.tagName+'#'+f.id,!!v.webkitDisplayingFullscreen,!!f&&f.contains(document.getElementById('velyt-host')),innerWidth,innerHeight]"); print('  fs',fs)
        shot(tag+'-completa'); chk(tag+' visible en pantalla completa',fs[2],fs)
        r0=rate(); tap(A('Subir velocidad')); time.sleep(.5); chk(tag+' + en completa',rate()==r0+.25,(r0,rate()))
    E("window.err=null;const s=navigator.share.bind(navigator);navigator.share=d=>{window.sh=[d.files[0].name,d.files[0].size];const p=s(d);p.catch(e=>{window.err=e.name+': '+e.message});return p}")
    tap(A('Foto del frame con tiempo')); time.sleep(4); shot(tag+'-foto')
    print('  foto',E("return [window.sh,window.err]"),'toast',tx('.toast'),'fs',E("return !!(document.fullscreenElement||document.webkitFullscreenElement)"))
    chk(tag+' foto llega a compartir',E("return !!window.sh&&!window.err"),E("return window.err"))
try:
    # YouTube real: este servidor no puede reproducir (pide iniciar sesión), así que solo se revisa la página pública.
    d.get('https://www.youtube.com/watch?v=aqz-KE-bpKQ'); time.sleep(8)
    sel=['#movie_player video','#movie_player .ytp-next-button','.ytp-fullscreen-button','ytd-masthead #end','#movie_player a.ytp-title-link']
    print('REAL',d.current_url,json.dumps(E('return arguments[0].map(q=>[q,!!document.querySelector(q)])',sel)))
    E("window.er=[];window.addEventListener('error',e=>er.push(e.message));addEventListener('securitypolicyviolation',e=>er.push('csp '+e.violatedDirective+' '+e.blockedURI))")
    mk="  setChapters(null, '');\n  setBar(0);"; assert mk in js
    E(js.replace(mk,"  window.__t={parseChapters,getImage,title,videoId};\n"+mk)); time.sleep(1.5)
    chk('real: se instala en la pagina',E("return !!document.getElementById('velyt-host')")); chk('real: sin video no aparece',not rect('.bubble'))
    print('  titulo/id',E('return [__t.title(),__t.videoId()]'))
    for v in sys.argv[2].split(','):
        r=d.execute_async_script("const [v,cb]=arguments;(async()=>{const h=await(await fetch('/watch?v='+v)).text();const c=__t.parseChapters(h);const i=await __t.getImage('https://i.ytimg.com/vi/'+v+'/maxresdefault.jpg');return [h.length,c&&c.length,c&&c.slice(0,3),i&&[i.width,i.height]]})().then(cb,e=>cb('error '+e))",v); print('  secciones',v,json.dumps(r,ensure_ascii=False))
    print('  errores',E('return er')); shot('real')
except Exception: traceback.print_exc(); shot('error2')
try:
    for k in range(3):
        try: d.get('http://127.0.0.1:8123/watch?v=AAAAAAAAAAA'); break
        except Exception as e: print('carga lenta',str(e)[:80])
    time.sleep(4)
    print('UA',E('return navigator.userAgent'),E('return [innerWidth,innerHeight,navigator.maxTouchPoints]'))
    inject(); time.sleep(1); core('imitacion','#fsb')
except Exception: traceback.print_exc(); shot('error1')
print(ok,'bien;',len(bad),'mal',bad)
sd.terminate()
