"""Append the current run's factual supplement without rewriting existing lessons."""
from pathlib import Path

p = Path('E:/项目文件/协作资料/ForbiddenHex/经验教训.md')
heading = '## G11f执行补充（关联FH-L002/003/007/021/027）'
before = p.read_bytes()
assert heading not in before.decode('utf-8-sig'), 'Already recorded; do not duplicate'
entry = '''

## G11f执行补充（关联FH-L002/003/007/021/027）

- FH-L002：主线程前置阶段又将团队手册、经验检索合在外层输出，随后Java技能又与无界git状态合出而截断。已停止宽输出，按单文件/精确条目补读Java技能、经验索引和本批相关补充；不能把首次截断当全文读取。制作/代码角色也曾有studio缺尾/宽检索截断，均分段补读。防线改为调用前同时检查每份正文及整次exec总预算，大清单只输出计数和明确字段；F最终manifest始终只取count/digest，独立复核重算实际字节。
- FH-L003/005：Aseprite进程存在但首次preflight pluginConnected=false/ready=false，执行者停止绘图。主线程授权恢复既有扩展，原生首选项仅禁用再启用，实时READY后才继续。E砾堆原tab modified=true完整保留；F只打开磁盘源副本，保存/重开导出相等。首个UI动作误用预览缩放坐标，仅打开子菜单未调整内容；回查真实截图尺寸后换算位置。今后所有UI点击先核原图尺寸、缩放比与目标窗口/dirty，不能从预览坐标直接点击。另一次误建范围外的本任务空子目录已核为空后仅非递归移除，导出改回委派根内；不扩大写入边界。
- FH-L007：主线程两次技能目录猜测失败均未写入，随后用rg --files定位真实入口；代码角色PowerShell花括号路径、像素角色foreach直连管道在解析阶段拒绝，均改精确路径/数组。独立复核首次临时stdin审计把中文字面量变为??而只读失败，改全ASCII正文且Unicode路径仅经argv后exit0。防线继续采用已保存UTF8脚本+argv，禁止复杂中文正文走未验证PS5管道；PowerShell辅助脚本已真实Parser核0错误，保留失败事实。
- FH-L021：3171源先从当时root冻结至独立F候选和基线，1349 JSON解析并排查原始NUL后再实施。构建通过后3541运行输出在任何游戏/服务端之前冻结；后续阶段必须用同算法比较，不重写运行中的候选。历史E候选/原生源只读，推广须最新root三方比较，不能以候选目录覆盖同期工作。
- FH-L027：独立复核核到本次实际冻结源码FLOWER_PATCH_CHANCE=4、ATTEMPTS=3，早期经验的1/8不是当前事实。本批按实际基线保留1/4触发×3尝试、灰草40和树2；不得把历史文字覆盖当前预算。林草边缘的当前可证明机制是地被、残根/灰星比例；树meadow邻接筛选可能被既有冠幅biome检查掩盖，未证明独立效应，不宣传为已验树带渐变。PNG变亮、F3身份与真实零光可读性仍分别签收，游戏/用户未验项保持明确。

本条只登记已发生事实与当前防线，不预报GameTests、自然服务端、普通客户端或推广结果；最终状态见同任务合同40、验证41与独立复核记录。未新增依赖、未改变角色模型/权限或丢弃用户未保存作品。
'''
assert p.read_bytes() == before, 'Concurrent lesson edit'
with p.open('ab') as stream:
    stream.write(entry.encode('utf-8'))
assert p.read_bytes()[:len(before)] == before
print('G11f factual lesson supplement appended; original bytes preserved')
