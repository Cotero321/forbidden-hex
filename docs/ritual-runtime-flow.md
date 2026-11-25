# 仪式运行流程与数据格式(设计草案 v2)

状态:运行时已实现(2026-11-25),GameTest 505/505 通过。代码在 `ritual/RitualRuntime.java`、`ritual/RitualRun.java`,测试在 `forge/ritual/RitualRuntimeGameTests.java`。结构与方块见 `docs/ritual-altar-structure.md`(v5)。

实现时补充的约定(文档原未写明):

- 交互:潜行右键核心在本色仪式间切换选择;右键开始所选仪式;进行中右键显示阶段/剩余秒数或暂停原因。
- 每阶段的 `item` 祭品总数不得超过 8(每座基座 1 件,共 8 座),解析时拒绝。红色仪式阶段 1 因此由 铜锭×4+红石粉×8 改为 铜锭×4+红石粉×4。
- 阶段点祭品不足时,保留期内每秒重试吞噬一次,补放后立即继续。
- `no_energy` 等待中只用 simulate 试探,足额后下一秒才真正扣费。
- 核心在仪式进行中被拆除,按失败结算。
- 读档后找不到仪式定义(数据包移除)时,下一秒清除运行状态并提示,不扣 SAN。
- 特效与音效仍未接入(`fx` 字段只解析,不播放);进入/恢复 HOLDING 只发动作栏提示。

## 1. 已确认的规则汇总

- 启动者必须解锁关联知识(`CodexUnlocks.requireUnlock`,键 `forbidden_hex:codex/<节点>`)。
- 核心是源能消费方,运行期间每 1 秒经 `SourceEnergyNetwork.request` 向祭坛网络索取一次。
- 祭品随阶段逐步吞噬;失败或超时后已吞噬的不返还。
- 限制条件可任意组合:月相、天气、昼夜、群系、维度。
- 成功率在仪式开始的一刻判定一次,之后只是演出。
- 失败 = 终止 + 扣祭坛范围内所有玩家的 SAN(每个仪式自己定固定值)。
- 源能不足:暂停等待,120 秒内没有恢复则直接失败。
- 仪式产出偏向制作物品之外的结果(具体类型还没定,先留接口)。
- 旧的 `AkaishiAltarRitual`(母神祭坛配方)保持不动;`ritual_dagger` 不作为仪式道具。

## 2. 状态机

```
IDLE ──右键核心选仪式──▶ CHECKING ──通过──▶ ROLLING ──▶ RUNNING ──全部阶段完成──▶ SUCCESS
                            │未通过             │                │   ▲
                            ▼                  │                ▼   │补回/恢复
                         提示缺项(回到 IDLE)      │           HOLDING(暂停)
                                               │                │超时
                                               ▼                ▼
                                             FAILED ◀───────────┘
```

| 状态 | 说明 |
| --- | --- |
| IDLE | 结构已成型,等待选择仪式 |
| CHECKING | 一次性检查:知识解锁、限制条件、额外方块、第一阶段祭品。不通过就提示缺什么,不消耗任何东西 |
| ROLLING | 按成功率掷一次骰,结果写进核心的状态,之后不再改变 |
| RUNNING | 逐阶段推进:每秒索取源能,到阶段点吞噬该阶段祭品,播放对应特效 |
| HOLDING | 暂停。原因是源能不足、结构被破坏、限制条件不再满足等。保留期内恢复则回到 RUNNING |
| SUCCESS | 播放成功终态,发放产出,回到 IDLE |
| FAILED | 终止,扣范围内玩家 SAN,播放失败终态,回到 IDLE |

成功率的判定结果在 ROLLING 就已经定了。如果掷骰为"失败",仪式仍然会演出,但会在预设的失败点(默认最后一个阶段的开始)终止。这样玩家能看到"仪式在进行"的过程,而不是点一下就直接失败。祭品按阶段逐步消耗,所以越晚失败损失越多,这是失败代价的一部分,不需要额外规则。

## 3. 每秒循环(只对正在运行的核心)

