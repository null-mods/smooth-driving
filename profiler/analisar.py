"""Uso: python analisar.py [arquivo.csv]"""
import sys, csv, math
from pathlib import Path
folder = Path.home() / 'Zomboid' / 'SmoothDriveProfiler'
file = Path(sys.argv[1]) if len(sys.argv)>1 else max(folder.glob('drive-*.csv'),key=lambda f:f.stat().st_mtime,default=None)
if not file:
    sys.exit('Nenhuma captura em '+str(folder))
with file.open(encoding='utf-8') as stream:
    rows = [{k:float(v) for k,v in row.items()} for row in csv.DictReader(stream)
            if row.get('dropped') and float(row['interval_us'])>0]
if not rows:
    sys.exit('Sem intervalos completos. Dirija por mais tempo.')
print(file)
print('Amostras perdidas até o último registro:',int(rows[-1]['dropped']))
for label, group in [('Motorista',rows),('Em movimento',[r for r in rows if abs(r['kmh'])>=5]),
                     ('Com integração',[r for r in rows if r['chunks']]),
                     ('Sem integração',[r for r in rows if not r['chunks']])]:
    if not group: continue
    t=sorted(r['interval_us']/1000 for r in group)
    def pct(p): return t[math.ceil(len(t)*p)-1]
    print(f'{label} | n={len(t)} | mediana {pct(.5):.2f} | P95 {pct(.95):.2f} | P99 {pct(.99):.2f} | máx {t[-1]:.2f} ms | >50 ms {sum(v>50 for v in t)}')
print('Maiores intervalos em movimento. Tempos em ms, exceto instante em segundos.')
print('    seg   km/h intervalo   lógica   render     mapa   chunks  posição      gap       GC    fila')
for r in sorted((r for r in rows if abs(r['kmh'])>=5),key=lambda r:-r['interval_us'])[:12]:
    print(f"{r['elapsed_ms']/1000:7.2f} {r['kmh']:6.1f}", ' '.join(f"{r[key+'_us']/1000:8.2f}" for key in 'interval logic render map chunk position gap'.split()),f"{r['gc_ms']:8.0f} {r['queue_end']:7.0f}")
print('Os tempos se sobrepõem. GC é uma variação de contador da JVM, não uma pausa medida.')
if not any(r['logic_us'] for r in rows) or not any(r['render_us'] for r in rows):
    print('Verifique os patches no console.txt. Há etapas sem medições.')

