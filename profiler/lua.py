import csv, re, sys, collections

def mod_of(path):
    p = path.replace('\\', '/')
    m = re.search(r'/mods/([^/]+)/', p)
    w = re.search(r'/(\d{7,})/mods/([^/]+)/', p)
    if w: return w.group(2) + ' [' + w.group(1) + ']'
    if m: return m.group(1)
    if '/media/lua/' in p or p.startswith('media/'): return '(vanilla) ' + p.split('/media/lua/')[-1].split('/')[0]
    return p[:60]

def main(path, only='LoadGridsquare', top=15):
    rows = list(csv.DictReader(open(path, encoding='utf-8-sig')))
    events = collections.defaultdict(float)
    for r in rows: events[r['event']] += int(r['total_ns'])
    print('Lua time by event (ms):')
    for e, ns in sorted(events.items(), key=lambda x: -x[1])[:10]:
        print('  %-28s %10.0f' % (e, ns / 1e6))
    sel = [r for r in rows if r['event'] == only]
    total = sum(int(r['total_ns']) for r in sel)
    print('\nEvent %s: %.0f ms, %d handlers' % (only, total / 1e6, len(sel)))
    mods = collections.defaultdict(lambda: [0, 0, 0, 0])
    for r in sel:
        m = mods[mod_of(r['file'])]
        m[0] += int(r['total_ns']); m[1] += int(r['calls']); m[2] = max(m[2], int(r['max_ns'])); m[3] += int(r['slow_calls'])
    print('\nBy mod:  total ms   share   calls    us/call  max ms  calls>=2ms')
    for name, (ns, calls, mx, slow) in sorted(mods.items(), key=lambda x: -x[1][0])[:top]:
        print('  %9.0f %6.1f%% %9d %8.1f %7.1f %8d  %s' % (ns / 1e6, 100 * ns / total, calls, ns / max(calls, 1) / 1e3, mx / 1e6, slow, name))
    print('\nTop handlers (file : function):')
    for r in sorted(sel, key=lambda r: -int(r['total_ns']))[:top]:
        print('  %9.0f ms %9d calls %7.1f us/call  max %6.1f ms  %s : %s' % (int(r['total_ns']) / 1e6, int(r['calls']), int(r['total_ns']) / max(int(r['calls']), 1) / 1e3, int(r['max_ns']) / 1e6, '/'.join(r['file'].replace('\\', '/').split('/')[-4:]), r['function']))

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else 'LoadGridsquare')
