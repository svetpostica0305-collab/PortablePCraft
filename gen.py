import json, os, zlib, struct
R='src/main/resources'; A=R+'/assets/portablepcraft'; M='portablepcraft'
def w(p,o):
    os.makedirs(os.path.dirname(p),exist_ok=True)
    json.dump(o,open(p,'w',encoding='utf-8'),ensure_ascii=False,indent=1)
def png(p,px):
    os.makedirs(os.path.dirname(p),exist_ok=True)
    raw=b''.join(b'\0'+b''.join(bytes(c) for c in r) for r in px)
    ch=lambda t,d: struct.pack('>I',len(d))+t+d+struct.pack('>I',zlib.crc32(t+d))
    open(p,'wb').write(b'\x89PNG\r\n\x1a\n'+ch(b'IHDR',struct.pack('>IIBBBBB',16,16,8,6,0,0,0))+ch(b'IDAT',zlib.compress(raw))+ch(b'IEND',b''))
C={'k':(30,30,30,255),'g':(120,125,135,255),'w':(245,245,245,255),'b':(40,120,220,255),'c':(100,200,255,255),
   'y':(255,200,40,255),'o':(200,140,20,255),'r':(210,50,50,255),'n':(50,160,70,255)}
def draw(rects):
    px=[[(0,0,0,0)]*16 for _ in range(16)]
    for x,y,W,H,c in rects:
        for j in range(y,y+H):
            for i in range(x,x+W): px[j][i]=C[c]
    return px
folder=[(1,3,6,2,'o'),(1,5,14,9,'o'),(2,6,12,7,'y')]
txt=[(3,1,10,14,'g'),(4,2,8,12,'w'),(5,4,6,1,'k'),(5,7,6,1,'k'),(5,10,4,1,'k')]
items={'folder':folder,'txt':txt,
 'usb':[(5,1,6,5,'g'),(6,2,1,2,'k'),(9,2,1,2,'k'),(4,6,8,9,'b'),(6,8,4,5,'c')],
 'phone':[(4,1,8,14,'k'),(5,3,6,9,'c'),(7,13,2,1,'g')]}
gui={'files':folder,'notes':txt,
 'trash':[(3,3,10,2,'k'),(6,1,4,2,'k'),(4,5,8,10,'g'),(6,6,1,8,'k'),(9,6,1,8,'k')],
 'remote':[(1,2,8,6,'k'),(2,3,6,4,'c'),(7,8,8,6,'k'),(8,9,6,4,'n')],
 'browser':[(3,1,10,14,'b'),(1,3,14,10,'b'),(7,1,2,14,'w'),(1,7,14,2,'w')],
 'terminal':[(1,2,14,12,'k'),(3,5,2,1,'n'),(5,6,2,1,'n'),(3,7,2,1,'n'),(8,9,5,1,'n')],
 'calc':[(3,1,10,14,'g'),(4,2,8,3,'n')]+[(x,y,2,2,'w') for x in (4,7,10) for y in (7,10)],
 'settings':[(6,1,4,14,'g'),(1,6,14,4,'g'),(3,3,10,10,'g'),(6,6,4,4,'k')]}
for n,r in items.items():
    png(f'{A}/textures/item/{n}.png',draw(r))
    w(f'{A}/models/item/{n}.json',{'parent':'item/generated','textures':{'layer0':f'{M}:item/{n}'}})
for n,r in gui.items(): png(f'{A}/textures/gui/{n}.png',draw(r))
png(f'{A}/textures/block/case.png',draw([(0,0,16,16,'g'),(1,1,14,1,'w'),(3,12,2,2,'n')]))
png(f'{A}/textures/block/screen.png',draw([(0,0,16,16,'k'),(1,1,14,14,'b'),(1,13,14,2,'c'),(3,3,3,3,'y')]))
def cube(a,b,front):
    f={d:{'texture':'#case','uv':[0,0,16,16]} for d in ('north','south','east','west','up','down')}
    if front: f[front]={'texture':'#screen','uv':[0,0,16,16]}
    return {'from':a,'to':b,'faces':f}
