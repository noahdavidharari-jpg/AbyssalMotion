import os,sys,math,random,subprocess
sys.path.insert(0,'/home/claude/sk'); os.chdir('/home/claude/sk')
import sc; from sc import *
import numpy as np
from PIL import ImageFilter
OUT='/home/claude/cov/'
S=1024
def hexc(h): return np.array([int(h[i:i+2],16) for i in(0,2,4)],float)
def grad(*stops):
    y=np.linspace(0,1,S)[:,None]; p=[s[0] for s in stops]; c=np.array([hexc(s[1]) for s in stops]); g=np.stack([np.interp(y[:,0],p,c[:,k]) for k in range(3)],1)
    return Image.fromarray(np.repeat(g[:,None],S,1).round().astype('uint8'),'RGB')
def models(items,light=None,S_=S,amb=.35):
    sc.W=sc.H=S_; out=''
    for k,i in enumerate(items):
        id,x,y,size,turn,up=i[:6]; z=i[6] if len(i)>6 else 0; e=f'<tilt value="{-up},{turn}"/>'; out+=f'<model id="{k+1}" startTime="0" endTime="2000" src="lib:{id}" look="real"><transform><location value="{x*S_},{y*S_},{z}"/>{f"<rotation value=%s{i[7]}%s/>"%(chr(34),chr(34)) if len(i)>7 else ""}{e}</transform>'+''.join(f'<property name="{a}" type="float" value="{v}"/>' for a,v in dict(size=size*S_,lightAngle=i[8] if len(i)>8 else 135,ambient=amb,intensity=1,spin=0).items())+'</model>'
    r=[]
    for bg in('#ff000000','#ffffffff'):
        open('/tmp/a.xml','w').write(f'<scene width="{S_}" height="{S_}" fps="30" totalTime="2000" depthOrder="true" depthSort="piece" bgcolor="{bg}">{light or ""}{out}</scene>'); q=subprocess.run(['./host','/tmp/a.xml','0','/tmp/a.png'],capture_output=True,text=True); r.append(np.asarray(Image.open('/tmp/a.png').convert('RGB')).astype(float)/255)
    a=np.clip(1-(r[1]-r[0]).mean(2),0,1); a[a<.004]=0; c=np.clip(r[0]/np.maximum(a,1e-3)[...,None],0,1)
    return Image.fromarray((np.dstack([c,a])*255+.5).astype('uint8'),'RGBA')
def over(bg,*ims):
    o=bg.convert('RGBA')
    for i in ims: o=Image.alpha_composite(o,i)
    return o.convert('RGB')
def blob(items,blur=18,op=90):
    im=Image.new('L',(S,S)); d=ImageDraw.Draw(im)
    for x,y,w,h in items: d.ellipse([(x-w)*S,(y-h)*S,(x+w)*S,(y+h)*S],fill=op)
    im=im.filter(ImageFilter.GaussianBlur(blur)); o=Image.new('RGBA',(S,S),(5,20,40,255)); o.putalpha(im); return o
