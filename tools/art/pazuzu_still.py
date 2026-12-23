"""The ghost of Pazuzu, second half: the head from pazuzu_head.py set on the body of the older still. Writes media/ghost/pazuzu.png,
which footage.py and atlas.py take from there. Run from the root of the repository.

    blender -b -P tools/art/pazuzu_head.py
    python tools/art/pazuzu_still.py <the four-winged still.png>
"""
import sys
import cv2, numpy as np
g=cv2.imread(sys.argv[1]); k=1448/1000
h=cv2.imread('shots/ghead.png',-1).astype(np.float32)
pit=np.zeros((1000,1000),np.uint8); cv2.ellipse(pit,(485,185),(95,32),0,0,360,255,-1)
c=cv2.inpaint(h[...,:3].clip(0,255).astype(np.uint8),pit,15,cv2.INPAINT_TELEA); h[...,:3]=c; h[...,3][pit>0]=255
# the head alone: no stub, no shoulders, no wings
m=np.zeros((1000,1000),np.uint8)
cv2.fillPoly(m,[np.array([(385,205),(425,190),(480,183),(545,184),(610,200),(665,232),(705,275),(745,340),(912,322),(915,335),(850,460),(800,500),(790,640),(745,735),(640,780),(545,800),(430,780),(350,760),(318,700),(290,590),(240,520),(210,480),(150,335),(150,322),(250,362),(320,300),(345,220)],np.int32)],255)
m=cv2.GaussianBlur(m,(0,0),3).astype(np.float32)/255*h[...,3]/255
# horns, old ears and crown give way to the green behind
o=np.zeros(g.shape[:2],np.uint8)
P=[(1205,120),(1325,120),(1330,250),(1318,300),(1300,306),(1235,306),(1205,300),(1192,250),(1196,180)]
cv2.fillPoly(o,[(np.array([(x-1000,y) for x,y in P])*k).astype(np.int32)],255)

sky=cv2.inpaint(g,cv2.dilate(o,np.ones((9,9))),7,cv2.INPAINT_TELEA)
w=cv2.GaussianBlur(o,(0,0),3).astype(np.float32)[...,None]/255
b=g*(1-w)+cv2.GaussianBlur(sky,(0,0),6)*w
S=.30; cx,cy=267*k,303*k   # chin's foot on the collar
M=np.float32([[S,0,cx-535*S],[0,S,cy-775*S]])
H=cv2.warpAffine(h[...,:3],M,(g.shape[1],g.shape[0]),flags=cv2.INTER_AREA); A=cv2.warpAffine(m,M,(g.shape[1],g.shape[0]),flags=cv2.INTER_AREA)[...,None]
H=H*np.array([.92,1.0,.88])*0.92
r=b*(1-A)+H*A
# his chin's shadow on the collar
r=r.clip(0,255).astype(np.uint8); cv2.imwrite('media/ghost/pazuzu.png',cv2.resize(r,(704,1408),interpolation=cv2.INTER_AREA))
