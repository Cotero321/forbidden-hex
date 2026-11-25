import argparse
import hashlib
import json
from pathlib import Path

parser=argparse.ArgumentParser()
parser.add_argument('--evidence',type=Path,required=True)
args=parser.parse_args()
root=Path(__file__).resolve().parents[2]
c=root/'build/nether-g11e-snapshot-v1'
ev=args.evidence
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def save(name,value):(ev/name).write_text(json.dumps(value,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
base=json.loads((ev/'baseline-manifest.json').read_text(encoding='utf-8-sig'))
protected=[]
for row in base:
    rel=row['path']
    if '/data/' not in rel or not ('/worldgen/' in rel):continue
    if rel.endswith('/world_preset/normal.json') or rel.endswith(tuple('/biome/'+n+'.json' for n in ['is_nether','upper_nether','lower_nether','ecological_nether'])):continue
    assert digest(c/rel)==row['sha256'],rel
    protected.append(row)
save('legacy-worldgen-protection.json',protected)
for name in ['build.gradle','gradle.properties','settings.gradle']:
    row=next(row for row in base if row['path']==name)
    assert digest(c/name)==row['sha256'],'Unexpected build/dependency change: '+name
data=c/'src/main/resources/data'
for f in data.rglob('*.json'):
    if 'g11e' not in f.relative_to(data).as_posix():continue
    obj=json.loads(f.read_text(encoding='utf-8-sig'))
    def check(v):
        if isinstance(v,dict):
            for a in v.values():check(a)
        elif isinstance(v,list):
            for a in v:check(a)
        elif isinstance(v,str) and v.startswith('#forbidden_hex:') and 'g11e' in v:
            assert (data/'forbidden_hex/tags/worldgen/biome'/ (v.split(':')[1]+'.json')).is_file(),(f,v)
    check(obj)
old=json.loads((ev/'原始源基线/src/main/resources/data/minecraft/worldgen/world_preset/normal.json').read_text(encoding='utf-8'))
new=json.loads((data/'minecraft/worldgen/world_preset/normal.json').read_text(encoding='utf-8'))
for dim in ['minecraft:overworld','minecraft:the_end']:assert old['dimensions'][dim]==new['dimensions'][dim],dim
names=['ash_thorn_shrub','cinder_scrub','weathered_root_remains','ash_star_flower']
assets=c/'src/main/resources/assets/forbidden_hex'
for name in names:
    model=json.loads((assets/f'models/block/forbidden_hex_{name}.json').read_text(encoding='utf-8'))
    assert model['textures']['particle']==f'forbidden_hex:block/{name}'
    assert not any('emissive' in str(k) for k in model)
    loot=json.loads((data/f'forbidden_hex/loot_tables/blocks/forbidden_hex_{name}.json').read_text(encoding='utf-8'))
    assert loot['pools'][0]['entries']==[{'type':'minecraft:item','name':'forbidden_hex:forbidden_hex_'+name}]
    assert digest(assets/f'textures/block/{name}.png')==digest(ev/f'美术/导出_v1/{name}.png')
    assert digest(assets/f'models/block/forbidden_hex_{name}.json')==digest(ev/f'模型/导出_v1/forbidden_hex_{name}.json')
rows=[]
for name in ['src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat']:
    p=c/name
    for f in sorted(p.rglob('*')) if p.is_dir() else [p]:
        if f.is_file():rows.append({'path':f.relative_to(c).as_posix(),'sha256':digest(f),'bytes':f.stat().st_size})
save('final-source-manifest.json',rows)
result={'status':'pass','source_files':len(rows),'old_worldgen_unchanged':len(protected),'main_end_preserved':True,'new_mod_dependencies':[],'native_png_model_byte_pairs':8,'notes':['Static source/resource contracts only; native editor, actual image and game evidence are separate.']}
save('static-contract-proof.json',result)
print(json.dumps(result))
