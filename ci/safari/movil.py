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
    print('CSP',g.evaluate("fetch(location.href).then(r=>r.headers.get('content-security-policy'))"))
    print('CAB',g.evaluate("(()=>{const o=[];const h=document.querySelector('ytm-mobile-topbar-renderer,#header-bar,header');const w=(x,n)=>{if(n>8)return;for(const y of x.children){const r=y.getBoundingClientRect();o.push(' '.repeat(n*2)+y.tagName+'.'+(y.className.baseVal??y.className)+' ['+[r.x,r.y,r.width,r.height].map(Math.round)+'] '+(y.getAttribute('aria-label')||''));w(y,n+1)}};if(h)w(h,0);return o.join('\\n')})()"))
    print('REL',g.evaluate("[...document.querySelectorAll('a[href*=\"/watch?v=\"]')].slice(0,6).map(a=>a.parentElement.tagName+'.'+a.parentElement.className+' < '+(a.closest('ytm-item-section-renderer,ytm-single-column-watch-next-results-renderer,lazy-list')||{}).tagName+' '+a.getAttribute('href')).join('\\n')"))
    urls=g.evaluate("[...document.styleSheets].map(s=>s.href).filter(Boolean).concat(performance.getEntriesByType('resource').map(r=>r.name)).filter(n=>/ytmweb.*\\/ss\\/|\\.css/.test(n))")
    for u in sorted(set(urls)):
        t=c.request.get(u).text(); print('CSS',len(t),u[:120])
        for m in re.finditer(r'([^{}]*)\{([^{}]*)\}',t):
            if re.search(r'faux-fullscreen|player-container|player-size|#player\b|ustomControlHost|WatchPlayerControlsHost|player-controls-middle|player-controls-content|player-controls-background|fullscreen',m[1]): print('  R',m[1].strip()[-260:],'{',m[2][:260],'}')
    js=c.request.get([u for u in g.evaluate("[...document.scripts].map(s=>s.src).concat(performance.getEntriesByType('resource').map(r=>r.name))") if '/js/k=ytmweb' in u][0]).text()
    for pat in ['player-controls-middle','_\\.Zp=','Zp\\.ob=','ob:','prev-next','player-middle-controls']:
        for m in list(re.finditer(pat,js))[:5]: print('  J',pat,js[max(0,m.start()-300):m.end()+500].replace('\n',' '))
    src=open('safari/VelocidadYT.user.js').read()
    a=src.index('  /** Objeto JSON asignado'); z=src.index('  async function loadChapters')
    for v in 'eZPCVg4Jk00,jqyGUK4VvjQ,7fmgMflwUXA'.split(','):
        print('SEC',v,json.dumps(g.evaluate("async([code,v])=>{const t=await(await fetch('/watch?v='+v)).text();return [t.length,(t.match(/ytInitialData.{0,30}/)||[])[0],code]}",['',v])[:2]))
        h=g.evaluate("async v=>await(await fetch('/watch?v='+v)).text()",v); q=b.new_page(); r=q.evaluate("(h)=>{"+src[a:z]+";const c=parseChapters(h);return c&&[c.length,c.slice(0,2)]}",h); print('   ->',json.dumps(r,ensure_ascii=False)); q.close()
