"""CAS update only the existing stable task; preserve the rest of memory text."""
import json
import os
import uuid
from pathlib import Path

P = Path('E:/项目文件/协作资料/ForbiddenHex/memory.json')
raw = P.read_bytes()
text = raw.decode('utf-8-sig')
identifier = 'nether-ecology-design-2026-11-12'
marker = json.dumps(identifier)+':'
offset = text.index(marker) + len(marker)
start = offset + len(text[offset:])-len(text[offset:].lstrip())
task, end = json.JSONDecoder().raw_decode(text, start)
task['latest_request'] = '用户授权进行G11f荒地过渡、上下层生态分布与两贴图暗光精修'
task['implementation_status'] = 'g11f_transition_in_progress'
task['next_stage'] = 'G11f独立候选实现/美术/复核，冻结后服务端与普通Default客户端验证，达标后最小三方推广'
task['g11f_progress'] = dict(status='in_progress', candidate='build/nether-g11f-snapshot-v1',
    baseline_source_files=3171, root_default_promoted=False, release_ready=False,
    contract='E:/项目文件/协作资料/ForbiddenHex/地狱生态扩展/2026-11-12_双层下界方案/40_G11f荒地过渡实施合同.md',
    evidence='E:/项目文件/协作资料/ForbiddenHex/地狱生态扩展/2026-11-12_双层下界方案/实施_G11f_荒地过渡',
    not_checked=['F GameTests','F server first/restart','F ordinary Default client','F native exports/game visual','root promotion'])
replacement = json.dumps(task, ensure_ascii=False, indent=2)
result = text[:start]+replacement+text[end:]
updated = json.loads(result)
before = json.loads(text)
for key, value in before['tasks'].items():
    if key != identifier:
        assert updated['tasks'][key] == value
assert P.read_bytes() == raw, 'Concurrent memory change'
temporary = P.with_name('memory-g11f-'+uuid.uuid4().hex+'.tmp')
temporary.write_text(result, encoding='utf-8')
assert P.read_bytes() == raw, 'Concurrent memory change'
os.replace(temporary, P)
print('Stable task G11f in_progress; other tasks unchanged')
