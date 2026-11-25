import argparse,datetime,hashlib,json,os,shutil,uuid,zipfile
from pathlib import Path

p=argparse.ArgumentParser();p.add_argument('--evidence',type=Path,required=True);a=p.parse_args()
ev=a.evidence;plan=ev.parent;root=Path(__file__).resolve().parents[2];c=root/'build/nether-g11e-snapshot-v1'
def read(p):return json.loads(p.read_text(encoding='utf-8-sig'))
def hash(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def save(p,v):p.write_text(json.dumps(v,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
manifest=read(ev/'final-source-manifest.json')
for row in manifest:assert hash(c/row['path'])==row['sha256'],row['path']
before=read(ev/'final-before-client-output.json');after=read(ev/'final-after-client-output.json')
assert before['digest']==after['digest'] and after['count']==3509
for row in after['files']:assert hash(c/row['path'])==row['sha256'],row['path']
for row in read(ev/'legacy-worldgen-protection.json'):assert hash(root/row['path'])==row['sha256'],row['path']
promoted=read(ev/'root-promotion-result.json');classes=[];resources=[]
for row in promoted:
    rel=row['path']
    if row['mode']=='copy_verified_candidate':assert hash(root/rel)==row['candidate'],rel
    if rel.startswith('src/main/java/'):
        f=Path(rel[14:]);folder=Path('build/classes/java/main')/f.parent
        for target in (c/folder).glob(f.stem+'*.class'):
            out=folder/target.name
            assert hash(root/out)==hash(target),str(out)
            classes.append(out.as_posix())
    elif rel.startswith('src/main/resources/'):
        f=Path(rel[19:]);out=Path('build/resources/main')/f
        assert hash(root/out)==hash(root/rel),rel
        if row['mode']=='copy_verified_candidate':assert hash(root/out)==hash(c/out),rel
        resources.append(f.as_posix())
artifact=ev/'forbidden-hex-1.0.0-g11e-integrated.jar';shutil.copyfile(root/'build/libs/forbidden-hex-1.0.0.jar',artifact)
with zipfile.ZipFile(artifact) as jar:
    for rel in resources:assert jar.read(rel)==(root/'src/main/resources'/rel).read_bytes(),rel
artifacts=[{'name':f.name,'bytes':f.stat().st_size,'sha256':hash(f)} for f in [ev/'forbidden-hex-1.0.0-g11e-candidate.jar',artifact]]
save(ev/'jar-artifacts.json',artifacts)
proof={'source_inputs':len(manifest),'protected_worldgen':len(read(ev/'legacy-worldgen-protection.json')),'promoted_files':len(promoted),'related_classes':len(set(classes)),'related_resources':len(set(resources)),'packaged_resources_verified':len(resources),'source_and_outputs_unchanged':True,'language_merge':'four added keys per language; unrelated live keys preserved','runtime_count':after['count'],'runtime_digest':after['digest']}
save(ev/'final-provenance.json',proof)
first=read(ev/'natural-first-269.json');restart=read(ev/'natural-restart-269.json');assert first['block_state_digest']==restart['block_state_digest']
extra=read(c/'build/nether-g11-run/outcrop-extra-search.json')
shutil.copyfile(c/'build/nether-g11-run/outcrop-extra-search.json',ev/'outcrop-extra-search.json')
visual=read(ev/'visual-qa-retry.json');language=read(ev/'localization-qa-retry.json')
def log(p):
    data=p.read_bytes()
    return data.decode('utf-16' if data.startswith((b'\xff\xfe',b'\xfe\xff')) else 'utf-8-sig',errors='replace')
testlog=log(ev/'gametest-second.log');clientlog=log(ev/'ordinary-client.log');buildlog=log(ev/'root-build.log')
assert 'All 282 required tests passed' in testlog and 'BUILD SUCCESSFUL' in testlog
assert 'Stopping!' in clientlog and 'BUILD SUCCESSFUL in 37m 59s' in clientlog
assert 'BUILD SUCCESSFUL' in buildlog
views={'ash_thorn_shrub':'1794634769948','cinder_scrub':'1794634866382','upper_cinder_ridge':'1794634886633','obsidian_knoll':'1794635089581','lower_cinder_ridge':'1794634940207','rootbound_remains':'1794635008631','natural_dark_host_rubble':'1794635455024','ash_star_closeup':'1794635846276','ash_star_f3_identity':'1794635973533'}
views={k:'client-'+('Debug-' if k.endswith('identity') else 'Screenshot-')+v+'.png' for k,v in views.items()}
for name in views.values():assert (ev/name).is_file(),name
save(ev/'client-view-index.json',{'all_scenes':'natural generation, no setblock/manual placement','normal_lighting':'gamma0.5, no night vision; key closeups sky0/block0','camera':'ordinary client; explicit spectator teleport commands for natural sample inspection','views':views})
result={'schema_version':1,'task_id':'nether-ecology-design-2026-11-12','stage':'G11e','verified_at_utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'status':'stage_verified_and_promoted_with_limits','overall_ecology_complete':False,'release_ready':False,'candidate':'build/nether-g11e-snapshot-v1','normal_new_world_default':'forbidden_hex:dual_layer_nether_g11e_v1','structure_generation_version':14,'existing_world_retrofit':False,'additional_mod_dependencies':[],
 'provenance':proof,'builds':{'candidate_first_compile_build_exit':0,'candidate_final_compile_build_server_exit':0,'root_compile_build_exit':0,'root_elapsed':'56s'},
 'tests':{'required_passed':282,'required_failed':0,'new_g11e_tests':10,'initial_required_failed':3,'initial_failures':['D test incorrectly used current default; fixed to explicit D preset','consecutive small-seed fixture missed species; dispersed seeds now used','preexisting kick escaped-target failure; second run passed, cause not established'],'initial_tag_error':'missing nested nether_g11e_v1/all fixed; raw log retained','after_test_source_delta':'explicit developer probe additional lower search and test diagnostic strings only; production ecology assertions unchanged','repeated_after_diagnostic_only_changes':False},
 'native_assets':{'png':5,'aseprite_sources':5,'pixel_native_reopen_equal':5,'pixel_reexport_byte_equal':5,'pixel_qa_errors':0,'pixel_qa_warnings':11,'blockbench_models':4,'model_native_reopen_reexport_equal':4,'native_geometries':'three crossed-plane plants, one three-box root','independent_actual_views':16,'pixel_changes_to_previous_rubble':35},
 'resource_qa':{'visual_status':visual['status'],'visual_errors':visual['error_count'],'visual_warnings':visual['warning_count'],'localization_status':language['status'],'localization_summary':language['summary'],'coverage':'raw QA reports retain partial/not_checked'},
 'natural_server':{'first_exit':0,'restart_exit':0,'final_extra_exit':0,'full_chunks_hashed':first['full_chunks'],'states_hashed':first['states_hashed'],'block_state_digest':first['block_state_digest'],'saved_reload_identical':True,'conversion_herb_species':first['conversion_herb_species_checked'],'conversion_herb_states':first['conversion_herb_states'],'counts':first['counts'],'extra_full_chunks_generated_not_hashed':extra['extra_full_chunks'],'extra_natural_lower_ridges_logged':5,'note':'269 hashed sample and576 extra lower-landform search reported separately; no performance claim'},
 'client':{'ordinary_gradle_exit':0,'elapsed':'37m59s','first_attempt_succeeded':True,'review_or_quickplay':False,'world':'aG11eDefaultManual','seed':20261112,'world_type':'Default through actual UI','operations':['new default world','actual entry into both layers','movement','F3','native F2','pause/resume','save to title','select same world and reopen','move again','save again','Quit Game'],'native_f2_screenshots':15,'all_shown_samples_natural':True,'runtime_before_after_identical':True,'quit_capture_guard':'window disappeared after Quit; foreground capture refused as designed; actual parent Gradle exit0'},
 'visual_partial':['gray-white ash-star heads weak at zero sky/block light despite F3 identity confirmation','natural rubble remains low contrast against obsidian host in zero light'],'not_checked':['complete ecology','full G13 performance','multiplayer','real shaderpack/lighting compatibility matrix','user visual acceptance'],'not_implemented':['wind/leeward/footslope simulation','large rock ridges','new fauna','ember gem trade in this stage'],'artifacts':artifacts}
save(plan/'39_G11e验证结果.json',result)
review='''# G11e 独立终审记录

实际角色`/root/g11e_review`，creative-reviewer，全程只读。下列为主线程对实际审查回执的留档；审查者未写共享状态、未操作编辑器或构建。

已独立核源：E专用入口、层界/owner/mask、完整预检、预算、失败/异常回滚与装饰获取链；旧版资源实核不变。实际看五图/A-B、四模型全部16视角，交付/候选摘要一致。原生保存重开由执行者真实工具日志支持，审查者没有冒称亲自重开。

第二轮原始日志282 required全通过、10条E PASS。269FULL首存重载同摘要、13转化草药0；额外日志五处下层天然低脊。源与导出、代码与游戏证据分项。

天然两矮灌、林缘/根洞残根、上下烬岩低脊与黑曜矮丘本阶段成立。灰星经F3 Targeted Block明确锁定`forbidden_hex_ash_star_flower`，零sky/零block光下两白星辨识弱，partial；天然深宿主砾堆接近背景，partial。不将浅蓝高魂铃冒作新灰星，不将远景当近景完整花型签收。

客户端补签：原日志真实Stopping!、BUILD SUCCESSFUL in37m59s；3509份前后摘要一致，审查者独立逐项重哈希0变化。实际父exec退出0由主线程持有，不冒称审查者持有会话handle。Quit后窗口消失触发截图拒绝，不覆盖Java正常退出。

结论：可交付带限制的G11e阶段候选，无新增阻断证据。完整生态/性能、联机、真实光影与用户审美继续未验。根推广/根构建/JAR来源由主线程最终provenance另证，不冒称角色重跑。

技能回执：实际读creative-production-workflow及ForbiddenHex参考；mod-production及feature-requirements；pixelart的workflow/acceptance/tooling；blockbench的texturing/acceptance。用于单写者、保护旧源、实际看图和分层证据。最初组合读取截断后改单文件/有界相关段补读；未见历史未计全文。
'''
(ev/'独立终审记录.md').write_text(review,encoding='utf-8')
contract=plan/'38_G11e灌丛与小地貌实施合同.md'
addition=f'''\n## 实际实施与交付\n\n四种装饰方块、两类地貌及砾堆纹理已接入；根工程76文件按冻结基线/最终候选/当前root三方比较后推广，语言仅合并新增四键。新建Default默认E、结构版本14；主世界与末地入口语义不变，{proof['protected_worldgen']}份旧生成资源字节不变，旧档不回填。没有新增依赖mod。\n\n首次compile/build通过；首轮测试的缺tag/旧测试默认绑定/种子谱问题已修，原日志保留；既有kick反例次轮通过但未确立原因。第二轮282/282 required通过，含10项E新测；其后仅显式probe增加有界下层机位搜索和测试诊断文案修正，玩法断言不变，最终候选/根构建真实exit0。\n\n269FULL、17,629,184状态、13种转化草药0，首存重载摘要`{first['block_state_digest']}`一致。新装饰数：灰棘298、焦穗32、残根138、灰星474；功能花魂铃47/硫磺19，资源和装饰分预算。额外576FULL仅用于下层地貌机位，未加入269摘要或冒充性能样本；其日志有五处天然下层低脊。\n\n5个Aseprite源/PNG、4个Blockbench原生模型均保存重开/重导出验证；独立实看五图及16模型视角。普通客户端Default UI真实新建aG11eDefaultManual seed20261112，两层天然实景、移动/F3/F2、暂停恢复、保存重进再保存与Quit，37m59s真实exit0；15张原生F2。前后3509文件摘要`{after['digest']}`相同。\n\n灰星花与天然黑曜宿主砾堆在零光照下的可读性仍partial。完整生态/G13/多人/真实光影/用户审美未验，release_ready=false。具体raw证据、来源、JAR摘要、技能回执和失败事实见39验证、独立终审及各美术/模型回执。\n\n主线程技能应用：mod-production+feature-requirements按正式注册ID、分预算及新旧版本合同接入；Java技能沿Java17/Forge1.20.1/现有Architectury与Gradle离线链；creative-production-workflow保持Aseprite/Blockbench各唯一写者并安排独立只读实图复核；pixelart workflow与blockbench acceptance用于代表稿、16px/UV/原生重开/实际视图和游戏分项。已验证项如上，未验项未抬级。经验FH-L002/007/011/016/021/027本批事实、纠正和防线已写唯一经验入口。\n'''
text=contract.read_text(encoding='utf-8');assert '## 实际实施与交付' not in text
contract.write_text(text+addition,encoding='utf-8')
# Only the existing stable task is changed. Preserve all other parsed state and use compare-on-write.
mp=plan.parents[1]/'memory.json';raw=mp.read_bytes();memory=json.loads(raw.decode('utf-8-sig'));task=memory['tasks']['nether-ecology-design-2026-11-12']
task.update({'implementation_status':'g11e_shrubs_and_small_outcrops_verified_default_promoted','updated_on':'2026-11-14','status':'in_progress','generator_architecture':'NoiseBasedChunkGenerator256; new normal worlds default G11e v1; serialized lower_feature_height_128; separate settings/biomes and structure version14; old saved generators unchanged','verification':'G11e282/282 required; final candidate/root build exit0;269FULL reload digest identical and13 conversion herbs0;5PNG/4native models reopened/reexport equal; ordinary Default UI new/save/reopen/Quit37m59s exit0;3509runtime outputs identical. Dark-host rubble and zero-light ash-star read shape partial.'})
task['g11e_progress']={'status':result['status'],'candidate':result['candidate'],'source_files':len(manifest),'runtime_outputs':after['count'],'runtime_digest':after['digest'],'tests_total':282,'tests_passed':282,'required_failed':0,'new_tests':10,'root_default_promoted':True,'root_default':'G11e new normal worlds','promoted_files':len(promoted),'full_chunks':269,'terrain_digest':first['block_state_digest'],'conversion_herbs':0,'extra_full_chunks_generated_not_hashed':576,'native_png':5,'native_models':4,'client':'ordinary Default new/save/reopen/Quit exit0','visual_partial':result['visual_partial'],'release_ready':False,'evidence':str(ev),'report':str(contract),'verification':str(plan/'39_G11e验证结果.json'),'review':str(ev/'独立终审记录.md'),'not_checked':result['not_checked'],'next':['zero-light ash-star and dark-host rubble visual refinement','shrub/grass/stone transition refinement in barren regions','later fauna and larger landforms','multiplayer/real shaders/full G13 performance']}
task['g11e_delivery']={'candidate_jar':str(ev/'forbidden-hex-1.0.0-g11e-candidate.jar'),'integrated_jar':str(artifact),'artifacts':artifacts,'user_visual_acceptance':'pending','status':'verified stage candidate with visual limits; overall ecology in progress'}
tmp=mp.with_name('memory-g11e-'+uuid.uuid4().hex+'.tmp');tmp.write_text(json.dumps(memory,ensure_ascii=False,indent=2)+'\n',encoding='utf-8');assert mp.read_bytes()==raw,'Concurrent memory edit';os.replace(tmp,mp)
print(json.dumps({'status':result['status'],'proof':proof,'artifacts':artifacts},ensure_ascii=False))
