"""Textures for the throat in the ceiling (breach/Throat.kt): flesh.jpg (ridged, darkening with depth, seamless round), tooth.jpg, plank.jpg."""
import numpy as np, sys
OUT=sys.argv[1] if len(sys.argv)>1 else 'app/src/main/assets/breach/'
from PIL import Image, ImageFilter
rng=np.random.default_rng(7)
W,H=1024,2048
u=np.linspace(0,1,W,endpoint=False)[None,:]; v=np.linspace(0,1,H)[:,None]
T=2*np.pi
def pnoise(fu,fv,n=6,seed=0):  # periodic in u
    r=np.random.default_rng(seed); s=np.zeros((H,W))
    for k in range(n):
        a,b,c,d=r.integers(1,fu+1),r.uniform(1,fv),r.uniform(0,T),r.uniform(0,T)
        s+=np.sin(T*a*u+c+np.sin(T*b*v+d)*1.5)*np.sin(T*b*v*1.3+d+np.cos(T*a*u)*0.8)
    return s/n
# ridges (rugae): 46 wavy rings along the depth
warp=0.012*np.sin(T*3*u+2.0)+0.008*np.sin(T*7*u+1)+0.006*pnoise(9,20,5,1)
ph=(v+warp)*46
ridge=np.abs(np.sin(np.pi*ph))**1.2   # 0 in the creases
crease=1-np.exp(-((np.sin(np.pi*ph))**2)/0.01)
bump=0.5+0.5*pnoise(14,60,8,2)
fine=np.asarray(Image.fromarray((rng.random((H//4,W//4))*255).astype(np.uint8)).resize((W,H),Image.BICUBIC))/255.
# veins: thin dark lines of a periodic field
vf=pnoise(6,25,6,3); vein=np.exp(-(vf**2)/0.0004)*np.clip(pnoise(4,10,4,5)*2+0.3,0,1)
base=np.stack([0.50,0.13,0.12])[:,None,None]
dark=np.stack([0.16,0.03,0.04])[:,None,None]
k=(0.35+0.65*ridge)*(0.8+0.3*bump)*(0.9+0.2*fine)
col=dark+(base-dark)*k
col=col*(1-0.55*vein)+np.stack([0.20,0.05,0.12])[:,None,None]*0.55*vein*k
# wet: highlights on ridge crests, broken
crest=np.clip(np.cos(np.pi*ph*2)*0.5+0.5,0,1)**18*np.clip(pnoise(20,90,6,4)*2,0,1)
col=col+np.stack([0.85,0.62,0.60])[:,None,None]*crest*0.55
# depth: lit near the room, black near the top
d=np.clip(1-v*1.05,0,1)**1.6
col=col*d[None]
img=(np.clip(col.transpose(1,2,0),0,1)**(1/1.1)*255).astype(np.uint8)
Image.fromarray(img).filter(ImageFilter.GaussianBlur(0.6)).save(OUT+'flesh.jpg',quality=88)
# tooth: u across, v base(0) -> tip(1)
w,h=128,256; tu=np.linspace(0,1,w)[None,:]; tv=np.linspace(0,1,h)[:,None]
gum=np.array([0.42,0.10,0.10]); enamel=np.array([0.86,0.80,0.62]); tip=np.array([0.95,0.92,0.82]); stain=np.array([0.45,0.36,0.20])
t=np.clip((tv-0.12)/0.2,0,1)
c=gum[:,None,None]*(1-t)+enamel[:,None,None]*t
c=c+(tip-enamel)[:,None,None]*np.clip((tv-0.7)/0.3,0,1)
streak=0.5+0.5*np.sin(T*tu*5+np.sin(tv*9)*0.7)
c=c*(0.80+0.2*streak)-(enamel-stain)[:,None,None]*0.35*np.clip(1-tv*1.6,0,1)*t
shade=0.55+0.45*np.sin(np.pi*tu)  # rounded across
c=c*shade
Image.fromarray((np.clip(c.transpose(1,2,0),0,1)*255).astype(np.uint8)).save(OUT+'tooth.jpg',quality=90)
# wood plank crop
# wood.png: ComfyUI image_from_text, 'flat texture, top view of one long old wooden floorboard plank...' 1536x512
p=Image.open(sys.argv[2] if len(sys.argv)>2 else 'media/breach/wood.png')
p.crop((130,140,1150,370)).resize((1024,192)).save(OUT+'plank.jpg',quality=88)
