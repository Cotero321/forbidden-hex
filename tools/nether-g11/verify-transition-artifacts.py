"""Independent complete ZIP payload comparison and read-only final source proof."""
import argparse
import hashlib
import json
import zipfile
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('--evidence',type=Path,required=True);a=p.parse_args();ev=a.evidence
jars=[ev/f'forbidden-hex-1.0.0-g11f-{suffix}.jar' for suffix in ['candidate','integrated']]
with zipfile.ZipFile(jars[0]) as before, zipfile.ZipFile(jars[1]) as after:
    names_before=set(before.namelist());names_after=set(after.namelist())
    changed=[name for name in sorted(names_before&names_after) if before.read(name)!=after.read(name)]
    result=dict(candidate_entries=len(names_before),integrated_entries=len(names_after),
        candidate_only=sorted(names_before-names_after),integrated_only=sorted(names_after-names_before),
        changed_uncompressed_payloads=changed,
        manifest_differences=[dict(candidate=left,integrated=right) for left,right in zip(
            before.read('META-INF/MANIFEST.MF').decode('utf-8').splitlines(),
            after.read('META-INF/MANIFEST.MF').decode('utf-8').splitlines()) if left!=right],
        jars=[dict(name=file.name,sha256=hashlib.sha256(file.read_bytes()).hexdigest()) for file in jars],
        note='ZIP container hashes are distinct; this compares actual decompressed entries, not container timestamps or compression bytes.')
(ev/'complete-jar-payload-comparison.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(result))
