# Página móvil real de YouTube con un video propio dentro (aquí YouTube no reproduce sin iniciar sesión).
import json,base64
from playwright.sync_api import sync_playwright
UA='Mozilla/5.0 (iPad; CPU OS 18_7 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Mobile/15E148 Safari/604.1'
js=open('safari/VelocidadYT.user.js').read(); b64=base64.b64encode(open('v.webm','rb').read()).decode()
EST="""()=>{const q=s=>{const e=document.querySelector(s);if(!e)return null;const r=e.getBoundingClientRect();return [r.x,r.y,r.width,r.height].map(Math.round)};const f=document.fullscreenElement||document.webkitFullscreenElement;
return {fs:f&&f.tagName+'#'+f.id,burbuja:!!f&&f.contains(document.getElementById('velyt-host')),cont:q('#player-container-id'),player:q('#player'),video:q('video'),ctrl:q('#player-control-container'),win:[innerWidth,innerHeight],body:document.body.getAttribute('faux-fullscreen'),err:window.pe}}"""
with sync_playwright() as p:
    for nav in ('webkit','chromium'):
        try:
            b=getattr(p,nav).launch(); c=b.new_context(user_agent=UA,viewport={'width':1180,'height':720},has_touch=True,locale='es-PE'); g=c.new_page()
            errs=[]; g.on('pageerror',lambda e:errs.append(str(e)[:200]))
            g.goto('https://m.youtube.com/watch?v=aqz-KE-bpKQ',timeout=90000); g.wait_for_timeout(8000); print('=====',nav,g.url)
            g.evaluate("""b=>{const a=Uint8Array.from(atob(b),c=>c.charCodeAt(0));const v=document.querySelector('#movie_player video');v.src=URL.createObjectURL(new Blob([a],{type:'video/webm'}));v.muted=true;v.loop=true;v.play().catch(e=>{window.pe=e.message});
              document.querySelector('#player-container-id').setAttribute('playable','true');for(const s of ['#player','#movie_player'])document.querySelector(s).style.setProperty('display','block','important');
              const f=document.createElement('button');f.className='icon-button fullscreen-icon';f.id='fsb';f.textContent='fs';f.style.cssText='position:absolute;right:24px;bottom:30px;width:48px;height:48px;z-index:9;background:#fff';document.querySelector('#player-control-container').append(f)}""",b64)
            g.wait_for_timeout(2500); g.evaluate(js); g.wait_for_timeout(1500)
            print('antes',json.dumps(g.evaluate(EST))); g.screenshot(path=f'r/{nav}-1.png')
            g.evaluate("document.querySelector('#fsb').scrollIntoView&&0"); r=g.evaluate("(()=>{const r=document.querySelector('#fsb').getBoundingClientRect();return [r.x+24,r.y+24]})()"); g.touchscreen.tap(*r); g.wait_for_timeout(2500)
            print('completa',json.dumps(g.evaluate(EST))); g.screenshot(path=f'r/{nav}-2.png')
            g.locator('#velyt-host .bubble').tap(timeout=5000); g.locator('#velyt-host [aria-label="Subir velocidad"]').tap(timeout=5000); g.wait_for_timeout(1500)
            print('velocidad',g.evaluate("document.querySelector('video').playbackRate"),g.locator('#velyt-host .speed').inner_text()); g.screenshot(path=f'r/{nav}-3.png')
            r=g.evaluate("(()=>{const r=document.querySelector('#fsb').getBoundingClientRect();return [r.x+24,r.y+24]})()"); g.touchscreen.tap(*r); g.wait_for_timeout(2500)
            print('salida',json.dumps(g.evaluate(EST))); g.screenshot(path=f'r/{nav}-4.png'); print('errores',errs[:6]); b.close()
        except Exception as e: print('x',nav,str(e)[:600])
