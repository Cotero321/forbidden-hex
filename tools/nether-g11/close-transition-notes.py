"""Attach final JAR evidence and append factual close-out notes."""
import json
from pathlib import Path
plan=Path('E:/项目文件/协作资料/ForbiddenHex/地狱生态扩展/2026-11-12_双层下界方案')
ev=plan/'实施_G11f_荒地过渡'
p=plan/'41_G11f验证结果.json';result=json.loads(p.read_text(encoding='utf-8'))
comparison=json.loads((ev/'complete-jar-payload-comparison.json').read_text(encoding='utf-8'))
assert comparison['changed_uncompressed_payloads']==['META-INF/MANIFEST.MF']
result['complete_jar_comparison']=comparison
p.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
lessons=Path('E:/项目文件/协作资料/ForbiddenHex/经验教训.md')
marker='- G11f收工补证：'
raw=lessons.read_bytes();assert marker not in raw.decode('utf-8-sig')
note="""
- G11f收工补证：290 required首轮通过、269FULL首存重载相同、普通Default UI新建/保存重进/移动/暂停恢复/Quit真实exit0（55m7s）；首次运行前/客户端前/退出后3541输出同摘要。F3初始长时显示Waiting for chunk且缺biome/light，creative跨维往返后地形出现、F3关开后字段正常；原因未确定，不把恢复当根因已修。首个下层花机位落在岩内，停止该机位取证后用关闭服务端存档只读净空查找补拍；首个砾堆侧视被薄灰遮挡，保留失败图，补俯视/第二天然样本。不能把F3目标身份当几何无遮挡/高可读，最终灰星近距可辨、砾堆低对比仍partial。
- G11f收工读取偏差：主线程取旧finalize脚本58行时因单行过长仍截断，未据此签完整读取或复用未知部分，改新建本批明确脚本并真实执行。独立复核曾foreach直连管道解析拒绝、误取QA字段得到null、展开findings截断，均停止只读回查，用明确字段补读；这些与L002/007历史同类，不称全程无偏差。收工说明脚本首次apply_patch缺加号被拒未落盘，纠正补丁后执行；最终日志按BOM读取，真实退出码/marker/JSON/文件来源分别核。
- G11f推广：46项基线/候选/当前根三方CAS、逐目标备份，根compile/build exit0；23相关class/31资源链一致，202旧worldgen字节不变。两JAR容器摘要不同，完整3825entry比较仅manifest的Implementation-Timestamp不同，不能声称JAR整体字节同。真实光影/多人/G13/独立树带和部分代表地貌视角未验，整体生态不标完成；根合入与用户审美仍分开记录。
"""
assert lessons.read_bytes()==raw
with lessons.open('ab') as stream:stream.write(note.encode('utf-8'))
print('Final F evidence attached and factual lessons closed')

