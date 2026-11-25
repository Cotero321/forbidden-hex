"""Adapt the explicit natural probe for F; ordinary clients stay unautomated."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
C = ROOT / 'build/nether-g11f-snapshot-v1'
P = C / 'src/main/java/com/example/akaishi/forbidden/forge/nether/NetherPatchServerProbe.java'
s = P.read_text(encoding='utf-8')

def replace(old, new):
    global s
    assert old in s, old
    s = s.replace(old, new)

replace('check(root.endsWith(Path.of("build","nether-g11-run","saves","nether_g11")),',
        'check(root.endsWith(Path.of("build","nether-g11-run","saves","nether_g11"))||root.endsWith(Path.of("build","nether-g11-run","saves","nether_g11f")),')
replace('boolean scrub=gen.stable(NetherWorldgen.G11E_SETTINGS);',
        'boolean transition=gen.stable(NetherWorldgen.G11F_SETTINGS);\n        boolean scrub=transition||gen.stable(NetherWorldgen.G11E_SETTINGS);')
replace('String biomePrefix=scrub?', 'String biomePrefix=transition?"nether/g11f_v1/":scrub?')
replace('Map<String,Integer> counts=new TreeMap<>(),vanillaLowerCounts=new TreeMap<>();',
        'Map<String,Integer> counts=new TreeMap<>(),vanillaLowerCounts=new TreeMap<>();Map<String,Map<String,Integer>> biomeCounts=new TreeMap<>();')
replace('counts.merge(name,1,Integer::sum);',
        'counts.merge(name,1,Integer::sum);\n                biomeCounts.computeIfAbsent(biome,k->new TreeMap<>()).merge(name,1,Integer::sum);')
replace('report.add("counts",new Gson().toJsonTree(counts));',
        'report.add("counts",new Gson().toJsonTree(counts));report.add("counts_by_biome",new Gson().toJsonTree(biomeCounts));')
replace('if(scrub&&!Files.exists(out.resolve("outcrop-extra-search.json")))',
        'if(scrub&&!transition&&!Files.exists(out.resolve("outcrop-extra-search.json")))')
replace('report.addProperty("biome_prefix",biomePrefix);',
        'report.addProperty("biome_prefix",biomePrefix);report.addProperty("g11f_transition",transition);')
P.write_text(s, encoding='utf-8')

for original, target in [('client-scrub-review.ps1','client-transition-review.ps1'),
                         ('snapshot-scrub-output.ps1','snapshot-transition-output.ps1'),
                         ('promote-scrub.ps1','promote-transition.ps1')]:
    dest = ROOT / 'tools/nether-g11' / target
    assert not dest.exists(), str(dest)
    text = (ROOT / 'tools/nether-g11' / original).read_text(encoding='utf-8-sig')
    dest.write_text(text.replace('nether-g11e-snapshot-v1', 'nether-g11f-snapshot-v1'), encoding='utf-8-sig')
print('F explicit probe and scoped window/output/promotion helpers staged')
