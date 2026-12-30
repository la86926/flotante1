import json,re
from playwright.sync_api import sync_playwright
UA='Mozilla/5.0 (iPad; CPU OS 18_7 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Mobile/15E148 Safari/604.1'
with sync_playwright() as p:
    b=p.webkit.launch(); c=b.new_context(user_agent=UA,viewport={'width':1180,'height':720},has_touch=True,is_mobile=True,locale='es-PE',device_scale_factor=2)
    g=c.new_page(); g.goto('https://m.youtube.com/watch?v=aqz-KE-bpKQ',timeout=90000); g.wait_for_timeout(9000)
    print(g.url,g.title()); g.screenshot(path='r/movil.png')
    print(g.evaluate("""()=>{const o=[];let e=document.querySelector('#movie_player');const d=x=>{const r=x.getBoundingClientRect(),s=getComputedStyle(x);return `${x.tagName}#${x.id}.${x.className&&x.className.baseVal===undefined?x.className:''} [${[r.x,r.y,r.width,r.height].map(Math.round)}] ${s.position} z${s.zIndex} tr:${s.transform} contain:${s.contain} style="${(x.getAttribute('style')||'').slice(0,150)}"`};
      for(let x=e;x;x=x.parentElement)o.push('PADRE '+d(x));
      const w=(x,n)=>{if(n>9||o.length>260)return;for(const y of x.children){if(['SCRIPT','STYLE','svg','path'].includes(y.tagName))continue;o.push(' '.repeat(n*2)+d(y)+(y.getAttribute('aria-label')?' ARIA='+y.getAttribute('aria-label'):''));w(y,n+1)}};
      const k=document.querySelector('#player-container-id')||document.querySelector('#player')||e; o.push('--- ARBOL '+k.id);w(k,0);
      o.push('--- PANTALLA');for(const y of document.querySelectorAll('[class*=fullscreen],[aria-label*=ompleta],[aria-label*=creen]'))o.push(d(y)+' ARIA='+y.getAttribute('aria-label')+' PADRES '+[...function*(){for(let q=y.parentElement;q&&q!==document.body;q=q.parentElement)yield q.tagName+'.'+q.className}()].slice(0,7).join(' < '));
      return o.join('\\n')}"""))
    scripts=g.evaluate("[...document.scripts].map(s=>s.src).filter(Boolean).concat(performance.getEntriesByType('resource').map(r=>r.name).filter(n=>/\\.js|\\/_\\/ytmweb|kabuki|m=/.test(n)))")
    for u in sorted(set(scripts)):
        try: t=c.request.get(u).text()
        except Exception as e: print('x',u[:120],e); continue
        print('JS',len(t),u[:140])
        for pat,a,b in [(r'_\.FUa=',100,1500),(r'_\.GA=function',50,900),(r'_\.IA=function',50,700),(r'_\.zA=',50,500),(r'_\.yA=',50,500),(r'pUa=',20,600),(r'tUa=',20,900),(r'faux-fullscreen',250,450),(r'webkitbeginfullscreen',300,500),(r'[;,\n ]Wq=function',10,400),(r'toggleFullscreen\(\)\{',10,1800),(r'[;,\n ]XP=function',10,700),(r'[;,\n ]YP=function',10,400),(r'[;,\n ]ZP=function',10,400),(r'externalFullscreen=',150,250),(r'_\.EA=function',10,500)]:
            for m in list(re.finditer(pat,t))[:7]: print('   ##',pat,t[max(0,m.start()-a):m.end()+b].replace('\n',' '))
