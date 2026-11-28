"""Experimental offline CBZ compression; requires Pillow and numpy."""
import io, math, zipfile
from PIL import Image, ImageDraw, ImageFont
import numpy as np
W,H=2400,3200

def archive(pages):
    b=io.BytesIO()
    with zipfile.ZipFile(b,'w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for i,(ext,data) in enumerate(pages,1):
            z.writestr(f'pages/p{i:05d}.{ext}',data)
    return b.getvalue()

def probe(im):
    a=np.asarray(im,dtype=np.int16); dark=a<80; result=[]
    for name,fmt,kw in [('Original','PNG',{}),('Optimized PNG','PNG',{'optimize':True})]+[(f'JPEG {q}','JPEG',{'quality':q,'optimize':True}) for q in (95,88,78)]:
        buf=io.BytesIO(); im.save(buf,fmt,**kw); data=buf.getvalue()
        with Image.open(io.BytesIO(data)) as d:
            assert d.size==im.size
            b=np.asarray(d.convert(im.mode),dtype=np.int16)
        err=(a-b).astype(np.float32)**2; mse=float(err.mean())
        psnr=math.inf if mse==0 else 10*math.log10(255**2/mse)
        recall=float((b[dark]<128).mean()) if dark.any() else 1
        tile=max(float(err[y:y+128,x:x+128].mean()) for y in range(0,H,128) for x in range(0,W,128))
        ext='png' if fmt=='PNG' else 'jpg'
        result.append((name,ext,data,len(archive([(ext,data)])),psnr,recall,tile))
    return result

def choose(rows,mode):
    if mode=='Original': return rows[0]
    # Experimental quality gates, not a human readability guarantee.
    p,r,t={'High':(42,.999,100),'Balanced':(36,.995,225),'Small':(32,.990,400)}[mode]
    valid=[v for v in rows if v[4]>=p and v[5]>=r and v[6]<=t]
    best=min(valid,key=lambda v:(v[3],v[4]!=math.inf))
    lossless=min((v for v in valid if v[4]==math.inf),key=lambda v:v[3])
    return lossless if lossless[3]<=best[3]*1.03 else best

def fixture(scan):
    rng=np.random.default_rng(48)
    if scan:
        small=Image.fromarray(rng.integers(45,210,(160,120),dtype=np.uint8)).resize((W,H),Image.Resampling.BICUBIC)
        im=Image.fromarray(np.clip(np.asarray(small,dtype=np.float32)+rng.normal(0,7,(H,W)),0,255).astype(np.uint8))
    else: im=Image.new('L',(W,H),255)
    d=ImageDraw.Draw(im)
    for y in (100,1120,2140):
        for x in (100,1220):
            d.rectangle((x,y,x+1070,y+950),outline=0,width=7)
            for k in range(25): d.line((x+20+k*39,y+30,x+500,y+740),fill=12,width=2)
            d.ellipse((x+80,y+710,x+1010,y+935),fill=250,outline=0,width=4)
            for j,sz in enumerate((42,30,20)):
                d.text((x+155,y+770+j*42),'Small dialogue: 0123456789',font=ImageFont.truetype('DejaVuSans.ttf',sz),fill=5)
    return im

def main():
    modes=('Original','High','Balanced','Small'); books={m:[] for m in modes}
    for scan in (False,True):
        rows=probe(fixture(scan))
        print('scan' if scan else 'lineart',[(v[0],v[3],round(v[4],2),round(v[5],4),round(v[6],2)) for v in rows])
        for m in modes:
            v=choose(rows,m); print(m,v[0],v[3]); books[m].append((v[1],v[2]))
    base=len(archive(books['Original']))
    for m in modes:
        data=archive(books[m]); assert len(data)<=base
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            assert z.testzip() is None
            for n in z.namelist():
                with Image.open(io.BytesIO(z.read(n))) as im: assert im.size==(W,H)
        print('CBZ',m,len(data),round(100*(1-len(data)/base),2))
    assert books['Balanced'][0][0]=='png' and books['Balanced'][1][0]=='jpg'
    print('PASS mixed PNG/JPEG CBZ, exact dimensions, no archive growth')
if __name__=='__main__': main()
