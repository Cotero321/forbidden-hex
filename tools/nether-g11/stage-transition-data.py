"""Clone versioned E data into F without changing any legacy resource bytes."""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
C = ROOT / 'build/nether-g11f-snapshot-v1'
PLAN = Path('E:/项目文件/协作资料/ForbiddenHex/地狱生态扩展/2026-11-12_双层下界方案')
EV = PLAN / '实施_G11f_荒地过渡'

def read(p):
    return json.loads(p.read_text(encoding='utf-8-sig'))

def save(p, value):
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(value, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')

def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()

data = C / 'src/main/resources/data'
parsed = 0
for p in (C / 'src').rglob('*.json'):
    raw = p.read_bytes()
    assert b'\x00' not in raw, f'Raw NUL in {p.relative_to(C)}'
    read(p)
    parsed += 1
legacy = [dict(path=p.relative_to(C).as_posix(), sha256=sha(p))
          for p in data.rglob('*.json')
          if 'g11e' in p.relative_to(data).as_posix()]
created = []
for p in list(data.rglob('*.json')):
    relative = p.relative_to(data).as_posix()
    if 'g11e' not in relative:
        continue
    dest = data / relative.replace('g11e', 'g11f')
    assert not dest.exists(), str(dest)
    text = p.read_text(encoding='utf-8-sig').replace('g11e', 'g11f')
    value = json.loads(text)
    if '/configured_feature/' in '/'+relative:
        value['type'] = value['type'].replace('nether_outcrop_g11f', 'nether_outcrop_g11e').replace('nether_scrub_g11f', 'nether_scrub_g11e')
    if '/structure/' in '/'+relative:
        assert value['generation_version'] == 14
        value['generation_version'] = 15
    save(dest, value)
    created.append(dest.relative_to(C).as_posix())

save(data/'minecraft/worldgen/world_preset/normal.json', read(data/'forbidden_hex/worldgen/world_preset/dual_layer_nether_g11f_v1.json'))
for rel in ['minecraft/tags/worldgen/biome/is_nether.json'] + [
    'forbidden_hex/tags/worldgen/biome/'+n+'.json'
    for n in ['upper_nether', 'lower_nether', 'ecological_nether']
]:
    p = data / rel
    value = read(p)
    value['values'] += [s.replace('g11e', 'g11f') for s in value['values']
                        if isinstance(s, str) and 'g11e' in s]
    save(p, value)

for row in legacy:
    assert sha(C / row['path']) == row['sha256']
save(EV/'legacy-e-resource-protection.json', legacy)
save(EV/'version-data-staging.json', dict(parsed_json_without_raw_nul=parsed,
     created_f_files=created, e_files_unchanged=len(legacy)))
print(json.dumps(dict(parsed=parsed, created=len(created), e_unchanged=len(legacy))))
