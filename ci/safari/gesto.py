# ¿Qué evita que Safari "agarre" el video al arrastrar la burbuja a pantalla completa?
exec(open('ci/safari/prueba.py').read().split("try:\n    abre(")[0])
VAR={'actual':'',
 'touchstart':"host.addEventListener('touchstart',e=>{if(e.cancelable)e.preventDefault()},{passive:false,capture:true});host.addEventListener('touchmove',e=>{if(e.cancelable)e.preventDefault()},{passive:false,capture:true});"}
src=js
def mueve(sel,dx,dy,tag):
    r=rect(sel); off=E('return document.fullscreenElement?scrollY:0'); x,y=r[0]+r[2]/2,r[1]+r[3]/2+off
    a=ActionBuilder(d,mouse=PointerInput('touch','dedo'),duration=40); p=a.pointer_action
    p.move_to_location(int(x),int(y)); p.pointer_down()
    for k in range(1,13): p.move_to_location(int(x+dx*k/12),int(y+dy*k/12))
    p.pause(1.2)
    th=threading.Timer(0.9,lambda:shot(tag)); th.start(); a.perform(); th.join(); 
    b=ActionBuilder(d,mouse=PointerInput('touch','dedo')); b.pointer_action.pointer_up(); b.pointer_action.pause(.1); b.perform(); b.clear_actions(); time.sleep(1.5)
    q=rect(sel); fs=E('return !!document.fullscreenElement'); print('  ',tag,'sigue completa',fs,'movio',q and [round(q[0]-r[0]),round(q[1]-r[1])],'pedido',[dx,dy]); return fs,q
def limpia(extra=''):
    E("document.exitFullscreen&&document.fullscreenElement&&document.exitFullscreen();try{localStorage.clear()}catch(e){}"); time.sleep(1)
    for k in range(3):
        try: d.get('http://127.0.0.1:8123/watch?v=AAAAAAAAAAA&m=1&r='+str(time.time())); break
        except Exception as e: print('lento')
    time.sleep(3); E("localStorage.clear()"); E(src.replace("  setChapters(null, '');\n  setBar(0);",extra+"\n  setChapters(null, '');\n  setBar(0);"))
    time.sleep(1)
def entra():
    for k in range(3):
        if E('return !!document.fullscreenElement'): return True
        tap('#fsb',True); time.sleep(2.5)
    return False
def arrastra(x,y,dx,dy,tag):
    off=E('return document.fullscreenElement?scrollY:0'); y+=off
    a=ActionBuilder(d,mouse=PointerInput('touch','dedo'),duration=40); p=a.pointer_action; p.move_to_location(int(x),int(y)); p.pointer_down()
    for k in range(1,13): p.move_to_location(int(x+dx*k/12),int(y+dy*k/12))
    p.pause(.1); p.pointer_up(); p.pause(.1); a.perform(); a.clear_actions(); time.sleep(1.8)
def caso(nom,dx,dy,extra=''):
    try:
        limpia(extra); 
        if not entra(): print('no entro',nom); return
        r=rect('.bubble'); arrastra(r[0]+28,r[1]+28,dx,dy,nom); q=rect('.bubble'); fs=E('return !!document.fullscreenElement')
        chk(nom,fs,''); print('     movio',q and [round(q[0]-r[0]),round(q[1]-r[1])],'pedido',[dx,dy],'pestana',rect('.dock'))
    except Exception as e: print('x',nom,str(e)[:200])
for v in ('actual','touchstart'):
    for n,dx,dy in (('abajo',0,250),('arriba',0,-200),('lado',-200,0),('diagonal',-150,150)): caso(v+' '+n,dx,dy,VAR[v])
def zona(n,dx,dy,css=''):
    try:
        limpia()
        E("""const z=document.createElement('div');z.id='zona';z.style.cssText='position:absolute;left:300px;top:300px;width:120px;height:120px;overflow:scroll;z-index:99;overscroll-behavior:contain;'+arguments[0];const y=document.createElement('div');y.style.cssText='width:4000px;height:4000px;background:repeating-linear-gradient(45deg,#0f0 0 20px,#060 20px 40px)';z.append(y);document.querySelector('#player-container-id').append(z);z.scrollTo(2000,2000)""",css)
        if not entra(): print('no entro',n); return
        E("document.querySelector('#zona').scrollTo(2000,2000)"); arrastra(360,360,dx,dy,n); fs=E('return !!document.fullscreenElement')
        chk('zona '+n,fs); print('     desplazo',E("const z=document.querySelector('#zona');return [z.scrollLeft-2000,z.scrollTop-2000]"))
    except Exception as e: print('x zona',n,str(e)[:200])
for n,dx,dy in (('abajo',0,250),('diagonal',-150,150),('arriba',0,-200)): zona(n,dx,dy)
shot('fin'); print(ok,'bien;',len(bad),'mal',bad); sd.terminate()
