"""Read F source/resource contracts, preserve old versions, optionally freeze inputs."""
import argparse
import hashlib
import json
from pathlib import Path

p = argparse.ArgumentParser()
p.add_argument('--evidence', type=Path, required=True)
p.add_argument('--freeze', action='store_true')
a = p.parse_args()
ROOT = Path(__file__).resolve().parents[2]
C = ROOT / 'build/nether-g11f-snapshot-v1'
EV = a.evidence

def read(p): return json.loads(p.read_text(encoding='utf-8-sig'))
def sha(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def save(name, value): (EV/name).write_text(json.dumps(value, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')

base = read(EV/'snapshot-source-manifest.json')
protected = []
allowed_tags = {'is_nether','upper_nether','lower_nether','ecological_nether'}
for row in base:
    rel = row['path']
    if '/data/' not in rel or '/worldgen/' not in rel:
        continue
    if rel.endswith('/world_preset/normal.json') or ('/tags/' in rel and Path(rel).stem in allowed_tags):
        continue
    assert sha(C/rel) == row['sha256'], rel
    protected.append(row)
save('legacy-worldgen-protection.json', protected)
for name in ['build.gradle','gradle.properties','settings.gradle']:
    row = next(row for row in base if row['path']==name)
    assert sha(C/name) == row['sha256'], name

data = C/'src/main/resources/data'
f_files = []
for f in data.rglob('*.json'):
    relative = f.relative_to(data).as_posix()
    if 'g11f' not in relative:
        continue
    f_files.append(relative)
    obj = read(f)
    def refs(value):
        if isinstance(value, dict):
            for item in value.values(): refs(item)
        elif isinstance(value, list):
            for item in value: refs(item)
        elif isinstance(value, str) and value.startswith('#forbidden_hex:') and 'g11f' in value:
            assert (data/'forbidden_hex/tags/worldgen/biome'/(value.split(':')[1]+'.json')).is_file(), (relative,value)
    refs(obj)
    if '/biome/nether/g11f_v1/' in '/'+relative:
        for identifier in obj['features'][9]:
            namespace, key = identifier.split(':')
            if namespace != 'forbidden_hex': continue
            placed = read(data/namespace/'worldgen/placed_feature'/(key+'.json'))
            configured = placed['feature'].split(':')[1]
            assert (data/namespace/'worldgen/configured_feature'/(configured+'.json')).is_file(), identifier
        assert obj['features'][9][0].endswith('/outcrop') and obj['features'][9][-1].endswith('/scrub')
    if '/structure/' in '/'+relative:
        assert obj['generation_version']==15
assert len(f_files)==27, len(f_files)
old = read(EV/'baseline/src/main/resources/data/minecraft/worldgen/world_preset/normal.json')
new = read(data/'minecraft/worldgen/world_preset/normal.json')
for dim in ['minecraft:overworld','minecraft:the_end']:
    assert old['dimensions'][dim]==new['dimensions'][dim]
assert new['dimensions']['minecraft:the_nether']['generator']['settings']=='forbidden_hex:dual_layer_nether_g11f_v1'

native_pairs=0
if a.freeze:
    for name in ['ash_star_flower','scree_rubble']:
        assert sha(C/f'src/main/resources/assets/forbidden_hex/textures/block/{name}.png') == sha(EV/f'美术/导出_v1/{name}.png')
        native_pairs+=1
    rows=[]
    for name in ['src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat']:
        part=C/name
        for f in sorted(part.rglob('*')) if part.is_dir() else [part]:
            if f.is_file(): rows.append(dict(path=f.relative_to(C).as_posix(),sha256=sha(f),bytes=f.stat().st_size))
    save('final-source-manifest.json', rows)
result=dict(status='pass', legacy_worldgen_unchanged=len(protected), versioned_f_files=len(f_files),
            main_end_preserved=True, additional_mod_dependencies=[],native_export_pairs=native_pairs,
            source_frozen=a.freeze, scope='static resource/source contracts; game, native reopen and appearance separate')
save('static-contract-proof.json', result)
print(json.dumps(result))
