# Forbidden Hex 视觉库调用指南

适用基线：Minecraft 1.20.1、Forge 47.4.10、Java 17；不引入额外依赖 mod。本文写于 2026-11-24，接口以当前源码为准，签名有出入时以源码和开发配方库（`tools/data/forbidden_hex_development_library.json`）的源码快照为准。

本文只说明“怎么接、接到哪、怎么验”。视觉设计方法见 `forbidden-hex-visuals` 技能，粒子效果制作流程见 `.agents/skills/forbidden-hex-particle-system/SKILL.md`。

## 1. 先查配方，再写代码

新效果开工前先按用途查配方，避免重复造轮子：

| 要做的东西 | 配方 ID |
| --- | --- |
| 环、盘、带、交叉光带、体积管段、流束 | `vfx_ring_band`、`vfx_crossed_beam`、`vfx_tapered_tube`、`vfx_stream_layers` |
| 拖尾、历史轮廓 | `vfx_trail_history`、`vfx_independent_emission_trail_channels` |
| 法阵（四层八槽）与局部锚点 | `vfx_layered_spell_circle`、`vfx_circle_local_anchor`、`vfx_sdf_motif_material` |
| 冲击波前、施法释放 | `vfx_oriented_pulse_front` |
| 事件粒子与共享预算 | `vfx_local_particle_shapes`、`vfx_budgeted_event_particles` |
| 材质、shader 入口、重载与回退 | `vfx_global_render_shader_entrypoints`、`code_material_reload_fallback` |
| 调度器归属、全局准入与诊断 | `code_visual_dispatcher_ownership`、`code_visual_effect_admission_diagnostics` |
| 古法效果节奏包络、法杖锚点、反馈 | `vfx_ancient_envelope_anchor_feedback` |
| 全屏后处理、引力井折射透镜 | `vfx_client_post_effects`、`vfx_gravity_scene_lens` |
| 隔墙揭示描边 | `vfx_occluded_reveal_lines` |
| 动画相位与长会话精度 | `code_visual_clock_precision` |
| 客户端注册与生命周期 | `code_client_registration`、`code_client_visual_lifecycle` |

配方里的 `sha256` 只证明源码字节与登记时一致，不证明运行正确。快照不匹配时，先按当前源码核对调用路径，再更新配方，不要机械重算。

## 2. 选调度器

效果放进哪个调度器，由触发它的网络事件决定。不要新建第五套队列、清理或渲染入口。

| 触发事件 | 放进 | channel | 容量 |
| --- | --- | --- | --- |
| `AncientSpellFx`（古法施法各阶段） | `AncientFxDirector`，用 `registerRecipe(spell, factory)` 注册 `Effect` | `ancient_fx` | 128 |
| `AncientCastFx`（揭示、寻宝描边） | `AncientCastVisuals` | `ancient_cast` | 96 |
| `ReworkCastFx` 与旧 `SpellSoundEvent` 阶段 | `ReworkFxDirector` 的 `Cue` | `rework_cue` | 128 |
| `SpellVisualEvent` / `LinkVisualEvent` / `WardVisualEvent` | `SpellVisualEventHandler.accept` / `acceptLink` | `spell_visual` / `spell_link` | 各 128 |
| 弹体实体 tick | `ProjectileTrailEffects` | 未接入准入 | 按配置 |

四套调度器都在 `AFTER_PARTICLES` 阶段绘制，各自用独立的 `MultiBufferSource.immediate`。跨调度器的半透明层次取决于事件订阅顺序，没有统一排序；两个效果在画面上重叠时，要实际截图检查。

### 古法效果示例（`AncientFxDirector`）

