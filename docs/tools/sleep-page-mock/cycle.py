import json,sys
import numpy as np
d=json.load(open(sys.argv[1])); out=[]
for n in d:
  st=n['stage'][int(n['on']):int(n['end'])]
  x=np.array([1.0 if s=='restless' else 0.0 for s in st]); x=np.convolve(x,np.ones(10)/10,'same'); x-=x.mean()
  best=(0,None)
  for lag in range(120,241):
    if len(x)<=lag: break
    a,b=x[:-lag],x[lag:]
    if a.std()==0 or b.std()==0: continue
    r=np.corrcoef(a,b)[0,1]
    if r>best[0]: best=(r,lag)
  if best[0]>=0.2: out.append(best[1]/2)
print(int(np.median(out)) if len(out) else 'null', len(out), len(d))
