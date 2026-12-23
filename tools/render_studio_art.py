"""Render the original Syncora brushed-metal ribbon artwork (requires NumPy and Pillow)."""
from pathlib import Path
import numpy as np
from PIL import Image, ImageFilter

W, H = 1200, 900
def unit(a):
    return a / np.maximum(np.linalg.norm(a, axis=-1, keepdims=True), 1e-9)

# A continuous, gently twisted strip, formed along three cubic curves.
segments = np.array([
    [[.84,-.78],[.12,-1.02],[-.76,-.76],[-.70,-.24]],
    [[-.70,-.24],[-.64,.24],[.65,-.12],[.70,.34]],
    [[.70,.34],[.76,.82],[-.13,1.00],[-.79,.72]],
])
n = 450
t = np.linspace(0, 1, n)
seg = np.minimum((t*3).astype(int), 2)
u = (t*3-seg)[:,None]
p = segments[seg]
xy = (1-u)**3*p[:,0] + 3*(1-u)**2*u*p[:,1] + 3*(1-u)*u**2*p[:,2] + u**3*p[:,3]
center = np.column_stack((xy[:,0], -xy[:,1], .28*np.sin(2*np.pi*t-.6)))
tangent = unit(np.gradient(center, axis=0))
side = unit(np.cross(tangent, np.array([0.,0.,1.])))
up = unit(np.cross(tangent, side))
twist = .65 + .95*np.sin(2*np.pi*t+.3)
width_dir = side*np.cos(twist[:,None]) + up*np.sin(twist[:,None])
normal_dir = unit(np.cross(tangent, width_dir))
v = np.linspace(-1,1,45)
width = (.19 + .10*np.sin(np.pi*t)**.7)[:,None,None]
mesh = center[:,None,:] + width * (
    v[None,:,None]*width_dir[:,None,:] +
    .12*(1-v[None,:,None]**2)*normal_dir[:,None,:]
)
normals = unit(np.cross(np.gradient(mesh, axis=0), np.gradient(mesh, axis=1)))
# Slight diagonal composition, with a broad margin for the ends.
angle = -.20
rot = np.array([[np.cos(angle),-np.sin(angle),0],[np.sin(angle),np.cos(angle),0],[0,0,1]])
mesh = mesh @ rot.T
normals = normals @ rot.T
scale = 350
screen = np.stack((W*.51+mesh[:,:,0]*scale, H*.48-mesh[:,:,1]*scale, mesh[:,:,2]),axis=-1)
zbuf = np.full((H,W), -1e6, dtype=np.float32)
rgba = np.zeros((H,W,4), dtype=np.uint8)

def shade(norm, tex_u, tex_v):
    norm = unit(norm)
    norm = np.where(norm[...,2:3] < 0, -norm, norm)
    refl = 2*norm[...,2:3]*norm - np.array([0.,0.,1.])
    rx, ry, rz = refl[...,0], refl[...,1], refl[...,2]
    def panel(x, y, sx, sy, strength):
        return strength*np.exp(-((rx-x)/sx)**8-((ry-y)/sy)**8)
    # Long studio softboxes and dark reflectors create the metallic bands.
    light = .12 + .12*(ry+1)/2 + .08*np.maximum(rz,0)
    light += panel(-.38,.59,.80,.22,.76)
    light += panel(.61,.06,.13,.77,.63)
    light += panel(-.70,-.43,.36,.19,.52)
    light += .19*np.exp(-((ry+.72)/.13)**2)
    light -= .12*np.exp(-((ry-.12)/.12)**2)
    light += .016*np.sin(tex_v*1900+tex_u*26) + .009*np.sin(tex_v*830+tex_u*63)
    light = np.clip(light,.035,1)
    return np.clip(light[...,None]*np.array([242.,247.,255.])+np.array([3.,5.,9.]),0,255).astype(np.uint8)

def triangle(indices):
    coords = np.array([screen[i,j] for i,j in indices])
    x0 = max(0,int(np.floor(coords[:,0].min())))
    x1 = min(W-1,int(np.ceil(coords[:,0].max())))
    y0 = max(0,int(np.floor(coords[:,1].min())))
    y1 = min(H-1,int(np.ceil(coords[:,1].max())))
    if x1 < x0 or y1 < y0: return
    a,b,c = coords
    den = (b[1]-c[1])*(a[0]-c[0])+(c[0]-b[0])*(a[1]-c[1])
    if abs(den)<1e-7: return
    yy,xx = np.mgrid[y0:y1+1,x0:x1+1]
    wa = ((b[1]-c[1])*(xx-c[0])+(c[0]-b[0])*(yy-c[1]))/den
    wb = ((c[1]-a[1])*(xx-c[0])+(a[0]-c[0])*(yy-c[1]))/den
    wc = 1-wa-wb
    z = wa*a[2]+wb*b[2]+wc*c[2]
    mask = (wa>=-1e-5)&(wb>=-1e-5)&(wc>=-1e-5)&(z>zbuf[y0:y1+1,x0:x1+1])
    if not mask.any(): return
    weights = np.stack((wa[mask],wb[mask],wc[mask]),axis=-1)
    ns = weights @ np.array([normals[i,j] for i,j in indices])
    us = weights @ np.array([i/(n-1) for i,j in indices])
    vs = weights @ np.array([j/(len(v)-1) for i,j in indices])
    rows,cols = yy[mask],xx[mask]
    rgba[rows,cols,:3] = shade(ns,us,vs)
    rgba[rows,cols,3] = 255
    zbuf[rows,cols] = z[mask]

for i in range(n-1):
    for j in range(len(v)-1):
        triangle([(i,j),(i+1,j),(i+1,j+1)])
        triangle([(i,j),(i+1,j+1),(i,j+1)])

art = Image.fromarray(rgba)
# Render on transparent canvas so the page can blend it into the studio backdrop.
out = Path(__file__).resolve().parents[1]/"web/assets/syncora-ribbon.webp"
art.save(out, "WEBP", quality=88, method=6)
print(out)
