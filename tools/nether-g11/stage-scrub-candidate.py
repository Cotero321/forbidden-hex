"""Stage G11e source/data only; native editor assets are supplied separately."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
C = ROOT / 'build/nether-g11e-snapshot-v1'
J = 'src/main/java/com/example/akaishi/forbidden/'
D = 'src/main/resources/data/forbidden_hex/'

def read(p): return (C / p).read_text(encoding='utf-8')
def write(p, s):
    dest = C / p
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(s, encoding='utf-8')
def replace(p, old, new):
    s = read(p)
    assert old in s, (p, old)
    write(p, s.replace(old, new))
def save(p, obj): write(p, json.dumps(obj, ensure_ascii=False, indent=2) + '\n')

wg = J + 'nether/worldgen/'
replace(wg+'NetherWorldgen.java', '    public static RegistrySupplier<StructureType<PalacePartitionStructure>> PALACE_STRUCTURE;', '    public static final ResourceKey<NoiseGeneratorSettings> G11E_SETTINGS = ResourceKey.create(Registries.NOISE_SETTINGS, id("dual_layer_nether_g11e_v1"));\n    public static RegistrySupplier<StructureType<PalacePartitionStructure>> PALACE_STRUCTURE;')
replace(wg+'NetherWorldgen.java', '        features.register(id("nether_groundcover_g11d"), NetherGroundcoverFeature::new);', '        features.register(id("nether_groundcover_g11d"), NetherGroundcoverFeature::new);\n        features.register(id("nether_outcrop_g11e"), NetherOutcropFeature::new);\n        features.register(id("nether_scrub_g11e"), NetherScrubFeature::new);')
replace(wg+'NetherWorldgen.java', 'generator.stable(G11D_SETTINGS))', 'generator.stable(G11D_SETTINGS)||generator.stable(G11E_SETTINGS))')
for name, var in [('LayeredNetherPatchFeature.java','generator'), ('NetherVegetationFeature.java','generator'), ('LowerNetherDecoration.java','noise')]:
    replace(wg+name, var+'.stable(NetherWorldgen.G11D_SETTINGS))', var+'.stable(NetherWorldgen.G11D_SETTINGS)||'+var+'.stable(NetherWorldgen.G11E_SETTINGS))')
for name in ['LayeredNetherPatchFeature.java','NetherVegetationFeature.java']:
    replace(wg+name, 'String prefix = id.getPath().startsWith("nether/g11d_v1/")?', 'String prefix = id.getPath().startsWith("nether/g11e_v1/")?"nether/g11e_v1/":id.getPath().startsWith("nether/g11d_v1/")?')
replace(wg+'NetherGroundcoverFeature.java', '|| !generator.stable(NetherWorldgen.G11D_SETTINGS)', '|| !(generator.stable(NetherWorldgen.G11D_SETTINGS)||generator.stable(NetherWorldgen.G11E_SETTINGS))')
replace(wg+'NetherGroundcoverFeature.java', 'var id = key.location();', 'var id = key.location();\n            String prefix = id.getPath().startsWith("nether/g11e_v1/") ? "nether/g11e_v1/" : BIOME_PREFIX;')
replace(wg+'NetherGroundcoverFeature.java', 'id.getPath().startsWith(BIOME_PREFIX)\n                    ? id.getPath().substring(BIOME_PREFIX.length())', 'id.getPath().startsWith(prefix)\n                    ? id.getPath().substring(prefix.length())')
replace(wg+'PalacePartitionStructure.java', 'Codec.intRange(10,13)', 'Codec.intRange(10,14)')
replace(wg+'PalacePartitionStructure.java', 'generationVersion==13?NetherWorldgen.G11D_SETTINGS:', 'generationVersion==14?NetherWorldgen.G11E_SETTINGS:generationVersion==13?NetherWorldgen.G11D_SETTINGS:')
replace(wg+'T1PassageStructure.java', 'Codec.intRange(9,13)', 'Codec.intRange(9,14)')
replace(wg+'T1PassageStructure.java', 'return generationVersion==13?', 'return generationVersion==14?gen.stable(NetherWorldgen.G11E_SETTINGS):generationVersion==13?')
replace(J+'AkaishiForbiddenMod.java', '        com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover.register();', '        com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover.register();\n        com.example.akaishi.forbidden.nether.scrub.NetherScrub.register();')
replace(J+'AkaishiForbiddenCreativeTabs.java', '        com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover.addCreativeItems(output);', '        com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover.addCreativeItems(output);\n        com.example.akaishi.forbidden.nether.scrub.NetherScrub.addCreativeItems(output);')
replace(J+'forge/nether/NetherPrototypeGameTests.java', 'nether.stable(NetherWorldgen.G11D_SETTINGS)', 'nether.stable(NetherWorldgen.G11E_SETTINGS)')
replace(J+'forge/data/ForbiddenCreativeTabGameTests.java', '"dry_grass_tuft").stream()', '"dry_grass_tuft", "ash_thorn_shrub", "cinder_scrub", "weathered_root_remains", "ash_star_flower").stream()')
p=J+'forge/nether/NetherPatchServerProbe.java'
replace(p, 'boolean groundcover=gen.stable(NetherWorldgen.G11D_SETTINGS);', 'boolean scrub=gen.stable(NetherWorldgen.G11E_SETTINGS);\n        boolean groundcover=scrub||gen.stable(NetherWorldgen.G11D_SETTINGS);')
replace(p, 'String biomePrefix=groundcover?', 'String biomePrefix=scrub?"nether/g11e_v1/":groundcover?')
replace(p, 'Map<String,Integer> counts=new TreeMap<>()', 'if(scrub)for(var supplier:com.example.akaishi.forbidden.nether.scrub.NetherScrub.all()){var block=supplier.get();tracked.put(block,BuiltInRegistries.BLOCK.getKey(block).getPath().substring("forbidden_hex_".length()));}\n        Map<String,Integer> counts=new TreeMap<>()')
replace(p, 'if(newVegetation.contains(name))check(biome.startsWith', 'if(scrub&&state.getBlock() instanceof com.example.akaishi.forbidden.nether.scrub.DecorativeScrubBlock){check(LayeredNetherPatchFeature.writable(pos,masks)&&state.canSurvive(level,pos)&&state.getFluidState().isEmpty(),"Scrub reservation/support/fluid violation "+pos);check(biome.startsWith("forbidden_hex:"+biomePrefix),"Scrub biome family violation "+pos);} if(newVegetation.contains(name))check(biome.startsWith')
replace(p, 'String hash=HexFormat.of()', 'if(scrub)for(String required:List.of("ash_thorn_shrub","cinder_scrub","weathered_root_remains","ash_star_flower"))check(counts.getOrDefault(required,0)>0,"Missing natural scrub "+required); String hash=HexFormat.of()')

for f in list((C/D).rglob('*g11d*')):
    if f.is_file():
        rel=f.relative_to(C).as_posix(); body=read(rel).replace('g11d','g11e')
        if '/configured_feature/' in rel: body=body.replace('nether_groundcover_g11e','nether_groundcover_g11d')
        if '/structure/' in rel: body=body.replace('"generation_version":13','"generation_version":14')
        write(rel.replace('g11d','g11e'),body)
# Files inside version directories do not have version text in their own filenames.
for f in list((C/D).rglob('*.json')):
    rel=f.relative_to(C).as_posix()
    if '/g11d_v1/' not in rel: continue
    body=read(rel).replace('g11d','g11e')
    if '/configured_feature/' in rel: body=body.replace('nether_groundcover_g11e','nether_groundcover_g11d')
    obj=json.loads(body)
    if '/biome/nether/' in rel:
        obj['features'][9]=['forbidden_hex:nether/g11e_v1/outcrop']+obj['features'][9]+['forbidden_hex:nether/g11e_v1/scrub']
    save(rel.replace('g11d','g11e'),obj)
for f in (C/D/'tags/worldgen/biome/nether_g11d_v1').glob('*.json'):
    rel=f.relative_to(C).as_posix()
    write(rel.replace('g11d','g11e'),read(rel).replace('g11d','g11e'))
for short, typ in [('outcrop','nether_outcrop_g11e'),('scrub','nether_scrub_g11e')]:
    save(D+'worldgen/configured_feature/nether/g11e_v1/'+short+'.json', {'type':'forbidden_hex:'+typ,'config':{}})
    save(D+'worldgen/placed_feature/nether/g11e_v1/'+short+'.json', {'feature':'forbidden_hex:nether/g11e_v1/'+short,'placement':[]})
write('src/main/resources/data/minecraft/worldgen/world_preset/normal.json', read(D+'worldgen/world_preset/dual_layer_nether_g11e_v1.json'))
for rel in ['src/main/resources/data/minecraft/tags/worldgen/biome/is_nether.json']+[D+'tags/worldgen/biome/'+n+'.json' for n in ['upper_nether','lower_nether','ecological_nether']]:
    obj=json.loads(read(rel)); obj['values'] += [v.replace('g11d','g11e') for v in obj['values'] if isinstance(v,str) and 'g11d' in v]; save(rel,obj)
names=['ash_thorn_shrub','cinder_scrub','weathered_root_remains','ash_star_flower']
for n in names:
    ident='forbidden_hex_'+n; model='forbidden_hex:block/'+ident
    variants={f'facing={f}':{'model':model,'y':r} for f,r in [('north',0),('east',90),('south',180),('west',270)]} if n=='weathered_root_remains' else {'':{'model':model}}
    save('src/main/resources/assets/forbidden_hex/blockstates/'+ident+'.json',{'variants':variants})
    save('src/main/resources/assets/forbidden_hex/models/item/'+ident+'.json',{'parent':model})
    save(D+'loot_tables/blocks/'+ident+'.json',{'type':'minecraft:block','pools':[{'rolls':1,'entries':[{'type':'minecraft:item','name':'forbidden_hex:'+ident}],'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
for lang,labels in [('en_us',['Ash Thorn Shrub','Cinder Scrub','Weathered Root Remains','Ash Star Flower']),('zh_cn',['\u7070\u68d8\u77ee\u704c','\u7126\u7a57\u77ee\u704c','\u673d\u6839\u6b8b\u9ab8','\u7070\u661f\u5c0f\u82b1'])]:
    rel='src/main/resources/assets/forbidden_hex/lang/'+lang+'.json'; obj=json.loads(read(rel))
    obj.update({'block.forbidden_hex.forbidden_hex_'+n:label for n,label in zip(names,labels)}); save(rel,obj)
print('G11e version/data staged; native assets remain pending')
