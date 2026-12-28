"""Compare front-end frame time, buffer waits and missed frames in non-sensitive gfxinfo dumps."""
from pathlib import Path
import sys,statistics as stats
def frames(path):
    raw=Path(path).read_text(encoding="utf-8",errors="ignore")
    rows=[]
    for line in raw.splitlines():
        if line.startswith("0,"):
            try:
                v=[int(n) for n in line.strip(",").split(",")]
                if len(v)>15 and v[13]-v[1]<2000000000:rows.append(v)
            except Exception:pass
    if not rows:return
    print(len(rows),"frames")
    for label,left,right in [("frame",1,13),("sync delay",1,5),("UI thread",5,9),("draw commands",11,12),("swap await",12,13),("dequeue",None,14),("queue",None,15)]:
        data=sorted([(a[right]-(a[left] if left else 0))/1e6 for a in rows])
        print(label,[round(data[min(len(data)-1,int(f*len(data)))],1) for f in [.5,.9,.95,1]])
    steps=[(b[1]-a[1])/1e6 for a,b in zip(rows,rows[1:]) if 2<(b[1]-a[1])/1e6<85]
    if steps:print('Frame intervals',len(steps),'median',round(stats.median(steps),2),'mean',round(stats.mean(steps),2),'>25ms',len([v for v in steps if v>25]))
if __name__=="__main__":
    for p in sys.argv[1:]:frames(p)
