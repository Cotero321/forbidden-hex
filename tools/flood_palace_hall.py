# -*- coding: utf-8 -*-
"""只读：从 BOSS 起点在 .fhpl 蓝图的“有顶可通行格”内泛洪，找出王座殿的真实开口。

用法: python -X utf8 tools/flood_palace_hall.py FHPL [SEAL ...]
  SEAL 可多个，每个形如 u0,u1,v0,v1,y0,y1（闭区间），盒内可通行格视为已封死，用于验证封门方案。
判定:
  可通行 = 空气或非碰撞装饰（地毯/火把/开着的活板门等）。
  有顶   = 该列在此格之上（至 localY 127）存在实心方块；无顶格视为室外。
  泛洪只在 RECT（王座长厅含侧礼拜室）内的有顶可通行格中进行；
  记录两类跨越：OUTDOOR（走到无顶格=露天）与 ROOM（走出 RECT 进入别的有顶空间）。
坐标为源坐标（u 东 / v 南 / localY，未旋转）。不写任何文件。
"""
import struct, sys, zlib
from collections import deque

raw = open(sys.argv[1], 'rb').read()
pos = 4 + 4 + 32
def take(fmt):
    global pos
    v = struct.unpack_from(fmt, raw, pos); pos += struct.calcsize(fmt); return v
W, H, L = take('>iii')
(np_,) = take('>i')
names = []
for _ in range(np_):
    (n,) = take('>H'); names.append(raw[pos:pos + n].decode('utf-8')); pos += n
(nc,) = take('>i')
table = [take('>ii') for _ in range(nc)]

SOFT = ('carpet', 'torch', 'lantern', 'button', 'pressure_plate', 'rail', 'candle', 'flower', 'grass', 'fern',
        'vine', 'lichen', 'sign', 'banner', 'fungus', 'roots', 'sprouts', 'sapling', 'tulip',
        'poppy', 'dandelion', 'orchid', 'allium', 'bluet', 'daisy', 'lily_of', 'rose', 'wart', 'open=true',
        'cobweb', 'snow[layers=1')
def passable(nm):
    b = nm.replace('minecraft:', '')
    if b.startswith('air') or b.startswith('cave_air') or b.startswith('void_air'): return True
    return any(s in b for s in SOFT)
pass_idx = bytes(1 if passable(nm) else 0 for nm in names)

RECT = (172, 64, 340, 304)   # 半开 [u0,v0,u1,v1)：礼拜室外墙以内（不含外扶壁）
Y0, Y1 = 24, 110
EMIT = '--emit' in sys.argv[2:]          # 输出 ROOM 开口的包围盒（SEAL u0,u1,v0,v1,y0,y1），供生成封门表
seals = []
for s in sys.argv[2:]:
    if s == '--emit':
        continue
    if s.startswith('@'):                 # @文件：每行一个封门盒，# 开头为注释
        seals += [tuple(map(int, l.split(','))) for l in open(s[1:], encoding='utf-8')
                  if l.strip() and not l.startswith('#')]
    else:
        seals.append(tuple(map(int, s.split(','))))
emitted = []

cols = {}
def col(cx, cz):
    k = cz * 32 + cx
    if k not in cols:
        off, ln = table[k]; cols[k] = zlib.decompress(raw[off:off + ln])
    return cols[k]
tops = {}
def top(u, v):
    k = (u, v)
    if k not in tops:
        c = col(u >> 4, v >> 4); base = (v & 15) * 16 + (u & 15); t = -1
        for y in range(H - 1, -1, -1):
            if not pass_idx[c[y * 256 + base]]: t = y; break
        tops[k] = t
    return tops[k]
def sealed(u, y, v):
    return any(s[0] <= u <= s[1] and s[2] <= v <= s[3] and s[4] <= y <= s[5] for s in seals)
def free(u, y, v):
    if not (0 <= u < W and 0 <= v < L and 0 <= y < H) or sealed(u, y, v): return False
    return pass_idx[col(u >> 4, v >> 4)[y * 256 + (v & 15) * 16 + (u & 15)]]
def roofed(u, y, v):
    return y < top(u, v)
def in_rect(u, v):
    return RECT[0] <= u < RECT[2] and RECT[1] <= v < RECT[3]

start = (256, 24, 192)
assert free(*start) and roofed(*start), 'start blocked'
seen = {start}; q = deque([start])
cross = {'OUTDOOR': set(), 'ROOM': set()}
while q:
    u, y, v = q.popleft()
    for du, dy, dv in ((1,0,0),(-1,0,0),(0,1,0),(0,-1,0),(0,0,1),(0,0,-1)):
        p = (u + du, y + dy, v + dv)
        if p in seen or not (Y0 <= p[1] <= Y1) or not free(*p): continue
        if not roofed(*p):
            cross['OUTDOOR'].add(p); continue
        if not in_rect(p[0], p[2]):
            cross['ROOM'].add(p); continue
        seen.add(p); q.append(p)
print(f'interior cells {len(seen)}; seals {seals}')
total = 0
for kind, cells in cross.items():
    left = set(cells)
    while left:
        s0 = left.pop(); comp = [s0]; dq = deque([s0])
        while dq:
            a = dq.popleft()
            for du in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    for dv in (-1, 0, 1):
                        b = (a[0] + du, a[1] + dy, a[2] + dv)
                        if b in left: left.remove(b); comp.append(b); dq.append(b)
        total += 1
        us = [c[0] for c in comp]; ys = [c[1] for c in comp]; vs = [c[2] for c in comp]
        print(f'{kind:7s} {len(comp):5d} cells  u {min(us)}..{max(us)}  v {min(vs)}..{max(vs)}  y {min(ys)}..{max(ys)}')
        if kind == 'ROOM':
            emitted.append((min(us), max(us), min(vs), max(vs), min(ys), max(ys)))
print('openings', total, 'room', len(emitted))
if EMIT:
    for b in sorted(emitted):
        print('SEAL ' + ','.join(map(str, b)))
if total == 0:
    print('SEALED: no passable roofed path leaves the hall')
