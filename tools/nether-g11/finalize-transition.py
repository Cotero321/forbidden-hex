"""Verify final source/output/JAR chain and record the F stage without overstating visual limits."""
import argparse
import ast
import datetime
import gzip
import hashlib
import io
import json
import os
import shutil
import struct
import uuid
import zipfile
from pathlib import Path

p=argparse.ArgumentParser();p.add_argument('--evidence',type=Path,required=True);a=p.parse_args()
EV=a.evidence;PLAN=EV.parent;ROOT=Path(__file__).resolve().parents[2];C=ROOT/'build/nether-g11f-snapshot-v1'
def read(p):return json.loads(p.read_text(encoding='utf-8-sig'))
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def save(p,v):p.write_text(json.dumps(v,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
def log(name):
    raw=(EV/name).read_bytes()
    return raw.decode('utf-16' if raw.startswith((b'\xff\xfe',b'\xfe\xff')) else 'utf-8-sig',errors='replace')

sources=read(EV/'final-source-manifest.json')
for row in sources:assert sha(C/row['path'])==row['sha256'],row['path']
snapshots=[read(EV/name) for name in ['before-runtime-output.json','before-client-output.json','after-client-output.json']]
assert all(s['count']==3541 and s['digest']==snapshots[0]['digest'] for s in snapshots)
for row in snapshots[-1]['files']:assert sha(C/row['path'])==row['sha256'],row['path']
legacy=read(EV/'legacy-worldgen-protection.json')
for row in legacy:assert sha(ROOT/row['path'])==row['sha256'],row['path']
promoted=read(EV/'root-promotion-result.json');assert len(promoted)==46
classes=set();resources=set()
for row in promoted:
    rel=row['path'];assert sha(ROOT/rel)==row['candidate']==row['after'],rel
    if rel.startswith('src/main/java/'):
        relative=Path(rel[len('src/main/java/'):]);folder=Path('build/classes/java/main')/relative.parent
        related=list((C/folder).glob(relative.stem+'*.class'));assert related,rel
        for file in related:
            out=folder/file.name;assert sha(ROOT/out)==sha(file),str(out);classes.add(out.as_posix())
    elif rel.startswith('src/main/resources/'):
        relative=Path(rel[len('src/main/resources/'):]);out=Path('build/resources/main')/relative
        assert sha(ROOT/out)==sha(C/out)==sha(ROOT/rel),rel
        resources.add(relative.as_posix())
artifacts=[]
for label,project in [('candidate',C),('integrated',ROOT)]:
    source=project/'build/libs/forbidden-hex-1.0.0.jar'
    target=EV/f'forbidden-hex-1.0.0-g11f-{label}.jar'
    if target.exists():assert sha(target)==sha(source)
    else:shutil.copyfile(source,target)
    with zipfile.ZipFile(target) as jar:
        for rel in resources:assert jar.read(rel)==(ROOT/'src/main/resources'/rel).read_bytes(),rel
    artifacts.append(dict(name=target.name,bytes=target.stat().st_size,sha256=sha(target)))
save(EV/'jar-artifacts.json',artifacts)
proof=dict(source_inputs=len(sources),protected_worldgen=len(legacy),promoted_files=len(promoted),
    related_classes=len(classes),related_resources=len(resources),packaged_resources_verified=len(resources),
    source_and_outputs_unchanged=True,runtime_count=3541,runtime_digest=snapshots[-1]['digest'],
    promotion='baseline/candidate/current-root compare and CAS; prior target bytes backed up',
    jar_resources_match_candidate_and_root=True)
save(EV/'final-provenance.json',proof)
first=read(EV/'natural-first-269.json');restart=read(EV/'natural-restart-269.json')
assert first['status']==restart['status']=='PASS' and first['saved'] and restart['saved'] and restart['restart']
assert first['block_state_digest']==restart['block_state_digest'] and first['conversion_herb_states']==0
assert first['full_chunks']==269 and first['states_hashed']==17629184
assert 'All 290 required tests passed' in log('gametest-first.log') and 'BUILD SUCCESSFUL' in log('gametest-first.log')
assert 'Stopping!' in log('ordinary-client.log') and 'BUILD SUCCESSFUL in 55m 7s' in log('ordinary-client.log')
for name in ['build-first.log','root-build.log','server-first.log','server-restart.log']:assert 'BUILD SUCCESSFUL' in log(name),name
for name in ['server-first.log','server-restart.log']:assert 'NETHER_G11_SERVER_PASS' in log(name),name

# Reuse only the already-reviewed read-only NBT class, not the script's argparse/search/write main.
tree=ast.parse((ROOT/'tools/nether-g11/inspect-transition-save.py').read_text(encoding='utf-8'))
node=next(n for n in tree.body if isinstance(n,ast.ClassDef) and n.name=='NBT')
namespace=dict(io=io,struct=struct)
exec(compile(ast.Module(body=[node],type_ignores=[]),'reviewed-NBT-reader','exec'),namespace)
save_root=C/'run/saves/aaG11fDefaultManual'
nbt=namespace['NBT'](gzip.decompress((save_root/'level.dat').read_bytes())).read()['Data']
nether=nbt['WorldGenSettings']['dimensions']['minecraft:the_nether']['generator']
assert nether['settings']=='forbidden_hex:dual_layer_nether_g11f_v1'
assert nbt['WorldGenSettings']['seed']==20261112 and nbt['LevelName']=='aaG11fDefaultManual'
save(EV/'ordinary-save-generator-proof.json',dict(world=nbt['LevelName'],seed=nbt['WorldGenSettings']['seed'],nether_settings=nether['settings'],source='closed ordinary UI-created level.dat',last_played=nbt['LastPlayed']))

views={
 'default_world_ui':'client-Click-1794640559192.png',
 'seed_ui':'client-Text-1794640581660.png',
 'upper_meadow':'client-Screenshot-1794640884409.png',
 'ash_star_identity_zero_light':'client-Debug-1794640982739.png',
 'ash_star_near':'client-Screenshot-1794641124826.png',
 'lower_ash_cavern':'client-Screenshot-1794641309596.png',
 'lower_root_identity':'client-Debug-1794641396515.png',
 'lower_root_scene':'client-Screenshot-1794641399770.png',
 'lower_sulfur_identity':'client-Debug-1794641447054.png',
 'lower_sulfur_sparse_scrub':'client-Screenshot-1794641450304.png',
 'dark_rubble_identity':'client-Debug-1794641957864.png',
 'dark_rubble_near':'client-Screenshot-1794641961103.png',
 'obsidian_core_edge':'client-Screenshot-1794642136818.png',
 'cinder_rock_grass_edge':'client-Screenshot-1794642270874.png',
 'woodland_overview':'client-Screenshot-1794642447720.png',
 'saved_to_title':'client-Capture-1794642756784.png',
 'same_world_list':'client-Click-1794642906534.png',
 'reopened_world':'client-Capture-1794643437334.png',
 'reopened_movement_f3':'client-Screenshot-1794643550059.png',
 'second_save_title':'client-Capture-1794643627105.png'}
for name in views.values():assert (EV/name).is_file(),name
save(EV/'client-view-index.json',dict(scenes='natural generation; no setblock/manual planting',
    lighting='gamma0.5, no night vision; key F3 closeups sky0/block0',
    camera='ordinary client, explicit spectator/creative teleport for scene inspection',views=views,
    rejected_views=['first lower flower camera inside netherrack; later net-clearance sample used',
        'first dark-rubble side view occluded by thin ash; topdown and second natural sample retained'],
    warning='Different E/F camera positions are not a strict visual A/B.'))
limits=['dark-host rubble remains low contrast despite near-view visibility and brighter facets',
    'ash-star near zero-light shape accepted; high-distance readability not established',
    'independent tree-band effect unproven; woodland transition credited to cover/root/flower mix',
    'cinder short-ridge and sulfur scrub/cinderstone combination lack representative closeup',
    'complete ecology, full G13 performance, multiplayer, real shaderpack matrix and user visual acceptance not checked']
result=dict(schema_version=1,task_id='nether-ecology-design-2026-11-12',stage='G11f',
    verified_at_utc=datetime.datetime.now(datetime.timezone.utc).isoformat(),
    status='stage_verified_and_promoted_with_limits',overall_ecology_complete=False,release_ready=False,
    candidate='build/nether-g11f-snapshot-v1',normal_new_world_default='forbidden_hex:dual_layer_nether_g11f_v1',
    structure_generation_version=15,existing_world_retrofit=False,additional_mod_dependencies=[],provenance=proof,
    builds=dict(candidate_compile_build_exit=0,root_compile_build_exit=0),
    tests=dict(required_passed=290,required_failed=0,new_f_tests=8,first_attempt_passed=True),
    native_assets=dict(aseprite_sources=2,native_reopen_export_byte_equal=2,png_qa_errors=0,
        pixel_changes=dict(ash_star_flower=16,scree_rubble=23),alpha_unchanged=True,models_changed=False),
    budgets=dict(scrub_max_success_per_layer=8,scrub_max_attempts_per_layer=24,scrub_neighbor_reads_per_chunk=128,
        cover_neighbor_reads_per_chunk=48,tree_neighbor_reads_per_chunk=24,sample_additional_reads_max=12,
        tree_attempts=2,grass_attempts=40,resource_flower_patch_chance='1/4',resource_flower_patch_attempts=3),
    natural_server=dict(first_exit=0,restart_exit=0,full_chunks_hashed=269,states_hashed=17629184,
        block_state_digest=first['block_state_digest'],saved_reload_identical=True,
        conversion_herb_species=first['conversion_herb_species_checked'],conversion_herb_states=0,
        counts=first['counts'],counts_by_biome=first['counts_by_biome'],extra_lower_search_generated=False),
    client=dict(ordinary_gradle_exit=0,elapsed='55m7s',review_or_quickplay=False,world='aaG11fDefaultManual',
        seed=20261112,world_type='Default actual UI',saved_generator_verified=True,
        operations=['new default world','two layer natural scenes','movement/F3/F2','pause/resume','save to title','select same world and reopen','move/pause/resume','second save','Quit Game'],
        quit_capture_refused='Expected foreground guard after window disappeared; true Java/Gradle exit0',
        initial_render_observation='Initial spectator cross-dimension showed Waiting for chunk; creative dimension round trip produced terrain, F3 refresh restored biome/light fields; cause not established'),
    artifacts=artifacts,partial_and_not_checked=limits,independent_review=str(EV/'独立复核记录.md'))
save(PLAN/'41_G11f验证结果.json',result)
contract=PLAN/'40_G11f荒地过渡实施合同.md'
text=contract.read_text(encoding='utf-8')
addition=f'''
## 实际实施与交付

F已按46份差异推广到根工程：15Java、29JSON、2PNG；{len(legacy)}份旧worldgen字节不变，新Default默认F、结构版本15，旧存档不回填。候选与根compileJava/build真实exit0，290/290 required首轮通过（新增8）。

269 FULL、17,629,184状态，首存/重载摘要`{first['block_state_digest']}`一致；13种转化草药0。魂铃47/硫磺花19与E同种子样本相同。灰洞灰星36/灰棘13，根洞残根35，硫谷焦穗34；未将不同群系样本面积的原始数量当全局密度估计。

两Aseprite源保存重开重导出相同，灰星16/砾堆23像素改色，alpha/茎叶/基底裂隙保护通过。普通Default UI新建aaG11fDefaultManual，实际保存的level.dat为F、seed20261112；两层实景/移动/F3/F2/暂停恢复/保存重进再保存/Quit，55m7s真实exit0。3541输出在首次运行前、客户端前及退出后同摘要`{snapshots[-1]['digest']}`。

实际看图：裸岩—积灰—疏草连续视野、灰洞小花、根洞残根/砾簇已可接收；灰星近距零光可辨。天然暗宿主砾堆仍低对比，树独立带状作用未证，烬丘短脊/硫谷烬岩组合代表近景不足，均保留partial。完整生态/G13/多人/真实光影/用户审美未验，release_ready=false。

技能应用回执：制作+feature-requirements用于独立版本/预算/获取链合同；Java/PowerShell/Python入口用于现有Java17/Gradle wrapper、显式编码和真实退出；creative workflow将唯一live写者与独立只读复核分开；pixelart workflow/acceptance/tooling用于局部簇调整、alpha保护和实际1x/8x检查，原生/静态/游戏分项签收。没有新模型或渲染管线。本批偏差与防线已记唯一经验入口；原始失败截图/日志保留。详见41验证、原始报告及独立复核。
'''
assert '## 实际实施与交付' not in text
contract.write_text(text+addition,encoding='utf-8')

mp=PLAN.parents[1]/'memory.json';raw=mp.read_bytes();text=raw.decode('utf-8-sig');identifier='nether-ecology-design-2026-11-12'
marker=json.dumps(identifier)+':';offset=text.index(marker)+len(marker);start=offset+len(text[offset:])-len(text[offset:].lstrip())
task,end=json.JSONDecoder().raw_decode(text,start)
task.update(implementation_status='g11f_transitions_verified_default_promoted',updated_on='2026-11-14',status='in_progress',
    generator_architecture='NoiseBasedChunkGenerator256; new normal worlds default G11f v1; separate settings/biomes and structure version15; old saved generators unchanged',
    verification='G11f290/290 required; candidate/root build exit0;269FULL reload identical;13 conversion herbs0;2native PNG reopen equal;ordinary Default UI new/save/reopen/Quit55m7s exit0;3541runtime outputs unchanged.',
    next_stage='后续先补代表性短脊/硫谷组合与暗宿主砾堆形态可读性；完整性能/多人/光影后再按已确认总计划推进生物与聚落、余烬交易。')
task['g11f_progress']=dict(status=result['status'],candidate=result['candidate'],source_files=len(sources),
    runtime_outputs=3541,runtime_digest=snapshots[-1]['digest'],tests_total=290,tests_passed=290,required_failed=0,
    new_tests=8,root_default_promoted=True,root_default='G11f new normal worlds',promoted_files=46,
    full_chunks=269,terrain_digest=first['block_state_digest'],conversion_herbs=0,native_png=2,
    client='ordinary Default new/save/reopen/Quit exit0',visual_partial=limits,release_ready=False,
    evidence=str(EV),report=str(contract),verification=str(PLAN/'41_G11f验证结果.json'),review=str(EV/'独立复核记录.md'))
task['g11f_delivery']=dict(artifacts=artifacts,user_visual_acceptance='pending',status=result['status'])
replacement=json.dumps(task,ensure_ascii=False,indent=2);updated=text[:start]+replacement+text[end:]
before=json.loads(text);after=json.loads(updated)
for key,value in before['tasks'].items():
    if key!=identifier:assert after['tasks'][key]==value
tmp=mp.with_name('memory-g11f-'+uuid.uuid4().hex+'.tmp');tmp.write_text(updated,encoding='utf-8');assert mp.read_bytes()==raw
os.replace(tmp,mp)
print(json.dumps(dict(status=result['status'],provenance=proof,artifacts=artifacts),ensure_ascii=False))