1. 核心不在 RUNNING 或 HOLDING 就不做任何事,没有仪式时零开销。
2. RUNNING:调用 `SourceEnergyNetwork.request(level, pos, 本阶段每秒消耗, false)`。
   - 成功:阶段计时推进 1 秒。
   - 失败(整笔拒绝,网络不拼凑、不透支):进入 HOLDING,原因记为 `no_energy`。
3. HOLDING 且原因为 `no_energy`:每秒用 `simulate=true` 试探一次。足额就转回 RUNNING;累计等待满 120 秒仍不足就进入 FAILED。
4. 阶段点到达:从基座吞噬该阶段声明的祭品。祭品不足就进入 HOLDING,原因记为 `no_offering`,保留期内补齐即可继续。
5. 限制条件和额外方块不在每秒里反复查,见 §6。

## 4. 中断与保留期

| 原因 | 来源 | 等待上限 | 超时结果 |
| --- | --- | --- | --- |
| `no_energy` 源能不足 | 每秒索取被拒 | 120 秒(已确认) | FAILED |
| `structure` 结构被破坏 | 增量监听发现粉笔、核心或基座位变化 | `hold_ticks`,默认 60 秒 | FAILED |
| `condition` 限制条件不再满足 | 例如天亮了、天气变了 | `hold_ticks` | FAILED |
| `no_offering` 阶段祭品不足 | 阶段点检查 | `hold_ticks` | FAILED |

- 保留期内原因消失就恢复,计时清零。
- 同时存在多个原因时,每个原因各自计时,任何一个超时就失败。
- 每次进入 HOLDING 或恢复,都向范围内玩家显示原因和剩余时间。
- 特效按视觉规范里的"中断"终态执行:连线先撤,法阵淡出,颜色冷紫转灰紫;失败终态是冷紫转珊瑚。

## 5. 失败的结算

1. 停止特效,播放失败终态。
2. 找出"范围内"的玩家,每人扣除该仪式声明的 `san_loss`(固定值)。
3. 已吞噬的祭品不返还;尚未吞噬的、还放在基座上的物品保持原位。
4. 核心回到 IDLE。

范围的默认值:以核心为中心,水平 16 格、垂直 ±8 格(v2 已确认)。

## 6. 检查什么、什么时候检查

| 检查项 | 时机 | 方式 |
| --- | --- | --- |
| 结构成型 | 放置或破坏相关方块时 | 沿用增量监听,只重查受影响的位置 |
| 知识解锁 | 仅 CHECKING | `CodexUnlocks.requireUnlock(启动者, 键)` |
| 限制条件 | CHECKING;RUNNING 中每 20 秒复查一次 | 读世界的月相、天气、时间、群系、维度,代价很小 |
| 额外方块 | 仅 CHECKING | 按声明的固定坐标逐个查,不扫描区域 |
| 稳固物摘要 | 结构变化时由监听维护 | ROLLING 只读摘要,不临时扫描 |

运行中不监听额外方块的位置。若某个仪式需要"持续保持",由该仪式在复查时再看那几个坐标。

## 7. 数据格式草案(一个仪式一份 JSON,数据包)

这是字段示意,不是最终格式。

```json
{
  "id": "forbidden_hex:ritual/example",
  "category": "nether",
  "unlock_key": "forbidden_hex:codex/example_node",
  "conditions": {
    "moon_phase": [0],
    "weather": "clear",
    "time": "night",
    "biomes": ["minecraft:basalt_deltas"],
    "dimensions": ["minecraft:the_nether"]
  },
  "extra_blocks": [
    { "offset": [3, 0, 1], "block": "minecraft:soul_fire", "symmetry": "rotate4" }
  ],
  "success": {
    "base": 0.40,
    "cap": 0.95,
    "per_stabilizer": 0.02,
    "prefer_kind": [{ "kind": "soul_candle_cluster", "bonus": 0.06 }],
    "prefer_trait": [{ "trait": "light", "bonus": 0.04 }],
    "avoid_trait": [{ "trait": "water", "penalty": 0.05 }]
  },
  "stages": [
    {
      "duration_s": 20,
      "energy_per_s": 4,
      "offerings": [
        { "type": "item", "id": "minecraft:bone", "count": 4 }
      ],
      "fx": { "effect": "ritual_charge", "sound": "ritual_charge" }
    },
    {
      "duration_s": 30,
      "energy_per_s": 8,
      "offerings": [
        { "type": "entity", "id": "minecraft:sheep", "count": 1 },
        { "type": "health", "amount": 6 }
      ],
      "fx": { "effect": "ritual_surge", "sound": "ritual_surge" }
    }
  ],
  "hold_ticks": 1200,
  "san_loss": 15,
  "outcomes": [
    { "type": "unlock_codex", "key": "forbidden_hex:codex/next_node" }
  ]
}
```