```java
// 客户端初始化时注册一次；factory 每个施法实例调用一次。
AncientFxDirector.registerRecipe(AncientSpell.SOME_SPELL, MySpellVisual::new);

final class MySpellVisual implements AncientFxDirector.Effect {
    private long start;
    public void onEvent(ClientLevel level, AncientSpellFx event) { start = event.worldTick(); }
    public boolean tick(ClientLevel level) { return level.getGameTime() - start < 40; } // false 即结束
    public void render(ClientLevel level, RenderLevelStageEvent frame, MultiBufferSource.BufferSource buffers) {
        float age = level.getGameTime() - start + frame.getPartialTick();
        float alpha = FxEnvelope.env(age, 4f, 20f, 16f); // 上升/保持/衰减
        // ……按下文第 4 节提交几何
    }
}
```

`Effect` 接口的确切方法以 `AncientFxDirector.java` 为准，上例方法名参照了 `FxFeedback` 的实现（`onEvent`/`tick`/`render`）。调度器已经负责准入、STOP/END 处理、换世界和登出时的清理，效果里不要再注册事件监听。

## 3. 全局条目准入与诊断

`ClientVisualBudget` 负责两类计数，互不替代：

- 粒子预算：`reserveSpell(level, amount)`、`reserveSpell(level, position, amount)`、`reserveBrewing(level, amount)`。按每 tick 每个世界共享计数，要么整批成功，要么整批失败。
- 调度器条目准入：`admitEffect(channel)`、`reportActive(channel, count)`、`activeEffects()`、`diagnostics()`。按并发条目计数，上限由 `visuals.maxActiveEffects` 控制，默认 `0`，即不限制。

新的调度器入口（或在已有调度器里新增条目路径）按下面的方式接：

```java
private static final String CHANNEL = "my_channel";

void enqueue(Entry entry) {
    if (!ClientVisualBudget.admitEffect(CHANNEL)) return; // 只跳过绘制条目
    queue.addLast(entry);
    ClientVisualBudget.reportActive(CHANNEL, queue.size());
}
void tick() {
    queue.removeIf(Entry::expired);
    ClientVisualBudget.reportActive(CHANNEL, queue.size()); // 覆盖写，不是累加
}
void clear() {
    queue.clear();
    ClientVisualBudget.reportActive(CHANNEL, 0);
}
```

准入被拒绝时，屏幕反馈、音效和玩法照常执行，只是这一条视觉不画（`SpellVisualEventHandler.accept` 就是这样做的）。未经用户确认，不要设置统一上限。

在开发客户端执行 `/fh_vfx_preview budget`，会在本地聊天里打印：各 channel 的活动条目数和上限、累计拒绝数、本 tick 法术/酿造粒子的用量与拒绝数、光影状态，以及当前是否允许自定义程序。这条命令只读，不改变任何预算；正式发行环境（`FMLEnvironment.production`）不注册它。

## 4. 提交几何与材质

```java
float detail = VisualFxRenderer.detailScale(level, anchor);
if (detail <= 0f) return;                         // 超出效果距离

RenderType type = VisualFxRenderer.material(VisualMaterials.FLOW_ACCENT, SpellVfx.STREAK);
VertexConsumer vertices = buffers.getBuffer(type);
SpellGeometry.texturedRibbon(vertices, pose.last().pose(),
        0f, 0f, 1f, 1f, 0f, 0f, beamLength * 0.5f,
        beamWidth * 0.5f, alpha, red, green, blue);
```

- 提交前，宿主负责把 `pose` 平移到相机相对的锚点，并管理 flush 和生命周期。
- `detailScale` 返回 1 / 0.72 / 0.5（MINIMAL 粒子设置或远景时为 0.5）或 0。主体轮廓保留，先减装饰层（多余的环、符文、细丝）。
- 用 `MultiBufferSource.immediate` 时，一次提交完一个材质的全部顶点，再取下一个材质的 `VertexConsumer`。
- 材质参数可以用资源包里的 `assets/<ns>/visual/materials/<id>.json` 覆盖，按 `F3+T` 重载。新增的 GLSL 全局 uniform 一律用 `forbidden_hex_` 前缀。
- 几何复用 `SpellGeometry`、`SpellVolumeGeometry`、`PathRibbon`、`VisualTrail`，法阵符纹用 `VisualSigilRenderer`。

