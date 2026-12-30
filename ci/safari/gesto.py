# ¿Qué evita que Safari "agarre" el video al arrastrar la burbuja a pantalla completa?
exec(open('ci/safari/prueba.py').read().split("try:\n    abre(")[0])
VAR={'actual':'',
 'touchmove':"host.addEventListener('touchmove',e=>{if(e.cancelable)e.preventDefault()},{passive:false,capture:true});",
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
for nom,extra in VAR.items():
    try:
        for k in range(3):
            try: d.get('http://127.0.0.1:8123/watch?v=AAAAAAAAAAA&m=1'); break
            except Exception as e: print('lento')
        time.sleep(3); E(src.replace("  setChapters(null, '');\n  setBar(0);",extra+"\n  setChapters(null, '');\n  setBar(0);")); time.sleep(1)
        E("window.act=null;document.getElementById('velyt-host').addEventListener('pointerup',()=>{act=navigator.userActivation&&navigator.userActivation.isActive},true)")
        tap('#fsb',True); time.sleep(2.5); print('==',nom,E('return !!document.fullscreenElement'))
        fs,q=mueve('.bubble',-60,260,nom+'-abajo'); chk(nom+' arrastrar abajo no cierra',fs)
        if not fs: tap('#fsb',True); time.sleep(2.5)
        fs,q=mueve('.bubble',-150,-200,nom+'-arriba'); chk(nom+' arrastrar arriba no cierra',fs)
        if not fs: tap('#fsb',True); time.sleep(2.5)
        E("ev=window.ev||[]"); tap('.bubble'); print('   toque abre panel (click)',bool(rect('.panel')),'activacion',E('return act'))
    except Exception: traceback.print_exc()
print(ok,'bien;',len(bad),'mal',bad); sd.terminate()