字段说明:

- `category`:`nether`、`end`、`overworld`。必须和结构的粉笔色一致,否则不能选这个仪式。小型分支仪式也是普通条目,只是数值更小。
- `conditions`:每一项都可以省略,省略就是不限制;列出的多项同时满足才算通过。
- `stages[].offerings.type`:`item`(基座上的物品)、`block`(指定位置的方块)、`entity`(范围内的生物)、`health`(玩家生命值)。祭品种类以后可以继续加。
- `stages[].fx`:只引用现有视觉库和音效库里的 ID,不在 JSON 里写代码。
- `outcomes[]`:成功后的产出,按类型组合,具体类型还没定(§9)。
- `san_loss`:固定值,失败时扣范围内每位玩家。
- 数据包重载时,服务端校验所有引用的 ID、方块和物品是否存在;无效条目跳过并写日志,不会让存档崩溃。

## 8. 基座与祭品的细节

- 基座上的物品只在 CHECKING 和阶段点被读取,不每 tick 查。
- 阶段点从离核心最近的基座开始吞噬,距离相同按坐标顺序,保证结果可复现。
- `health` 类祭品只扣发起者,不允许致死;不足时进入 HOLDING(`no_offering`)。(v2 已确认)
- `entity` 类祭品要求生物在范围内且活着,吞噬时生物消失并播放特效。
- 玩家可以在 RUNNING 期间继续往基座补放后续阶段的祭品。

## 9. 仪式产出

产出走一个统一的接口:`type` 决定处理器,处理器拿到"核心位置、发起者、范围内玩家"。

- 第一批(v2 已确认):解锁秘典节点、传送、给玩家长期效果。
- 第二批:召唤生物、改变世界。
- 暂未排期:改造物品词条。

## 10. 性能要点

- 没有仪式在运行的核心不产生任何周期性工作。
- 运行中的核心每秒一次,只做一次源能索取和少量计数。
- 限制条件每 20 秒复查一次,不是每秒。
- 结构变化只经增量监听,不全域扫描。
- 特效按现有预算体系申请,远处和低粒子档自动删减装饰。

## 11. 已确认(v2)

v2 按默认值确认了遗留项:

1. "范围内"= 以核心为中心,水平 16 格、垂直 ±8 格。
2. `health` 祭品只扣发起者,不允许致死,不足时进入 HOLDING(`no_offering`)。
3. 掷骰为失败时的终止点由每个仪式自己声明(`fail_at_stage`,从 1 开始),默认最后一个阶段开始时。
4. 限制条件运行中每 20 秒复查一次。
5. 结构被破坏、条件不满足等中断的保留期默认 60 秒,每个仪式可改。
6. 等待期间法阵淡显,核心界面显示倒计时。
7. 第一批产出类型:解锁秘典节点、传送、给玩家长期效果。召唤生物和改变世界放到第二批。

首批三个仪式的具体数值见 `docs/ritual-designs.md`。

## 11.1 原待确认点(v1,已由上面回答)

1. "范围内"的半径是否按水平 16 格、垂直 ±8 格?
2. `health` 类祭品是否扣发起者一人?生命不足时只能进 HOLDING,不允许致死,可以吗?
3. 掷骰为失败时,默认在最后一个阶段开始时终止是否合适?也可以每个仪式自己声明失败点。
4. 限制条件在运行中每 20 秒复查一次是否合适?
5. 仪式产出第一批想做哪几类?现在先留接口也可以。
