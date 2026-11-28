# 「影」与粒子资源核查

主卡 `e8f4798c-cb8e-466a-97a0-a71ba396266c`，D 项 `930695db-08a4-46ab-a366-d23a62975aa3`。核查日期为 2026-11-28。

## 结论

「影」使用施法者皮肤和原版默认皮肤的现有显示链路，资源来源完整。当前 UmbralLib 与本项目中，尚未发现可以直接接入的正式人物残影实现。本项采用计划批准的现有皮肤方案，交付核查证据。

本次验证覆盖的 3 个粒子定义、75 条纹理引用及 `SpellVfx` 的 20 张纹理均通过离线检查。共解码 94 张独立 PNG，定向错误为 0。后续整合清单可将这一范围登记为离线检查通过，游戏图集加载与视觉验收仍待实际执行。

## 基线与证据

| 项目 | 核实结果 |
| --- | --- |
| Forbidden Hex HEAD | `41857a9e8e3f30779c7ffb9aa663df85338cae34` |
| UmbralLib 子模块 HEAD | `e1b9daa56cf5af6a1e7220324a9a6fbb331cbd32` |
| `git fetch --no-tags origin` | 子模块目录执行成功，退出码 0 |
| 同步后 `origin/master` | `e1b9daa56cf5af6a1e7220324a9a6fbb331cbd32` |
| 实际依赖 | `gradle.properties` 为 UmbralLib 0.3.0，`build.gradle` 引用 `fg.deobf("blank:umbralib:${umbralib_version}")` |
| 本地库 JAR SHA-256 | `c654e4e264f4caad74fcfd6f85567a2a619090fbb2883b5a2013706792002311` |
| 检查运行时 | profile 指定隔离 Python，Pillow 13.0.0，使用 `-B -X utf8` |
| 审计时间 | `2026-11-28T12:09:08.889090+00:00` |

共享工作树和库中存在其他任务的未提交内容。结论对应当前工作树与上述库 JAR，证据 JSON 保存本项输入的文件摘要。共同使用的资源报告通过 `collect_audit()` 在内存中计算，输出写入本项协作目录。

证据目录为 `E:/项目文件/协作资料/ForbiddenHex/visual/缺贴图D_影与粒子核查/`，包含 `audit.py` 与 `evidence.json`。脚本输出文件采用独占创建，复跑时应将上一份结果保留并另选新的输出位置。

## 「影」皮肤链路

入口为 `src/main/java/com/example/akaishi/forbidden/forge/AkaishiForbiddenClientSetup.java` 的 `REWORK_DECOY` renderer 注册。实际实现为 `forge/magic/ReworkDecoyRenderer.java`。

| 条件 | 当前源码选择 |
| --- | --- |
| owner UUID 为空 | `DefaultPlayerSkin.getDefaultSkin()` |
| 有连接且有玩家信息 | `PlayerInfo.getSkinLocation()`，皮肤加载交由原版管理 |
| 连接为空或玩家信息缺失 | `DefaultPlayerSkin.getDefaultSkin(owner)` |
| 模型 | 原版 `ModelLayers.PLAYER`，固定普通臂宽的 `PlayerModel` |

owner UUID 由 `magic/rework/ReworkDecoyEntity.java` 的同步数据提供。实体在服务端通过 `ReworkDecoys` 管理寿命，客户端渲染入口已经存在。本项通过源码确认上述分支，实际皮肤下载、默认皮肤显示及细臂皮肤在当前固定模型上的 UV 仍待游戏观察。

可复现时分别覆盖置影、附影以及 owner/player-info 缺失分支。皮肤显示验证应同时记录玩家皮肤模型、资源重载和观察端。

## 正式残影复用检索

查阅了开发子模块 `libs/UmbralLib` 与独立备份 `E:/项目文件/开发项目/UmbralLib` 的源码目录，并在同步后的 `origin/master` 对 `src` 和 README 检索 `afterimage`、`after.image`、`ghost`、`decoy`。该远端检索无匹配，Git grep 返回 1。

| 已有入口 | 当前用途及复用判断 |
| --- | --- |
| UmbralLib `api/trail/VisualTrail.java` | 保存位置与 tick 样本，支持裁剪和断段。人物模型、姿态与皮肤快照需要调用方另外实现 |
| UmbralLib `api/client/render/VisualFxRenderer.java` | 材质选择、shader 可用性与距离细节入口 |
| UmbralLib `EnergyGeometry`、`TrailRibbon`、`PathRibbon` | 通用几何与轨迹工具 |
| 项目 `SpellCarrierForm.AFTERIMAGE` | 回响载体的雾缕、底光与粒子爆发，实际调用位于 `SpellVisualPainter`、`SpellParticleBursts` |
| 项目 `AncientBladeTrail` | 古代魔法刀带的运动轨迹 |
| `ReworkDecoyRenderer` | 注释将正式外观留给后续视觉批，现行实现为玩家模型加皮肤 |

