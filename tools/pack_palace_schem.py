# -*- coding: utf-8 -*-
"""把精修王庭 .schem（Sponge v2, 512x128x512）切成 32x32 个区块柱资源，供世界生成按区块解压。

输出格式（大端）:
  magic 'FHPL' | int version=1 | 32 字节源文件 SHA256
  int width,height,length (512,128,512)
  int paletteSize, 然后每项: UTF 字符串(short 长度 + UTF-8) 方块状态
  int columnCount=1024, 然后每项 (int offset, int length)，按 cz*32+cx 排列
  各区块柱数据: zlib( 16*16*128 字节, 顺序 y,z,x，值为调色板索引 )
要求调色板 < 256。
"""
import gzip, hashlib, struct, sys, zlib

SRC = sys.argv[1]
DST = sys.argv[2]
src_bytes = open(SRC, 'rb').read()
sha = hashlib.sha256(src_bytes).digest()
raw = gzip.decompress(src_bytes)

# ---------- 最小 NBT 解析：只取尺寸、调色板、BlockData ----------
pos = 0
def u8():
    global pos; v = raw[pos]; pos += 1; return v
def i16():
    global pos; v = struct.unpack_from('>h', raw, pos)[0]; pos += 2; return v
def i32():
    global pos; v = struct.unpack_from('>i', raw, pos)[0]; pos += 4; return v
def s():
    global pos; n = struct.unpack_from('>H', raw, pos)[0]; pos += 2; v = raw[pos:pos + n].decode('utf-8'); pos += n; return v
def payload(t):
    global pos
    if t == 1: return u8()
    if t == 2: return i16()
    if t == 3: return i32()
    if t == 4: pos += 8; return None
    if t == 5: pos += 4; return None
    if t == 6: pos += 8; return None
    if t == 7: n = i32(); v = raw[pos:pos + n]; pos += n; return v
    if t == 8: return s()
    if t == 9:
        et = u8(); n = i32(); return [payload(et) for _ in range(n)]
    if t == 10:
        out = {}
        while True:
            tt = u8()
            if tt == 0: return out
            name = s(); out[name] = payload(tt)
    if t == 11: n = i32(); pos += 4 * n; return None
    if t == 12: n = i32(); pos += 8 * n; return None
    raise ValueError(f'tag {t}')
assert u8() == 10; s()
root = payload(10)
W, H, L = root['Width'], root['Height'], root['Length']
assert (W, H, L) == (512, 128, 512), (W, H, L)
pal = root['Palette']
names = [None] * len(pal)
for name, idx in pal.items():
    names[idx] = name
assert None not in names and len(names) < 256, len(names)
assert root.get('BlockEntities', []) == [], 'block entities not supported'
data = root['BlockData']

# ---------- varint 解码到 bytearray[y][z][x] ----------
vol = bytearray(W * H * L)
i = j = 0; n = len(data)
while i < n:
    v = data[i]
    if v & 0x80:
        v = (v & 0x7f) | (data[i + 1] << 7); i += 2
    else:
        i += 1
    vol[j] = v; j += 1
assert j == W * H * L, j

# ---------- 切区块柱 ----------
plane = W * L
cols = []
for cz in range(32):
    for cx in range(32):
        buf = bytearray(16 * 16 * H)
        k = 0
        for y in range(H):
            base = y * plane
            for z in range(cz * 16, cz * 16 + 16):
                row = base + z * W + cx * 16
                buf[k:k + 16] = vol[row:row + 16]; k += 16
        cols.append(zlib.compress(bytes(buf), 9))

head = bytearray(b'FHPL') + struct.pack('>i', 1) + sha + struct.pack('>iii', W, H, L)
head += struct.pack('>i', len(names))
for nm in names:
    b = nm.encode('utf-8'); head += struct.pack('>H', len(b)) + b
head += struct.pack('>i', len(cols))
offset = len(head) + 8 * len(cols)
table = bytearray()
for c in cols:
    table += struct.pack('>ii', offset, len(c)); offset += len(c)
out = bytes(head + table + b''.join(cols))
open(DST, 'wb').write(out)

# ---------- 自检：随机抽查与关键点 ----------
import random
rnd = random.Random(42)
def read_back(x, y, z):
    c = cols[(z // 16) * 32 + x // 16]
    blk = zlib.decompress(c)
    return blk[y * 256 + (z % 16) * 16 + (x % 16)]
for _ in range(2000):
    x, y, z = rnd.randrange(W), rnd.randrange(H), rnd.randrange(L)
    assert read_back(x, y, z) == vol[y * plane + z * W + x]
for nm, (x, y, z) in {'boss_start_below': (256, 23, 192), 'door_below': (256, 23, 288), 'throne_below': (256, 31, 88)}.items():
    print(nm, names[read_back(x, y, z)])
print('palette', len(names), 'columns', len(cols), 'bytes', len(out), 'src_sha', sha.hex()[:16])
print('dst_sha', hashlib.sha256(out).hexdigest()[:16])