models={'pc':[cube([1,0,6],[11,1,12],None),cube([5,1,9],[7,4,10],None),cube([1,4,8],[11,13,10],'north'),
              cube([12,0,4],[15,12,13],None),cube([1,0,1],[11,1,5],None)],
        'laptop':[cube([2,0,2],[14,1,11],None),cube([2,1,10],[14,10,11],'north')]}
for n,el in models.items():
    w(f'{A}/models/block/{n}.json',{'parent':'block/block','textures':{'case':f'{M}:block/case','screen':f'{M}:block/screen','particle':f'{M}:block/case'},'elements':el})
    w(f'{A}/models/item/{n}.json',{'parent':f'{M}:block/{n}'})
    w(f'{A}/blockstates/{n}.json',{'variants':{f'facing={d}':{'model':f'{M}:block/{n}','y':a} for d,a in (('north',0),('east',90),('south',180),('west',270))}})
def recipe(n,pat,key):
    w(f'{R}/data/{M}/recipes/{n}.json',{'type':'minecraft:crafting_shaped','pattern':pat,
      'key':{k:{'item':'minecraft:'+v} for k,v in key.items()},'result':{'item':f'{M}:{n}'}})
recipe('pc',['III','IGI','IRI'],{'I':'iron_ingot','G':'glass_pane','R':'redstone'})
recipe('laptop',['IG','IR'],{'I':'iron_ingot','G':'glass_pane','R':'redstone'})
recipe('phone',['IGI','IRI'],{'I':'iron_nugget','G':'glass_pane','R':'redstone'})
recipe('usb',['I','R','L'],{'I':'iron_nugget','R':'redstone','L':'lapis_lazuli'})
recipe('folder',['YY','PP'],{'Y':'yellow_dye','P':'paper'})
recipe('txt',['P','B'],{'P':'paper','B':'black_dye'})
L={}
for k,v in {'pc':'PC fisso','laptop':'Portatile','phone':'Telefono','usb':'Chiavetta USB','folder':'Cartella','txt':'File di testo (.txt)'}.items():
    L[f'item.{M}.{k}']=v
L[f'block.{M}.pc']='PC fisso'; L[f'block.{M}.laptop']='Portatile'; L[f'itemGroup.{M}.tab']='PortablePCraft'
G=dict(title='Questo PC',files='Esplora file',trash='Cestino',remote='Desktop remoto',notes='Blocco note',browser='Browser',
 terminal='Terminale',calc='Calcolatrice',settings='Impostazioni',up='Su',open='Apri',newdir='Cartella+',newtxt='Testo+',
 rename='Rinomina',delete='Elimina',copy='Copia',cut='Taglia',paste='Incolla',export='Estrai',book='Libro>txt',
 format='Formatta',letter='Lettera',restore='Ripristina',emptytrash='Svuota cestino',connect='Connetti',
 disconnect='Disconnetti',save='Salva',new='Nuovo',setname='Cambia nome',remote_on='Accesso remoto: SÌ',
 remote_off='Accesso remoto: NO',theme='Cambia colore',devname='Nome del dispositivo:',iphint='Indirizzo IP (192.168.x.x):',
 copied='Elemento negli appunti',nothing='Cartella vuota',e404='Errore 404: Nessuna',e404b='connessione di rete.')
G['import']='Inserisci'
for k,v in G.items(): L[f'gui.{M}.{k}']=v
for k,v in dict(ok='Operazione completata',error='Errore: operazione non consentita o disco pieno',unknown='Comando sconosciuto',
 hold="Tieni in mano il dispositivo o la chiavetta adatta",lost='Dispositivo non più disponibile',notfound='Dispositivo non trovato',
 denied='Accesso negato',connected='Connesso a %s',saved='File salvato',noitem="Nessuna cartella o file nell'inventario",
 nobook="Nessun libro firmato nell'inventario",ip='IP: %s (ID %s)',
 help='aiuto, ip, dir\nmkdir NOME, touch NOME\nformatta D\nlettera D E').items():
    L[f'msg.{M}.{k}']=v
for lang in ('it_it','en_us'): w(f'{A}/lang/{lang}.json',L)