这些基础能力可供后续明确的人物残影制作使用。当前任务的“存在正式方案即可接入”条件尚未满足。

## 粒子与纹理检查

从 `AkaishiMagicParticles.register()` 追踪到 `AkaishiMagicParticleProviders.onRegisterProviders()`，确认以下三个类型均有 sprite-set provider。

| 注册 ID | JSON 槽位数 | 检查结果 |
| --- | --- | --- |
| `forbidden_hex:spell_mote` | 70 | 四源槽与 11 墨 × 6 载体的下标顺序一致，70 个纹理路径存在 |
| `forbidden_hex:photon` | 1 | 引用现有 `spell_mote_white` |
| `forbidden_hex:glow_mote` | 4 | dot、spark、dust、rune 顺序与 Java 常量一致 |

源顺序取实际 `MagicSource`，墨顺序取 `MagicInkTable` 并与 `MagicInkStyle` 核对，载体顺序取 `SpellCarrierForm`。所有粒子 JSON 同时在 main 与 generated 资源根查找，并检查对应路径的重复情况。

75 条引用共使用 74 张独立粒子 PNG。`SpellVfx` 额外提供 20 张独立 magic PNG。94 张图片全部实际加载解码且存在非零 alpha，其中 90 张为 32×32，4 张为 8×8。具体尺寸、alpha 范围和 SHA-256 见证据 JSON。

本地 UmbralLib JAR 中已找到 Mote、Photon、GlowMote 的三个 type 类和三个 provider 类。该检查确认类条目存在，运行时链接由实际客户端加载验证。

项目显式图集文件 `assets/forbidden_hex/atlases/blocks.json` 配置 `slot` 目录源。粒子通过 `registerSpriteSet` 与 `particles/*.json` 进入原版粒子图集。本次沿此加载入口核查引用。

复用 `tools/visual_resources.py` 的 `collect_audit()`，两个资源根共扫描 3371 个文件，返回 0 errors、0 warnings。该扫描器具有实体、祭坛及运行时动态引用的覆盖边界。本项另外追踪了「影」的动态皮肤路径。

## 验证与交接

| 验证项 | 状态 |
| --- | --- |
| Java 注册、provider 与皮肤回退链路静态核对 | 已完成 |
| 粒子纹理路径、重复路径及槽位顺序 | 已完成 |
| 94 张 PNG 实际解码、尺寸与非空 alpha | 已完成 |
| 本地库 JAR 所需 type/provider 类条目 | 已完成 |
| 全图形扫描器当前覆盖范围 | 3371 文件，0 errors、0 warnings |
| `processResources`、编译与成品包核查 | 本项交付为文档与离线证据，等待主卡资源集成时按改动范围执行 |
| 游戏图集缝合、皮肤下载、视觉与光影、资源重载 | 未验证 |
| 用户外观验收 | 待实际成品与画面 |

本项运行了 Git 与 Python，进程启动范围为这些离线命令。游戏、服务器、GameTest 和 Gradle 的启动 PID 集合为空。

当前工作树缺少主卡提到的 `docs/visual-resources/texture-gap-audit.md`。D 项文件可独立交接，整合时由主协调核对该主清单所在工作树，再引用本报告与证据摘要。本项的静态结果供 A 项复扫和 E 项验收复用。

## 技能应用回执

完整读取 `forbidden-hex-visuals` 与 `forbidden-hex-mod-production`。实际参考包括 visuals 的 `project-map.md`，制作技能的 `feature-requirements.md`、`native-vfx-library.md`、`local-qa.md`，并读取资源、光影、UmbralLib 规则及团队路由。

本次应用了查库优先、从注册追到真实资源、动态皮肤来源核实、Java 槽位顺序核对，以及静态和游戏证据分别记录。按 FH-L004 限定扫描覆盖结论，按 FH-L038 核实可复用方案和任务对象，按 FH-L047 使用离线验证，按 FH-L050 在创建报告与脚本前核查路径。

系统 Python 的 Pillow 预检返回模块缺失，随后使用 profile 指定的现有隔离运行时完成审计。该边界已由 FH-L044 覆盖，本次预检和纠正均有实际工具返回。共享记忆交主协调按稳定任务 ID 登记。
