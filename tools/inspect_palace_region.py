# -*- coding: utf-8 -*-
"""只读查看 .fhpl 宫城蓝图的局部剖面（源坐标 u 东 / v 南 / localY，未旋转）。

用法:
  python -X utf8 tools/inspect_palace_region.py FHPL plan  Y  U0 U1 V0 V1   # 水平切片，行=v，列=u
  python -X utf8 tools/inspect_palace_region.py FHPL elev  V  U0 U1 Y0 Y1   # 固定 v 的立面，行=y(自上而下)，列=u
  python -X utf8 tools/inspect_palace_region.py FHPL side  U  V0 V1 Y0 Y1   # 固定 u 的侧剖，行=y，列=v
  python -X utf8 tools/inspect_palace_region.py FHPL count U0 U1 V0 V1 Y0 Y1 # 区域内方块统计
区间均为闭区间。只读，不写任何文件。
"""
import struct, sys, zlib

raw = open(sys.argv[1], 'rb').read()
pos = 0
def take(fmt):
    global pos
    v = struct.unpack_from(fmt, raw, pos); pos += struct.calcsize(fmt); return v
assert raw[:4] == b'FHPL'; pos = 4
take('>i'); pos += 32
W, H, L = take('>iii')
(np_,) = take('>i')
names = []
for _ in range(np_):
    (n,) = take('>H'); names.append(raw[pos:pos + n].decode('utf-8')); pos += n
(nc,) = take('>i')
table = [take('>ii') for _ in range(nc)]
cache = {}
def col(cx, cz):
    k = cz * 32 + cx
    if k not in cache:
        off, ln = table[k]; cache[k] = zlib.decompress(raw[off:off + ln])
    return cache[k]
def at(u, y, v):
    return col(u >> 4, v >> 4)[y * 256 + (v & 15) * 16 + (u & 15)]

SYM = '#%@&$*+=ox~^!?abcdefghijklmnpqrstuvwyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789'
used = {}
def sym(i):
    nm = names[i]
    if nm.startswith('minecraft:air') or nm.startswith('minecraft:cave_air'): return '.'
    if i not in used: used[i] = SYM[len(used) % len(SYM)]
    return used[i]
def short(nm):
    return nm.replace('minecraft:', '')

mode = sys.argv[2]; a = list(map(int, sys.argv[3:]))
if mode == 'plan':
    y, u0, u1, v0, v1 = a
    print(f'plan localY={y}  cols u {u0}..{u1}')
    for v in range(v0, v1 + 1):
        print(f'v{v:4d} ' + ''.join(sym(at(u, y, v)) for u in range(u0, u1 + 1)))
elif mode == 'elev':
    v, u0, u1, y0, y1 = a
    print(f'elev v={v}  cols u {u0}..{u1}')
    for y in range(y1, y0 - 1, -1):
        print(f'y{y:4d} ' + ''.join(sym(at(u, y, v)) for u in range(u0, u1 + 1)))
elif mode == 'side':
    u, v0, v1, y0, y1 = a
    print(f'side u={u}  cols v {v0}..{v1}')
    for y in range(y1, y0 - 1, -1):
        print(f'y{y:4d} ' + ''.join(sym(at(u, y, v)) for v in range(v0, v1 + 1)))
elif mode == 'count':
    u0, u1, v0, v1, y0, y1 = a
    cnt = {}
    for y in range(y0, y1 + 1):
        for v in range(v0, v1 + 1):
            for u in range(u0, u1 + 1):
                i = at(u, y, v); cnt[i] = cnt.get(i, 0) + 1
    for i, c in sorted(cnt.items(), key=lambda t: -t[1]):
        print(f'{c:8d}  {short(names[i])}')
else:
    raise SystemExit('mode?')
if used:
    print('legend:')
    for i, ch in used.items():
        print(f'  {ch} = {short(names[i])}')