def rays(op=60):
    im=Image.new('L',(S,S)); d=ImageDraw.Draw(im); R=random.Random(3)
    for k in range(9): x=R.uniform(-.1,1.1)*S; w=R.uniform(.03,.1)*S; d.polygon([(x,-10),(x+w,-10),(x+w*2.6-S*.35,S),(x-w-S*.35,S)],fill=R.randint(op//3,op))
    im=im.filter(ImageFilter.GaussianBlur(16)); m=np.asarray(im).astype(float)*np.linspace(1,.05,S)[:,None]; o=Image.new('RGBA',(S,S),(220,255,250,255)); o.putalpha(Image.fromarray(m.astype('uint8'))); return o
def bubbles(seed,n,lo=.006,hi=.025):
    o=Image.new('RGBA',(S*2,S*2)); d=ImageDraw.Draw(o); R=random.Random(seed)
    for _ in range(n):
        x,y,r=R.random()*S*2,R.random()*S*2,R.uniform(lo,hi)*S*2; d.ellipse([x-r,y-r,x+r,y+r],outline=(230,255,255,200),width=max(2,int(r*.14)),fill=(200,245,255,45)); d.ellipse([x-r*.5,y-r*.6,x-r*.15,y-r*.25],fill=(255,255,255,220))
    return o.resize((S,S),Image.LANCZOS)
def stars(seed,n,bg):
    d=ImageDraw.Draw(bg); R=random.Random(seed)
    for _ in range(n): x,y,r=R.random()*S,R.random()*S,R.uniform(.5,2.6); d.ellipse([x-r,y-r,x+r,y+r],fill=(255,255,R.randint(200,255)))
    return bg
def sea(y,c1,c2,seed=1):
    o=grad((0,c1),(y,c1),(1,c2)).convert('RGBA'); a=np.zeros((S,S),'uint8'); a[int(y*S):]=255; o.putalpha(Image.fromarray(a)); d=ImageDraw.Draw(o); R=random.Random(seed)
    for _ in range(130): t=R.random()**1.3; Y=(y+.012+(1-y)*t)*S; w=(8+90*t)*R.uniform(.4,1); x=R.random()*S; d.line([(x-w,Y),(x+w,Y)],fill=(255,255,255,int(40+60*R.random())),width=1+int(4*t))
    return o
A={}
def art(f): A[f.__name__]=f; return f
@art
def colour():
    bg=grad((0,'1FB6D9'),(.55,'0E7FB8'),(1,'0A3F7A')); floor=Image.new('RGBA',(S,S)); ImageDraw.Draw(floor).ellipse([-.3*S,.78*S,1.3*S,1.5*S],fill=(245,214,150,255))
    return over(bg,rays(90),floor.filter(ImageFilter.GaussianBlur(3)),blob([(.5,.9,.3,.04)]),models([('octopus',.5,.56,.34,-12,8),('fish',.8,.25,.16,150,4,60),('fish',.17,.3,.12,-20,4,80),('turtle',.17,.72,.14,40,24,-40),('mushroom',.88,.83,.1,10,10,0)]),bubbles(4,26))
@art
def portrait():
    return over(grad((0,'FFB36B'),(1,'F0567B')),models([('girl',.5,1.0,.88,-14,2)]))
@art
def landscape():
    return over(grad((0,'3FA9F5'),(.62,'CDEFFF'),(1,'CDEFFF')),sea(.62,'2F9FD0','0C5C9A'),models([('cloud',.2,.18,.16,0,2,300),('cloud',.82,.27,.12,10,2,300),('sun',.84,.1,.085,0,0,350),('island',.47,.62,.4,-18,12),('boat',.86,.66,.11,-25,8,-100)]))
@art
def sunset():
    bg=grad((0,'2B1B5A'),(.3,'B23A7E'),(.5,'FF7A4D'),(.62,'FFD27A'),(1,'FFD27A')); d=ImageDraw.Draw(bg); d.ellipse([.37*S,.43*S,.63*S,.69*S],fill=(255,241,190)); w=sea(.62,'E0705A','2A1B52',5); q=ImageDraw.Draw(w); R=random.Random(2)
    for k in range(34): Y=(.63+.011*k)*S; l=(.13-.0025*k+R.uniform(-.03,.03))*S; q.line([(.5*S-l,Y),(.5*S+l,Y)],fill=(255,232,170,210),width=6)
    return over(bg,w,models([('ship',.27,.6,.17,-30,6),('boat',.77,.67,.15,-25,6,-60)],amb=.15))
@art
def detail():
    return over(grad((0,'FFE3B8'),(1,'FFC38A')),models([('cookie',.27,.3,.3,10,60),('strawberry',.72,.26,.24,-10,8),('donut',.34,.74,.32,20,45,-60),('sushi',.8,.68,.25,-30,24,-30),('watermelon',.57,.52,.17,10,20,-160)]))
def cut(id,x=.5,y=.5,s=.43,turn=-25,up=10): return models([(id,x,y,s,turn,up)])
def onto(c,im): return over(Image.new('RGB',(S,S),tuple(int(v) for v in hexc(c))),im)
@art
def flower(): return onto('05070C',models([('sunflower',.42,.55,.46,-10,4),('daisy',.78,.66,.3,10,6,-60),('tulip',.17,.72,.26,-10,4,-40)]))
@art
def greenscreen(): return onto('00B140',cut('astronaut',.5,.56,.5,-20,5))
@art
def darkscreen(): return onto('262626',cut('astronaut',.5,.56,.5,-20,5))
@art
def pepper(): return over(grad((0,'FFD98A'),(1,'F59B6B')),blob([(.5,.93,.4,.04)]),models([('castle',.56,.45,.42,-25,14,260),('king',.3,.68,.3,-10,6),('ninja',.76,.72,.27,20,6,-20)]))
@art
def cozy():
    bg=grad((0,'F4B184'),(.7,'E8946A'),(.7,'9A5B3E'),(1,'7C452E'))
    return over(bg,blob([(.45,.84,.45,.05)]),models([('window',.25,.28,.22,-12,0,300),('shelf',.82,.45,.33,-18,4,160),('sofa',.42,.68,.36,-15,14),('cat',.47,.55,.13,40,8,-120),('lamp',.1,.62,.2,0,6,40),('potted-plant',.9,.8,.15,0,10,-80)]))
@art
def meadow():
    bg=grad((0,'57B9F2'),(.6,'D5F2FF'),(1,'D5F2FF')); g=Image.new('RGBA',(S,S)); d=ImageDraw.Draw(g); d.ellipse([-.5*S,.5*S,.9*S,1.5*S],fill=(112,190,86,255)); d.ellipse([.2*S,.58*S,1.7*S,1.8*S],fill=(92,170,72,255))
    return over(bg,g,models([('cloud',.75,.17,.16,0,2,300),('tree',.16,.47,.22,10,6,200),('windmill',.44,.44,.19,-20,6,260),('house',.74,.6,.25,-28,12,60),('pine',.95,.55,.17,0,6,100),('rabbit',.35,.82,.13,-25,10,-60),('daisy',.14,.87,.1,0,8,-60),('tulip',.58,.9,.09,0,8,-60)]))
@art
def city():
    return over(grad((0,'6FB4E8'),(1,'F7D9B8')),models([('skyscraper',.5,.43,.42,-30,4,200),('building',.2,.55,.32,-30,8,60),('building',.84,.52,.34,-38,8,90),('store',.5,.8,.21,-20,12,-60),('tree',.82,.84,.13,0,6,-60),('taxi',.2,.88,.14,-30,12,-160)]))
@art
def nightcity():
    im=over(stars(4,160,grad((0,'0B1030'),(1,'2A2460'))),models([('skyscraper',.5,.43,.42,-30,4,200),('building',.2,.55,.32,-30,8,60),('building',.84,.52,.34,-38,8,90),('store',.5,.8,.21,-20,12,-60),('street-lamp',.82,.8,.18,0,6,-60),('taxi',.2,.88,.14,-30,12,-160)],amb=.05)); a=np.asarray(im).astype(float)/255; lum=a.max(2,keepdims=True); warm=(a[...,0:1]>a[...,2:3]*1.5)&(lum>.75); return Image.fromarray((np.clip(np.where(warm,a*1.05,a*np.array([.42,.46,.75])),0,1)*255).astype('uint8'))
@art
def jellyfish(): return over(grad((0,'0C1B52'),(1,'060A25')),rays(50),models([('jellyfish',.45,.45,.34,0,-4),('jellyfish',.83,.72,.15,0,-4,120),('jellyfish',.14,.78,.11,0,-4,160)]),bubbles(8,20))
@art
def balloon(): return over(grad((0,'4FB0F0'),(1,'DDF4FF')),models([('balloon-ride',.48,.47,.42,-10,2),('cloud',.85,.75,.17,0,2,120),('cloud',.1,.3,.13,0,2,120),('balloon-ride',.87,.25,.12,10,2,160)]))
@art
def cat(): return cut('duck',.5,.5,.42,35,8)
@art
def boy(): return cut('boy',.5,.5,.46,0,0)
@art
def rough():
    im=np.asarray(portrait()).astype(float); R=np.random.RandomState(3); n=np.asarray(Image.fromarray((R.rand(150,150)*255).astype('uint8')).resize((S,S),Image.BICUBIC)).astype(float)/255-.5; m=(im[...,0]>im[...,2]*1.5)&(im[...,0]<215)&(im[...,0]>60)
    d=np.where(n>.22,-38,np.where(n<-.3,24,0))[...,None]; return Image.fromarray(np.clip(im+d*m[...,None],0,255).astype('uint8')).filter(ImageFilter.GaussianBlur(1.2))
@art
def noisy():
    im=np.asarray(detail()).astype(float); R=np.random.RandomState(5); n=np.repeat(np.repeat(R.normal(0,34,(S//3+1,S//3+1,3)),3,0),3,1)[:S,:S]; return Image.fromarray(np.clip(im+n,0,255).astype('uint8'))
@art
def sea_bg(): return over(grad((0,'14506E'),(1,'071F33')),rays(40))
if __name__=='__main__':
    for n in sys.argv[1:] or A:
        im=A[n](); im.save(OUT+n+'.png'); print(n,end=' ',flush=True)
    ns=list(A); W=Image.new('RGB',(6*330,-(-len(ns)//6)*330),(40,40,50))
    for k,n in enumerate(ns): i=Image.open(OUT+n+'.png').convert('RGBA').resize((326,326)); W.paste(i,(k%6*330,k//6*330),i)
    W.save('art.png')
