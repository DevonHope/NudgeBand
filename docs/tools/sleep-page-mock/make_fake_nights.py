import sys,json,random
sys.path.insert(0, sys.argv[1] if len(sys.argv) > 1 else '.')  # folder with the prototype algo2.py
from algo2 import analyse
random.seed(7)
out=[]
base_t=1_800_000_000 - 20*86400  # arbitrary made-up dates
for d in range(9):
  if d==4: continue
  start=base_t+d*86400 - 4*3600 + random.randint(-1800,1800)  # ~23:00 at UTC-5
  n=1100; a=[]
  onset=random.randint(20,70)
  for i in range(n):
    if i<onset: v=random.choice([600,900,4000,12000,25000]) if random.random()<.5 else 520
    else:
      ph=(i-onset)%190
      if 140<=ph<165 and random.random()<.35: v=random.randint(5000,40000)
      elif random.random()<.025: v=random.randint(5000,60000)
      else: v=random.randint(420,560)
      if random.random()<.004:  # short awakening
        pass
    a.append(v)
  # an awakening
  k=random.randint(300,600)
  for i in range(k,k+random.randint(10,18)): a[i]=random.randint(3000,20000)
  t=[start+i*30 for i in range(n)]
  ws=start+ (n-80)*30; wk= ws+ random.choice([60*random.randint(3,17), 1800])
  kind=2 if wk-ws<1800 else 3
  ev=[(start+30,8,3),(ws,1,30),(wk,kind,0)]
  r=analyse(t,a,ev)
  out.append(dict(t0=start,a=a,stage=r['stage'],ev=[(u,k) for u,k,_ in ev],**{k:(float(v) if not isinstance(v,(list,type(None))) else v) for k,v in r.items() if k not in('stage','mv')}))
json.dump(out,open('fake.json','w'));print(len(out))
