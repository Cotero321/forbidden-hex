# -*- coding: utf-8 -*-
"""把第0批进展与 runAfterDelay 调度教训写入协作资料（只插入，不改原有内容）。"""
import hashlib, json, shutil, sys

BASE = 'E:/项目文件/协作资料/ForbiddenHex/'
LESSON = BASE + '经验教训.md'
MEMORY = BASE + 'memory.json'
EXPECT = {LESSON: '6a2954981f717dab', MEMORY: '218c7fd59bdb44ee'}

for path, prefix in EXPECT.items():
    h = hashlib.sha256(open(path, 'rb').read()).hexdigest()
    if not h.startswith(prefix):
        sys.exit(f'ABORT: {path} changed since inspection ({h[:16]} != {prefix})')

# ---------- 经验教训：在 FH-L010 正文末条后插入 ----------
lesson = (
    '- [agaitolos-wraith-queen-refit-2026-11-21/batch0 / FH-L010，2026-11-25] '
    '`sweepHitFollowsVisualClockAndOnlyHitsOnce` 约半数轮次报 “Opening sweep did not start at age zero”，'
    '先后误猜为模板越界、世界额外 tick；加诊断后见 `start=91059 now=91060`，前置条件全满足，说明开场回调被执行了两次。'
    'javap 反汇编原版 `GameTestInfo`：`runAfterDelay` 存入 `Object2LongOpenHashMap<Runnable>`，`tickInternal` 遍历条目时先 `run()` 再 `iterator.remove()`；'
    '旧测试在回调内一次追加 40 个回调，遍历中扩容重哈希，删除可能落空，回调残留到下一 tick 重放；lambda 身份哈希随 JVM 变化，故时过时不过。'
    '整改：41 个回调改在测试函数内一次注册，`onSweep` 注释写明回调内只追加一两个；修复后 run7–run9 连续三轮 479/479。'
    '防线：GameTest 回调里不批量调用 `runAfterDelay`，需要逐 tick 检查时在测试函数里一次注册完；“早/晚 1 tick”的失败先打印起始时刻与当前时刻，区分“逻辑提前”与“回调重放”。'
    '未完成：机制由反汇编与诊断数字吻合推得，未写最小复现；三轮通过不排除低概率残留，未做单项数十次重复。'
)
raw = open(LESSON, 'rb').read()
text = raw.decode('utf-8')
anchor = '- [agaitolos-royal-vfx-visibility-and-clock/FH-L010，2026-11-22]'
a = text.find(anchor)
if a < 0 or text.count(anchor) != 1:
    sys.exit('ABORT: FH-L010 anchor not unique')
eol = text.find('\r\n', a)
new_text = text[:eol] + '\r\n' + lesson + text[eol:]

# ---------- memory.json：在 combat_rework_design_v2 后新增字段 ----------
record = {
    'status': 'partial_implemented_gametest_verified_blueprint_pending',
    'updated_on': '2026-11-25',
    'verification_dir': '阿盖托洛丝/幽冥女王翻新_20261121/验证_第0批_20261124',
    'done': [
        '删除凋零护符召唤仪式（AgaitolosSummonRitual 及其调用方），编译通过',
        '整个世界只规划一座宫城；受128格分块对齐限制，中心为(640,640)而非(666,666)',
        'PalaceProtection：固定核心范围预筛+确认该位置确有宫城分块，规划未生成处不保护',
        'ThroneHall：王座殿几何，复用宫城quarterTurns变换，四朝向往返',
        'AgaitolosArenaEvents：拦截破坏、爆炸、实体/多方块放置、流体生成、桶、工具改方块、生物破坏',
        'NetherPrisonArena：宫城内跳过铺牢狱',
        '新增GameTest：throneHallGeometryFollowsPalaceRotation、palaceProtectionEnvelopeMatchesFixedCore',
        '修复不稳定测试sweepHitFollowsVisualClockAndOnlyHitsOnce：回调内批量runAfterDelay致回调重放，改为测试函数内一次注册（见经验教训FH-L010 2026-11-25条）'
    ],
    'evidence': 'run7–run9_sweep_fix.log 连续三轮全套GameTest 479/479；run6修复前同项失败并带诊断',
    'pending': [
        '封门：现世界仍为PalacePrototypeLayout原型，无王座殿；须精修蓝图接入后对照实物定墙体',
        '精修王庭接入世界生成：候选分段精修_10 01_烬源王庭_完整512.schem（SHA c1d0de5b…）仍为preview_ready，全城/Forge/用户美术未验',
        '创造模式与管理员目前同样被拦，是否留豁免待用户决定',
        '未覆盖：王庭外原有流体自然流入、其他模组直接改方块'
    ],
    'not_checked': ['真实世界进入宫城后的保护与拦截', '多人', '单项数十次重复的稳定性'],
    'gradle_note': 'ForgeGradle EnvironmentChecks证书预检会无超时挂起（FH-L013）；本轮用 -Pnet.minecraftforge.gradle.check.certs=false 并外套 timeout 900'
}
mraw = open(MEMORY, 'rb').read()
mtext = mraw.decode('utf-8')
key = '      "combat_rework_design_v2": {'
k = mtext.find(key)
if k < 0 or mtext.count(key) != 1:
    sys.exit('ABORT: v2 key not unique')
end = mtext.find('\r\n      }', k)
if not mtext.startswith('\r\n      }\r\n    }', end):
    sys.exit('ABORT: v2 block is not the last field of the queen task')
body = json.dumps(record, ensure_ascii=False, indent=2).split('\n')
body = [('      ' + ln) for ln in body]
body[0] = '      "batch0_progress_20261125": ' + body[0].lstrip()
insert = ',\r\n' + '\r\n'.join(body)
pos = end + len('\r\n      }')
new_m = mtext[:pos] + insert + mtext[pos:]

# ---------- 校验 ----------
d_old = json.loads(mtext); d_new = json.loads(new_m)
q_old = d_old['tasks']['agaitolos-wraith-queen-refit-2026-11-21']
q_new = d_new['tasks']['agaitolos-wraith-queen-refit-2026-11-21']
assert q_new.pop('batch0_progress_20261125') == record
assert q_new == q_old and d_new == d_old, 'memory.json content drift'
assert new_text.replace('\r\n' + lesson, '', 1) == text
for t_ in (new_text, new_m):
    assert t_.count('\n') == t_.count('\r\n') + (0 if t_ is new_m else text.count('\n') - text.count('\r\n'))

shutil.copyfile(LESSON, LESSON + '.bak_20261125_batch0')
shutil.copyfile(MEMORY, MEMORY + '.bak_20261125_batch0')
open(LESSON, 'wb').write(new_text.encode('utf-8'))
open(MEMORY, 'wb').write(new_m.encode('utf-8'))
json.loads(open(MEMORY, encoding='utf-8').read())
print('OK lesson +1 line, memory +', len(body), 'lines')
print('lesson sha', hashlib.sha256(open(LESSON, 'rb').read()).hexdigest()[:16])
print('memory sha', hashlib.sha256(open(MEMORY, 'rb').read()).hexdigest()[:16])
