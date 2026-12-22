# True in-level average: total frames / total time over the [RSX FPS] lines after the level starts.
# A line covers n presents with n*avg_ms ~= its window (>= 1 s, >= its longest interval).
import re, sys, math
P = re.compile(r'\[RSX FPS\] display=([\d.]+).*?avg_ms=([\d.]+).*?max_ms=([\d.]+)')
def level(path):
    frames = time = 0.0; worst = 0.0; stalls = 0; on = False; env = []; mids = []
    for l in open(path, encoding='utf-8', errors='replace'):
        if 'env.txt: ' in l:
            v = l.split('env.txt: ')[1].strip()
            if v.split('=')[0] not in ('PAD_LOG', 'PS3RECOMP_VK_FPS'): env.append(v)
        if 'voiceover.fsb' in l: on = True
        if '.bik' in l: on = False   # after ~3 min without input the game plays a 30 fps video
        m = on and P.search(l)
        if not m: continue
        f, avg, mx = map(float, m.groups())
        if avg <= 0: continue
        n = max(math.ceil(mx / avg - 1e-6), math.ceil(1000 / avg - 1e-6))
        frames += n; time += n * avg / 1000; worst = max(worst, mx); stalls += mx > 1000; mids.append(avg)
    mids.sort()
    return frames, time, worst, stalls, mids[len(mids)//2] if mids else 0, ' '.join(env) or 'default'
# self-check: 3 frames, one of them 5.9 s long, is 3 frames in ~6 s
assert max(math.ceil(5919.87/2012.90), math.ceil(1000/2012.90)) == 3
for p in sys.argv[1:]:
    fr, t, w, s, med, env = level(p)
    if t: print(f"{p[-19:-4]}  true avg {fr/t:5.1f} fps  ({fr:.0f} frames / {t:.0f} s)  median frame {med:5.1f} ms  stalls>1s {s:2d}  worst {w/1000:4.1f} s  {env[:70]}")
