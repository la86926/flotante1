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
def arrastra(x,y,dx,dy,tag=''):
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
def bur(): return rect('.bubble')
def hold(sel,seg=.8):
    r=rect(sel); off=E('return document.fullscreenElement?scrollY:0')
    a=ActionBuilder(d,mouse=PointerInput('touch','dedo')); p=a.pointer_action; p.move_to_location(int(r[0]+r[2]/2),int(r[1]+r[3]/2+off)); p.pointer_down(); p.pause(seg); p.pointer_up(); p.pause(.1); a.perform(); a.clear_actions(); time.sleep(.5)
def toca(x,y):
    off=E('return document.fullscreenElement?scrollY:0'); path([(x,y+off)]); time.sleep(.6)
def completa(): return E('return !!document.fullscreenElement')
try:
    limpia(); chk('entra a completa',entra()); 
    hold('.bubble'); chk('mantener pide lugar',rect('.spot') and tx('.toast')=='Toca dónde ponerlo',tx('.toast')); shot('elige')
    toca(200,900); r=bur(); chk('hacia abajo: se coloca donde toque y sigue completa',completa() and abs(r[0]+28-200)<3 and abs(r[1]+28-900)<3,r); shot('colocada')
    hold('.bubble'); toca(600,200); r=bur(); chk('otra vez arriba',completa() and abs(r[0]+28-600)<3 and abs(r[1]+28-200)<3,r)
    tap('.bubble'); chk('toque normal abre panel',rect('.panel')); r0=rate(); tap(A('Subir velocidad')); chk('+ funciona',rate()==r0+.25)
    hold(A('Subir velocidad')); chk('mantener un boton no lo activa',rate()==r0+.25 and rect('.spot')); toca(410,950); r=rect('.panel'); chk('panel abajo',completa() and r[1]>800,r); shot('panel-abajo')
    tap(A('Minimizar')); b=bur(); r=E('return [innerWidth,innerHeight]'); print('  antes',b,r)
    arrastra(b[0]+28,b[1]+28,0,150,'x'); print('  tras bajar el dedo: completa',completa(),bur(),E('return [innerWidth,innerHeight]'),'toast',tx('.toast')); c=bur(); chk('si se cierra, la burbuja vuelve a su sitio',c and abs(c[0]-b[0])<15 and abs(c[1]-b[1])<60,(b,c)); shot('tras-gesto')
    if not completa():
        b=bur(); arrastra(b[0]+28,b[1]+28,-150,-150,'y'); c=bur(); chk('fuera de completa se arrastra libre',abs(c[0]-b[0]+150)<6 and abs(c[1]-b[1]+150)<6,(b,c))
except Exception: traceback.print_exc()
shot('fin'); print(ok,'bien;',len(bad),'mal',bad); sd.terminate()
