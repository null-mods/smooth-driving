"""python animals.py [animals-*.csv]  -- keep the three CSVs together."""
from pathlib import Path
import csv, sys
folder=Path.home()/'Zomboid'/'SmoothDriveProfiler'
path=Path(sys.argv[1]) if len(sys.argv)>1 else max(folder.glob('animals-*.csv'),default=None)
if not path: sys.exit("No capture found")
def rows(name):
    with path.with_name(path.name.replace("animals-",name+"-",1)).open(encoding="utf-8-sig") as f:
        for r in csv.DictReader(f):
            if None not in r.values(): yield r
def key(r):return int(r['frame']),int(r['chunk_index'])
frames={int(r['frame']):r for r in rows('drive')}
root='zombie.characters.animals.AnimalPopulationManager.addChunkToWorld'
stages={key(r):r for r in rows('stages') if r['method']==root and int(r['frame']) in frames}
animals=[{k:int(v) for k,v in r.items()} for r in rows('animals') if int(r['frame']) in frames]
if not animals:sys.exit("No matching data")
parts=['constructor_only_ns','load_in_ctor_ns','load_outside_ctor_ns','other_ns']
print('Matched animal rows / population stages:',len(animals),len(stages))
if set(map(key,animals))!=set(stages) or len(animals)!=len(stages):sys.exit('Incomplete or unpaired capture')
print('Dropped records:',max(int(f['dropped']) for f in frames.values()))
for r in animals:
    s=stages[key(r)]
    if not (r['population_ns']==int(s['total_ns'])==sum(r[k] for k in parts) and
            min(r[k] for k in parts)>=0 and 0<=r['xml_in_load_ns']<=r['load_in_ctor_ns']+r['load_outside_ctor_ns']
            and r['incomplete']==0 and (r['wx'],r['wy'])==(int(s['wx']),int(s['wy']))):
        sys.exit(f"Invalid measurement at {key(r)}")
for group,rs in [('All',animals),('Target',[r for r in animals if (r['wx'],r['wy'])==(960,1024)])]:
    print(group,len(rs),'rows')
    for k in ['population_ns','constructors','loads','xml_calls',*parts,'xml_in_load_ns']:
        n=sum(r[k] for r in rs)
        print(k.replace('_ns','_ms'), round(n/1e6,4) if k.endswith('_ns') else n)
print('XML time is included in Load. Constructor-only excludes Load.')
for r in sorted(animals,key=lambda x:x['population_ns'],reverse=True)[:8]:
    f=frames[r['frame']]
    print(f"{key(r)} ({r['wx']},{r['wy']}) {int(f['elapsed_ms'])/1000}s {float(f['kmh']):.1f} km/h | interval {int(f['interval_us'])/1000:.3f} ms | population {r['population_ns']/1e6:.3f} ms | constructors {r['constructors']} | loads {r['loads']}")

