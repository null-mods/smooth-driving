"""Analyze paired SmoothDrive 0.2 CSV files. Use python stages.py [stages-...csv]."""
import csv,sys
from pathlib import Path
from collections import defaultdict,Counter
folder=Path.home()/'Zomboid'/'SmoothDriveProfiler'
file=Path(sys.argv[1]) if len(sys.argv)>1 else max(folder.glob('stages-*.csv'),default=None)
if not file: sys.exit('No stage capture.')
drive=file.with_name(file.name.replace('stages-','drive-'))
with drive.open(encoding='utf8') as f:
    frames={int(r['frame']):r for r in csv.DictReader(f) if r.get('frame')}
groups=defaultdict(list)
with file.open(encoding='utf8') as f:
    for row in csv.DictReader(f):
        if row.get('sample') is None:continue
        key=int(row['frame']),int(row['chunk_index'])
        groups[key].append(row)
if not groups:sys.exit('No chunks recorded yet.')
records=[]
for (frame,num),rows in groups.items():
    if frame not in frames or rows[-1]['site']!='-1':continue
    f=frames[frame]
    tail=rows[-1]
    total=int(tail['chunk_ns'])
    if sum(int(r['total_ns']) for r in rows)!=total or min(int(r['total_ns']) for r in rows)<0:
        raise ValueError(f'Invalid timing for {frame}/{num}')
    top=max(rows,key=lambda r:int(r['total_ns']))
    records.append((total,frame,num,f,tail,top,rows))
print('Paired chunks:',len(records),'of',len(groups),'Expected:',sum(int(f['chunks']) for f in frames.values()))
print('Dropped records:',max(int(f['dropped']) for f in frames.values()))
print('Incomplete calls:',sum(int(r[4]['incomplete']) for r in records))
print('Largest contributor per chunk >=20ms:',Counter(r[5]['method'] for r in records if r[0]>=20e6))
print('Slowest chunks (wall time in ms)')
for total,frame,num,f,tail,top,rows in sorted(records,reverse=True)[:12]:
    print(f"Frame {frame}/{num} at {int(f['elapsed_ms'])/1000:.3f}s | {float(f['kmh']):.1f} km/h | chunk ({tail['wx']},{tail['wy']}) {total/1e6:.3f} | interval {int(f['interval_us'])/1000:.3f} | GC {f['gc_ms']}")
    for r in sorted(rows,key=lambda r:int(r['total_ns']),reverse=True)[:3]:
        print(f"  {r['site']} {r['method']} {int(r['total_ns'])/1e6:.3f} ms | {r['calls']} calls | max {int(r['max_ns'])/1e6:.3f}")
    if tail['sample']: print('  Sample:',tail['sample'])

