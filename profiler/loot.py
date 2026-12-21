"""python loot.py [loot-*.csv]  -- keep the drive, stages and loot CSVs of the same session together."""
from pathlib import Path
import csv, sys, statistics, collections
folder=Path.home()/'Zomboid'/'SmoothDriveProfiler'
path=Path(sys.argv[1]) if len(sys.argv)>1 else max(folder.glob('loot-*.csv'),default=None)
if not path: sys.exit("No capture found")
def rows(name):
    with path.with_name(path.name.replace("loot-",name+"-",1)).open(encoding="utf-8-sig") as f:
        for r in csv.DictReader(f):
            if None not in r.values(): yield r
LG='zombie.iso.IsoChunk.loadGridSquareIfNeeded'
frames={int(r['frame']):r for r in rows('drive')}
chunk_ns={}; lg={}
for r in rows('stages'):
    k=(int(r['frame']),int(r['chunk_index']))
    chunk_ns[k]=int(r['chunk_ns'])
    if r['method']==LG: lg[k]=(int(r['total_ns']),int(r['calls']))
fills=[]; checks={}
with path.open(encoding='utf-8-sig') as f:
    for r in csv.DictReader(f):
        if int(r['frame']) not in frames: continue
        k=(int(r['frame']),int(r['chunk_index']))
        if r['kind']=='fill': fills.append((k,r))
        else: checks[k]=r
print('Dropped records:',max(int(f['dropped']) for f in frames.values()))
print('Chunks with loot rows:',len({k for k,_ in fills}),'of',len(chunk_ns),' fills:',len(fills))
bad=sum(int(r['incomplete']) for _,r in fills)+sum(int(r['incomplete']) for r in checks.values())
print('Incomplete scopes:',bad)
ms=lambda n:round(n/1e6,3)
tot_fill=sum(int(r['total_ns']) for _,r in fills)
tot_lg=sum(v[0] for v in lg.values())
tot_check=sum(int(r['total_ns']) for r in checks.values())
print(f"loadGridSquareIfNeeded total {ms(tot_lg)} ms | ItemPicker.checkObject {ms(tot_check)} ms | fillContainer {ms(tot_fill)} ms")
print("fillContainer share of LG:",f"{100*tot_fill/max(tot_lg,1):.0f}%")
print("Nested scopes are included in their parents. Do not add the columns together.")
print('\nBy scope, inside fillContainer (outermost calls, inclusive):')
for n in ['roll','proc','add','cont','type','mod','chance','find']:
    c=sum(int(r[n+'_calls']) for _,r in fills); t=sum(int(r[n+'_ns']) for _,r in fills)
    print(f"  {n:7} calls {c:8}  {ms(t):10} ms  {100*t/max(tot_fill,1):5.1f}% of fill  {t/max(c,1)/1e3:8.1f} us/call")
print('\nFirst-time test: duration by order of the call for each container type (session-wide order).')
by=collections.defaultdict(list)
for _,r in fills: by[r['container_type']].append((int(r['type_seq']),int(r['total_ns'])))
print('  type             calls   1st ms   2nd ms   3rd-10th median ms   after 10th median ms')
for t,v in sorted(by.items(),key=lambda x:-sum(d for _,d in x[1]))[:12]:
    v.sort()
    g=lambda lo,hi:[d for s,d in v if lo<=s<=hi]
    med=lambda xs:ms(statistics.median(xs)) if xs else '-'
    first=g(1,1); second=g(2,2)
    print(f"  {t[:16]:16} {len(v):6} {ms(first[0]) if first else '-':>8} {ms(second[0]) if second else '-':>8} {med(g(3,10)):>20} {med(g(11,10**9)):>22}")
print('\nBy container type: total ms, calls, median ms, max ms')
for t,v in sorted(by.items(),key=lambda x:-sum(d for _,d in x[1]))[:10]:
    d=[x for _,x in v]
    print(f"  {t[:20]:20} {ms(sum(d)):10} ms {len(d):6} calls median {ms(statistics.median(d))} max {ms(max(d))}")
print('\nSlowest single fillContainer calls:')
for k,r in sorted(fills,key=lambda x:-int(x[1]['total_ns']))[:10]:
    f=frames[k[0]]
    print(f"  {int(f['elapsed_ms'])/1000}s {float(f['kmh']):.0f} km/h ({r['wx']},{r['wy']}) {r['container_type']} seq {r['seq']} (#{r['type_seq']} of type) items {r['items']} | {ms(int(r['total_ns']))} ms | roll {ms(int(r['roll_ns']))} find {ms(int(r['find_ns']))} type {ms(int(r['type_ns']))} mod {ms(int(r['mod_ns']))} chance {ms(int(r['chance_ns']))}")
print('\nSlow chunks (20 ms or more): how much is loot?')
for k,n in sorted(chunk_ns.items(),key=lambda x:-x[1]):
    if n<20e6: break
    fl=sum(int(r['total_ns']) for kk,r in fills if kk==k); ck=int(checks[k]['total_ns']) if k in checks else 0
    f=frames[k[0]]
    print(f"  {int(f['elapsed_ms'])/1000}s {float(f['kmh']):.0f} km/h chunk {ms(n)} ms | LG {ms(lg.get(k,(0,0))[0])} | checkObject {ms(ck)} | fillContainer {ms(fl)} ({sum(1 for kk,_ in fills if kk==k)} containers)")