## 5. 光影兼容与回退

- 是否有光影包只通过 `ClientShaderCompatibility` 判断：`state()` 返回 ABSENT/INACTIVE/ACTIVE/UNKNOWN 之一；`allowsCustomPrograms()` 为假，表示光影已开启、状态未知，或配置了 `forceVanillaRendering`。
- 自定义 shader、特殊深度测试、全屏后处理和场景透镜都必须先检查 `allowsCustomPrograms()`，为假时退回原版 RenderType 和顶点色，主体仍然可见。
- 参考实现：`AncientCastVisuals` 的寻宝描边只在允许自定义程序时提交遮挡层（`GREATER_DEPTH_TEST`），否则只画可见边，不穿墙。
- 后处理（`ClientPostEffects`）另受 `postEffects`、`postStrength` 控制；透镜（`GravitySceneLensRenderer`）另受 `gravitySceneLens`、`energyShaders` 控制。

## 6. 时间与动画相位

- `ClientVisualClock.realSeconds()` / `worldSeconds()` 返回从启动（或首次观察到这个世界）起连续累计的 float 秒数，不会回绕。
- 长会话后 float 精度会下降，约 24 小时后每个 ulp 约 7.8 ms。高频流光或长周期相位要先用 double 取模，再转 float：

```java
float phase = (float) (ClientVisualClock.realSecondsExact() % period);
float worldPhase = (float) (ClientVisualClock.worldSecondsExact() % period);
```

- 时钟只读，读取它不会推进玩法状态。效果年龄优先用世界 tick 加 partial tick，这样暂停时动画也停。

## 7. 生命周期检查表

- [ ] 新效果的触发点是已有网络事件或客户端 tick，渲染回调里只读状态、做插值。
- [ ] 有明确的停止条件：STOP/END/INTERRUPT、目标失效、最长寿命。
- [ ] 换世界、换维度、登出、资源重载时，状态被清空或停止生成。
- [ ] 已接入所属调度器的准入（`admitEffect` 与 `reportActive`）。
- [ ] 粒子在客户端 tick 中按即将发射的数量调用 `reserveSpell` 或 `reserveBrewing`，通过后再生成。
- [ ] 客户端类不进入专用服务端的加载路径，公共 visual 层不反向依赖客户端。

## 8. 验收清单

下面各层分别记录结果，不能互相替代：

| 层 | 方法 | 能证明什么 |
| --- | --- | --- |
| 静态 | `compileJava`，配方库校验器（`tools/forbidden_hex_development.py` 的 `get_development_library`） | 能编译，入口快照一致 |
| 离线 | `vfx_math`（拖尾弧长 UV、发射时间表） | 数学与预算需求，不代表 GPU 开销 |
| 原版画面 | 开发客户端 `/fh_vfx_preview …`，原版渲染，近、中、远三档距离 | 轮廓、节奏、遮挡 |
| 光影 | 同机位开启光影包（目前只验证过 Complementary Reimagined r5.9.3） | 回退是否可见 |
| 诊断 | `/fh_vfx_preview budget` | 条目数与拒绝数是否符合预期 |
| 用户 | 用户实际观看 | 美术是否通过 |

## 9. 已知未验证项

- `Fabulous` 图形模式下的半透明合成顺序，以及透镜深度是否完整，都未验证。
- 只测过一款光影包；其他光影包、分辨率变化（resize）、GPU 帧耗、多人密集施法的性能都未测。
- 服务端共有 69 处 `sendParticles`，不经过客户端门控，也没有节流。
- 隔墙揭示“未通过”的根因仍未实测确定，本次只补了光影回退。
- 现有调用方还没有迁移到 `*SecondsExact`。
- 2026-11-24 加入的全局准入和诊断命令，只有编译证据，还没在游戏里实际查看。
