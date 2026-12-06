# 阿盖托洛丝 22 秒 CG 重制——渲染着色与特效联动方案

> **文档定位**：本轮审阅与预演阶段的视觉特效与着色管线设计规格，面向总策划、总监、美术_建模、代码主程序 1 与代码副程序 2 对接。
> **基线与红线**：基于冻结基线 `d6cb82ad51d6fcd2a5bcc2e6ef4c7c6b07043048`、`UmbralLib 0.4.1 (7711161)`（含 `docs/visual-resources/umbralib-post-composite-7711161.patch`）及《补充规格》（`task-628ff6/docs/agaitolos-cg-remake-scope.md`）。**本轮审阅与原速预演通过前，不修改正式战斗逻辑、正式着色器源码、游戏资源与冻结包 `d6cb82a`。**

---

## 1. 现有渲染管线核查与 UmbralLib 复用结论

按 `.codex/rules/umbralib-visual/RULE.mdc` 与 `.codex/rules/shader-compatibility/RULE.mdc` 完成查库与本体核对，本方案**不新增外部运行 Mod，不新增 UmbralLib 公开 API**，全部在既有能力与本体内容着色器向后兼容扩展内落地：

| 层级 | 现有可复用能力（已核源码） | 本次 22 秒重制用法 | 为什么无需重复造轮子 / 边界说明 |
| --- | --- | --- | --- |
| **UmbralLib 光影后加载** | `PostComposite` / `PostCompositeLayer`（含 `7711161` 补丁的 `order()`、`active()`、`renderWithoutShaderPack()`、`Frame.sampleScene(...)`） | 光影关闭走 `AFTER_PARTICLES`；光影开启由 `ClientShaderCompatibility` 路由至 `AFTER_LEVEL` 单次合批绘制 | 保证每帧仅绘制一次、深度测试开/深度写入关、退出即恢复 GL/FBO 状态 |
| **UmbralLib 局部场景透镜** | `GravitySceneLensRenderer`（`umbralib:gravity_lens`，经 `PostCompositeLayer(order=-10)` 调用） | 用于 **S3a 远方虚空裂隙空间扭曲**（`164–192t`）与 **S5 近阶余压折射**（`304–314t`） | 两时段完全错开，单帧仍满足 `≤ 1 次` 场景色深拷贝上限，且受 `CinematicScreenSpace.allowsLens` 保护区裁剪 |
| **UmbralLib 几何与轨迹** | `VisualPulseRenderer`（`umbralib:pulse_front`）、`EnergyGeometry`、`VisualTrail`、`ClientVisualBudget` | 掌心定向冲击环、慢走轻量步涟、顿镰主波前/越阶续波、飞镰双刃拖尾 | `ClientVisualBudget.detailScale` 默认 `effectDistance=64` 格（`52.48` 格外降为低细节）；长厅 45–60 格起镜时，**主形几何按有界会话合同绘制，仅装饰碎屑/次级拖尾走 `detailScale` 分级** |
| **本体内容着色器** | `forbidden_hex:royal_fracture`、`royal_blade`、`royal_regalia`（均复用 `umbralib:energy` 顶点着色器，由 `VisualMaterials` 预注册步阶材质绑定） | 保留既有战斗默认 uniform（`0.0`），仅最小化扩展 `royal_fracture` 的虚空裂隙模式（`CourtFlameMode=2.0`）与 `royal_blade` 的高速破空参数区间 | 禁止在顶点排队时动态改共享 shader uniform；延续 `AgaitolosIntroLayers` 的离散步阶预注册材质模式 |
| **贴图与原版回退** | 现有 4 张中性灰白 RGBA 贴图（`agaitolos_intro_soul_flame/blade_mask/crown_regalia/wave_front.png`）+ **拟议新增 1 张** `agaitolos_intro_void_vortex.png`（128×128 中性灰白 RGBA） | 故障、`forceVanillaRendering=true` 或光影探测未知时，退回 `entityTranslucentEmissive` + 顶点染色 | 保持主体轮廓、身份色与可读性，不出现纯黑块或完全消失 |

---

## 2. 22 秒（440t @ 20fps）分段视觉演进总规划

时间轴对齐总策划 S1–S6（`[0, 440)t` + `[-2, 0)t` 预热），同时全部驱动曲线均以**语义事件名 + 阶段归一化进度 `p ∈ [0, 1]`**表达；若最终定稿微调段界（如主程序技术评估建议的 `[0,100)/[100,205)/[205,315)/[315,430)/[430,440)`），仅需平移事件 tick，无需重算着色器参数。

### 2.1 四大电影感演进阶段与色温/明暗弧线

1. **阶段 A · 长厅雾效压暗与景深氛围（S1：`[0, 80)t` · 0.0–4.0s）**
   - **雾效协同**：配合主程序在 `ViewportEvent.RenderFog`（`FOG_TERRAIN`）的远景雾窗覆写（预演参考 `FogStart ≈ 64` 格、`FogEnd ≈ 88` 格），确保 45–60 格处王座椅背、扶手与台阶外缘清晰不被雾吞，同时在王座后方保留厅深冷雾层次。
   - **电影景深氛围（非全屏模糊）**：通过三层纵深视觉锚点建立电影感——前景柱列暗影与近侧缓飘冷灰微尘（低 α ≤ 0.22）、中景 3 对/6 对踏面伏火由近及远错拍引燃、远景王座上方极克制的负形暗青辉光；外缘叠加柔和 2.35:1 遮幅与极轻边缘暗角（仅外围 18% 压暗 ≤ 0.22，中心王座零遮挡）。
   - **着色联动**：`royal_fracture`（`CourtFlameMode=1.0`）`GlowStrength: 0.45 → 0.88`，`FissureScroll: 0.26 → 0.38`；`royal_regalia` 仅在王座后翼保持极低 `CrownLock=0.10 → 0.25` 预兆光。

2. **阶段 B · 慢走威压气场（S2：`[80, 160)t` · 4.0–8.0s）**
   - **主体让位原则**：Boss 由王座起身向前慢走时，全厅伏火高度从 `0.65` 格缓降至 `0.36` 格、亮度微收（`GlowStrength: 0.88 → 0.70`），避免脚边高亮火焰干扰步态、重心起伏与裙摆/披风滞后随动的读形。
   - **威压气场三层**：
     - 脚下步履微涟：每次落脚（绑定建模步态事件 `footstep_l / footstep_r`）触发微型贴地魂火环（半径 `1.35` 格，宽 `0.10` 格，寿命 `10t`，α ≤ 0.30），只强化“每一步皆压迫王庭”的重量感，不冒充攻击预警圈。
     - 地缝暗脉收束：`royal_fracture`（`CourtFlameMode=0.0`，低 `GlowStrength=0.52`）在长厅中轴石砖缝隙中以低饱和深青暗脉向 Boss 方向缓慢流动，为 S3 虚空召引铺垫能量方向。
     - 冠影与披风气韵：`royal_regalia`（`CrownLock: 0.25 → 0.55`, `RegaliaFlow: 0.68 → 0.80`）使近冠虚影在头顶缓缓凝形并随慢走微滞后；披风外侧每 `4t` 散出 2 点深青微粒（`#247B83`, α ≤ 0.26），严格避开肩颈与面部。

3. **阶段 C · 召唤高潮：虚空裂隙 → 旋转飞镰 → 入掌蓄势（S3–S4：`[160, 290)t` · 8.0–14.5s）**
   - 本轮视觉与着色浓度最高段落，色温由“幽青暗厅”短暂切入“深渊黑紫 `#0B0714` + 皇家冷紫 `#8A56E2` + 魂火青白 `#A6F3FF`”的高对比冲突，详见 **第 3 节专项设计**。

4. **阶段 D · 顿镰定庭与宣诏余韵（S5–S6：`[290, 440)t` · 14.5–22.0s）**
   - **S5 顿镰定庭（`[290, 350)t`）**：`290t` `scythe_slam`（触点 `cg_scythe_contact` 精确落于 `Y=0.000`）同拍触发 `VisualPulseRenderer` 主波前（`radius=6.2f, width=0.28f, duration=20t`）、扣冠光尘 12 点、8t 平方衰减震屏（`pitch 1.6°, yaw 0.9°`）；`304–314t` 高配触发近阶局部余压折射（720p 下位移 ≤ 1–2 px）与柱脚返光（`royal_fracture` 竖向冷光带，α ≤ 0.36）；随后全厅伏火压低至 1/3 高。
   - **S6 抬眼宣诏与回交（`[350, 440)t`）**：`royal_regalia` 切入柔边冷侧光（`CrownLock=0.65`, α ≤ 0.24）勾勒眼心与刃脊；背景青烬远离主角 ≥ 2.5 格（每 `6t` 3 点，α ≤ 0.24），为三段字幕（每句 ≥ 36t）与称号（`banner_cue @ 370t`）留出纯净暗区；`430–440t` 预淡黑与 10t 受控转场回交，会话结束即时清空全部暂态参数与 FBO 采样缓冲。

---

## 3. 核心新增桥段专项设计：远方虚空招镰与入掌回荡

### 3.1 玩家读形合同（按 `forbidden-hex-particle-system` 去层对照）

玩家不看说明即可在 6.5 秒内清晰读出三个因果动作：
1. **远方开裂（S3a）**：远方半空撕开一道深渊暗核的紫青虚空裂隙并伴随空间微扭曲，而非普通传送门或亮白光球；
2. **飞镰特写（S3b–S3c）**：一柄完整月牙大镰刀自裂隙旋出、高速自转破空飞向女王，**特写下刃身与刃尖全程清晰完整**，拖尾与残影仅表达转速与轨线，绝不糊屏或误读为多把镰刀；
3. **入掌认主（S4）**：镰柄精准撞入女王右掌，掌心爆发垂直于柄轴的定向冲击环，流光自握柄贯通至刃尖凝白，同时王冠与双翼激起一圈能量光晕回荡。

### 3.2 三段式特效与着色联动明细

#### ① 远方虚空裂隙 / 虚空涡流显现（S3a：`[160, 196)t` · 锚点 `cg_void_rift`）

| 图层 | 管线 / 着色器 / 材质 | 驱动事实与形态 | 去掉后少读到什么 |
| --- | --- | --- | --- |
| **L-V1 裂隙暗核与紫青撕边** | `royal_fracture` 拟议模式 `forbidden_hex_CourtFlameMode = 2.0`（`SHADER_ALPHA` 暗核层 + `ENERGY_ADDITIVE` 撕边层）；贴图 `agaitolos_intro_void_vortex.png` | 锚定 `cg_void_rift`（Boss 侧前方 18–26 格，距特写机位 8–14 格）。`160–170t` 竖直细缝撕开（宽 `0.15 → 1.4` 格，高 `0.8 → 3.4` 格）；`170–188t` 展开为不规则锯齿裂口 + 中心吸光黑紫核（`#0B0714`, α `0.92`）+ 三臂无接缝涡流（`atan*3` 周期连续，参照 `blink_rift.fsh` 原理）；`188–196t` 镰刀完全出隙后由外向内坍缩闭合 | 失去“虚空撕裂”的实体开口感，镰刀像凭空刷出 |
| **L-V2 局部空间引力扭曲**（高配可选，`detail >= 0.75`） | `UmbralLib` `GravitySceneLensRenderer`（`umbralib:gravity_lens`，`PostCompositeLayer(order=-10)`） | `164–192t` 对裂隙周围背景做克制的径向+切向折射（`radius=1.8f`, `strength: 0.0 → 0.28 → 0.0`），受 `CinematicScreenSpace.allowsLens` 保护区裁剪，绝不扭曲前景镰刀刃尖或字幕区；低配/故障无报错跳过，由 L-V1 外环承接 | 少一层电影级空间坍缩质感（不破坏主体读形） |
| **L-V3 虚空负压吸聚尘丝** | 客户端粒子通道 `PARTICLES`（上限 36/t） | `160–186t` 每 `2t` 在裂隙外围半径 `2.2–3.4` 格生成 5 点冷紫/幽青微粒（`#7E4AD9` / `#63DCCD`），以向心螺旋速度吸入 `cg_void_rift`（寿命 `8t`） | 少一层“远方能量正被裂隙抽吸”的动势引导 |

#### ② 镰刀高速旋转破空拖尾与残影（S3b–S3c：`[186, 240)t` · 锚点 `cg_flying_scythe_root` / `cg_flying_blade_root` / `cg_flying_blade_tip`）

> **刃尖完整与特写清晰度红线（对应 `FH-AGA-GRIP-03` / `FH-PARTICLE-LAYER-01`）**：
> - 严禁在镰刀刃尖正前方放置加色雾团或过宽高光带；
> - 拖尾外层峰值 α 锁定 `≤ 0.62`（显著低于实体镰刀不透明度），确保任何特写角度下实体月刃的像素轮廓与刃尖清晰可辨；
> - 所有拖尾与流光均以模型真实刃线（`cg_flying_blade_root → cg_flying_blade_tip`）采样，高速旋转段按 `0.25t` 子步插值，杜绝多边形折角与离刃漂移。

| 图层 | 管线 / 着色器 / 材质 | 驱动事实与形态 | 去掉后少读到什么 |
| --- | --- | --- | --- |
| **L-S1 贴刃旋转流光** | `royal_blade`（`SHADER_ALPHA`）+ `agaitolos_intro_blade_mask.png` | 紧贴飞镰真实刃面网格；`BladeGrain=0.58`，`BladeDrift=1.45`（高速段）→ `0.85`（减速对掌段），`BladeSweep` 随自转角相位扫过刃脊，刃尖保留极细银白像素高光（`#E8DFF5`） | 特写镜头下镰刀偏暗平，缺少金属与虚空附魔质感 |
| **L-S2 螺旋破空双层拖尾** | 复用 `AgaitolosBladeTrail` 真实刃线双段采样：外层 `royal_blade`（`SHADER_ALPHA`）+ 刃尖细芯 `umbralib:energy`（`ENERGY_ADDITIVE`） | `188–236t` 随飞镰三维位移 + 本地自转生成连续螺旋丝带：外层由深渊紫 `#3B1E5C` 渐变至幽青 `#247B83`（寿命 `5.5t`，`224t` 起随减速线性收短至 `1.5t`，α ≤ 0.62）；刃尖最外缘附着 1 条宽 `0.045` 格的青白破空细线（`#A6F3FF`, α ≤ 0.85），精准勾勒旋转包络 | 失去高速破空的轨迹连贯性与三维空间速度感 |
| **L-S3 三阶离散旋转残影** | `royal_blade` 低透冷紫变体（`SHADER_ALPHA`，无白热高光） | 仅在最高转速段 `194–228t` 生效：沿历史自转角 `-15° / -32° / -52°` 绘制最多 3 片纯冷紫半透轮廓残影（`#4A2B7A`，α 严格阶梯 `0.28 / 0.16 / 0.08`），`228–232t` 平滑归零 | 少一层旋转残影张力；严格限制 3 层且去高光，避免误读为“多把镰刀” |
| **L-S4 破空风屑**（中/高配） | `PARTICLES` 通道 | `192–228t` 每 `3t` 沿螺旋外缘甩出 3 点暗紫/银青微屑（寿命 `6t`，α ≤ 0.40），远离相机近裁面（`dist < 1.8` 格不生成，防糊屏） | 少一层空气被高速月刃切开的细微氛围 |

#### ③ 镰刀入掌瞬间的能量冲击与光晕回荡（S4：`[240, 272)t` · 锚点 `cg_grip_anchor` + `cg_blade_envelope` + `cg_crown_top`）

| 图层 | 管线 / 着色器 / 材质 | 驱动事实与形态 | 去掉后少读到什么 |
| --- | --- | --- | --- |
| **L-C1 入掌顿挫闪核** | `umbralib:glow`（`ENERGY_ADDITIVE`） | `240t`（`scythe_catch`，飞镰隐藏、持握骨镰刀同帧显形）在 `cg_grip_anchor` 触发 4t 紧凑闪核（半径 `0.55` 格，色值 `#C8F8FF → #63DCCD`，α `0.88 → 0`），不铺满全屏，保手部与握柄清晰；配合 3t 轻震（`pitch 0.7°, yaw 0.4°`） | 接握瞬间缺少“力量撞击入掌”的视觉定拍 |
| **L-C2 柄轴定向冲击环** | `VisualPulseRenderer`（`umbralib:pulse_front` + `agaitolos_intro_wave_front.png`） | 法线取实时握柄轴向（`grip → blade`）：`240–254t` 主环自掌心径向炸开（`radius=2.6f, width=0.18f, duration=14t, rgb=0x4B2B82, edgeRgb=0x9AF3FF`）；`244–258t` 次级回声环（`radius=3.4f, α=0.35`） | 失去“垂直于握柄的能量爆发”空间立体感 |
| **L-C3 掌心→刃尖认主流光** | `royal_blade`（`SHADER_ALPHA`） | `240–264t` 驱动 `BladeSweep: 0.0 → 1.08`（由握柄沿刃根急速涌向刃尖），`250–264t` 叠加 `BladeConverge: 0.0 → 1.0` 双线汇尖凝白，特写下呈现完整的刃面流光觉醒 | 接握后刃面沉寂，缺乏与挥镰蓄势的视觉衔接 |
| **L-C4 王冠与肩翼光晕回荡** | `royal_regalia`（`SHADER_ALPHA`）+ `PARTICLES` | `242–272t` 在 `cg_crown_top` 与双翼内缘激发一次紫青回荡波（`RegaliaFlow: 0.72 → 1.15 → 0.76`, `CrownLock: 0.55 → 1.0 → 0.72`），同拍自掌心径向散出 14 点冷青光尘（寿命 `8t`，避开眼部与字幕区） | 缺少“武器回归唤醒女王全躯威压”的整体回响 |

---

## 4. 可执行参数节奏总表（440t / 22.0s）

> **说明**：所有连续变化 uniform 在程序落地时沿用 `AgaitolosIntroLayers` 的**离散预注册步阶材质表**（`BLADE_STEPS=32`、`CROWN_STEPS=16`、新增 `RIFT_STEPS=16`），不在顶点批次内动态修改共享 shader uniform。

| 阶段 | Tick 区间（名义秒） | 关键事件 | `royal_fracture`（伏火/地缝/裂隙） | `royal_blade`（刃纹/拖尾/收敛） | `royal_regalia`（冠影/侧光/回荡） | 脉冲波前 / 透镜 / 雾效与预算控制 |
| --- | --- | --- | --- | --- | --- | --- |
| **P0 预热** | `[-2, 0)` | 区块与资源预热 | 不绘制，仅校验材质与贴图就绪 | 不绘制 | 不绘制 | 校验 `ClientShaderCompatibility` 与雾窗前置条件 |
| **S1 长厅起镜** | `[0, 80)`<br>0.0–4.0s | `0t: court_ignite` | `Mode=1.0`（伏火）<br>`Glow: 0.45→0.88`<br>`Scroll: 0.26→0.38`<br>`Density: 7.5` | 未启用（`0.0`） | `Flow: 0.65`<br>`CrownLock: 0.10→0.25`（王座后翼极淡负形） | 地形雾 `FogStart≈64, FogEnd≈88`；6 条伏火错拍引燃；中景慢飘灰尘 ≤12/t |
| **S2 慢走威压** | `[80, 160)`<br>4.0–8.0s | `80t: walk_start`<br>`footstep_l/r` | 伏火压低至 `0.36` 格 `Glow: 0.88→0.70`；中轴地缝 `Mode=0.0, Glow=0.52` | 未启用（`0.0`） | `Flow: 0.68→0.80`<br>`CrownLock: 0.25→0.55`（近冠缓缓凝形） | 每次落脚轻量 `STEP_ECHO`（`r=1.35f, α≤0.30`）；披风气韵 2 点/4t |
| **S3a 虚空裂隙** | `[160, 188)`<br>8.0–9.4s | `160t: void_rift_open` | **裂隙主体 `Mode=2.0`**<br>`Glow: 0.55→1.18`<br>`Scroll: 0.65→1.15`<br>`Density: 9.5` | `180t` 刃尖探出：`Grain=0.52, Drift=0.95, Sweep=0.35` | `Flow: 0.85`<br>`CrownLock: 0.55→0.65`（抬手召引微亮） | **`164–192t` 裂隙 `GravityLens`**（高配，`r=1.8f, strength≤0.28`）；负压吸聚尘 5 点/2t |
| **S3b 旋转破空** | `[188, 224)`<br>9.4–11.2s | `188t: scythe_launch` | 裂隙 `188–196t` 坍缩闭合（`Glow: 1.18→0.0`）；厅内伏火维持 `0.55` | **高速特写拉满**：`Grain=0.58, Drift=1.45`；螺旋拖尾（α≤0.62）+ 刃尖亮线 + 3 阶残影 | `Flow: 0.80`<br>`CrownLock: 0.60` | 破空风屑 3 点/3t（距相机 `<1.8` 格剔除）；严格保障特写刃尖完整不糊屏 |
| **S3c 迫近对掌** | `[224, 240)`<br>11.2–12.0s | `224t: scythe_approach` | 伏火微压暗（`Glow: 0.55→0.42`）让位手部特写 | `Drift: 1.45→0.85`；残影 `232t` 归零；拖尾寿命 `5.5t→1.5t` | `Flow: 0.76`<br>`CrownLock: 0.62` | 镜头焦距锁手掌与完整月刃；留出 `238–240t` 2t 碰撞前呼吸 |
| **S4 接镰蓄势** | `[240, 290)`<br>12.0–14.5s | `240t: scythe_catch` | 伏火受气浪短暂外伏后回稳（`Glow: 0.42→0.72`） | `240–264t` `Sweep: 0.0→1.08`, `Converge: 0.0→1.0`；`264–290t` 挥镰双层拖尾 | **`242–272t` 光晕回荡**：`Flow: 0.72→1.15→0.76`, `CrownLock: 0.55→1.0→0.72` | `240t` 掌心闪核(4t) + **柄轴定向冲击环**(`r=2.6f/3.4f`) + 14 点光尘 + 3t 轻震 |
| **S5 顿镰定庭** | `[290, 350)`<br>14.5–17.5s | `290t: scythe_slam` | `304–324t` 双柱脚返光（`Mode=1.0`, α≤0.36）；`310t` 起伏火压至 1/3 高 | `290–300t` 刃尖余辉收敛（`Converge: 1.0→0.25`） | `290t` 扣冠光尘 12 点；`CrownLock: 0.72→0.50` | `290t` 主波前(`r=6.2f, 20t`) + 8t 震屏；**`304–314t` 近阶余压 `GravityLens`**（高配，`r=0.46f, strength≤0.14`）；余灰 4 批 |
| **S6 宣诏回交** | `[350, 440)`<br>17.5–22.0s | `370t: banner_cue`<br>`440t: release` | 伏火低焰收尾（`Glow: 0.38→0.0` @ `434t`） | 仅保留极弱自然刃面光泽（`Grain=0.40, Sweep=0.0`） | `350–430t` 抬眼冷侧光（`CrownLock=0.65`, α≤0.24） | 背景青烬 3 点/6t（离主角 ≥2.5 格）；`430–440t` 预淡黑与 10t 受控转场，退出即全量释放 |

---

## 5. 光影后加载、分级预算与安全降级合同

### 5.1 渲染阶段与绘制顺序（`PostCompositeLayer.order()`）

1. **光影关闭**：世界几何层在 `RenderLevelStageEvent.Stage.AFTER_PARTICLES` 绘制；局部场景折射透镜（`renderWithoutShaderPack() = true`）在 `AFTER_LEVEL` 以 `order = -10` 执行。
2. **光影开启（`ACTIVE`，Oculus/Iris）**：跳过 `AFTER_PARTICLES`，由 `PostComposite` 在光影最终合成之后的 `AFTER_LEVEL` 按固定顺序单次合批：
   - `order = -10`：`agaitolos_intro_lens`（S3a 虚空裂隙透镜 / S5 近阶余压透镜，同帧最多 1 次 `Frame.sampleScene` 拷贝）；
   - `order = 0`：`cinematic_cues`（伏火、地缝、虚空裂隙、飞镰拖尾与残影、贴刃流光、掌心冲击环、顿镰主波前、冠影与侧光；深度测试开、深度写入关，严格受长厅石柱与建筑遮挡）；
   - `RenderGuiEvent.Post`：2.35:1 黑边、三段字幕与避脸/避刃称号。
3. **光影色调映射校准**：光影包已完成世界 Tonemapping，后加载绘制的加色层（`ENERGY_ADDITIVE`）在光影开启时需预留统一亮度倍率系数 `postCompositeGlowScale = 0.80`（默认 `1.0` 关闭时），防止裂隙撕边、掌心闪核或伏火在 Bloom 光影下过曝泛白（实机光影下再做 A/B 校准）。

### 5.2 分级预算与不可裁切保底清单

- **单观众单会话硬上限**：粒子出生峰值 `≤ 36 / tick`、同时存活 `≤ 96`（中档 `≤ 60`、低档 `≤ 32`）；局部场景拷贝 `≤ 1 次/帧`；残影层 `≤ 3`。
- **长厅远距豁免规则**：在 45–60 格起镜与远方虚空特写中，**裂隙主形、飞镰主刃流光、双侧主伏火**按有界会话合同提交（不受 `detailScale` 在 52.48 格处的衰减裁切）；其余粒子碎屑、残影、柱返光与折射按 `detailScale` 阶梯裁切：
  1. **完整档（`detail ≥ 0.75`）**：全开（含 S3a/S5 局部场景折射、3 阶残影、柱脚返光、48 段波前）。
  2. **中档（`0.55 ≤ detail < 0.75`）**：关闭 `GravityLens` 局部折射、关闭柱脚返光、残影减至 2 阶、波前 32 段。
  3. **低档（`detail < 0.55`）**：关闭残影与破空风屑、大幅削减披风与背景余烬、波前 20 段。
  4. **故障 / `forceVanillaRendering=true`**：无报错退回 `entityTranslucentEmissive` + 中性灰白贴图 + 顶点染色；**四项叙事核心永久保底可见**：双侧主伏火、远方虚空裂隙轮廓与螺旋主拖尾、入掌冲击环与刃尖流光、顿镰主波前与抬眼侧光。

---

## 6. 关键帧视觉设计稿（本轮交付）

四张 2.35:1 宽银幕关键帧视觉稿位于 `E:/项目文件/协作资料/ForbiddenHex/visual/agaitolos-cg-22s-vfx/`，用于统一总策划、建模预演与着色器调参的构图与色阶基准：

| 编号 | 文件名 | 对应阶段与 Tick | 画面审阅重点 |
| --- | --- | --- | --- |
| **KF01** | `KF01_S1_hall_long_shot.png` | S1 长厅起镜 · `t=30t` | 45–60 格中段起镜、雾效克制保王座轮廓、双侧错拍伏火层次与电影纵深构图 |
| **KF02** | `KF02_S3a_void_rift_open.png` | S3a 虚空裂隙 · `t=176t` | 远方黑紫吸光裂隙、紫青撕裂锯齿、三臂涡流、负压吸聚尘丝与初现镰刃 |
| **KF03** | `KF03_S3b_scythe_spin_closeup.png` | S3b 旋镰破空特写 · `t=208t` | 专属特写机位、月牙刃尖完整入画不裁切、紫青双层螺旋拖尾与 3 阶低透冷紫残影 |
| **KF04** | `KF04_S4_palm_catch_impact.png` | S4 入掌回荡特写 · `t=242t` | 镰柄入掌顿挫闪核、柄轴定向冲击环、刃面流光贯通凝白与王冠肩翼紫青光晕回荡 |

> **制图方式说明**：本轮图像生成模型接口异常（3 次重试均未返回图像数据），上述 4 张 `1920×816`（2.35:1）关键帧稿已改为程序化矢量合成的**构图与着色参数示意稿**，内置色卡、关键着色器参数标注与 5% 安全区框，可直接用于总策划、建模预演与程序管线对齐。

---

## 7. 跨角色对接接口清单（供总策划 / 建模 / 程序直接对齐）

1. **对接美术_建模（预演动画与舞台骨骼扩展）**：
   - 在现有 5 语义挂点（`cg_crown_top`、`cg_eye_center`、`cg_grip_anchor`、`cg_blade_envelope`、`cg_scythe_contact`）基础上，建议新增 **4 个演出挂点**（均直挂 `cg_root` 或独立飞镰根）：
     - `cg_void_rift`：远方虚空裂隙世界中心与朝向；
     - `cg_flying_scythe_root`：飞镰自转中心；
     - `cg_flying_blade_root` 与 `cg_flying_blade_tip`：飞镰真实刃根与刃尖（供双层螺旋拖尾与刃尖安全区投影直接采样，避免 `FH-AGA-GRIP-03` 偏差）。
   - 在 `240t`（`scythe_catch`）实现飞镰隐藏与持握骨镰刀显形的同帧无缝切换，且两组刃尖误差 `≤ 0.05` 格。
2. **对接代码主程序 1 / 代码副程序 2**：
   - 服务端/剪辑事件轨新增命名事件：`void_rift_open`（`160t`）、`scythe_launch`（`188t`）、`scythe_catch`（`240t`）、`scythe_slam`（`290t`），沿用既有 `CinematicClient` 会话时钟与 `CinematicCueDispatcher` 消费机制。
   - 着色器扩展范围最小化：仅在 `royal_fracture.fsh` 增加 `forbidden_hex_CourtFlameMode >= 1.5` 的虚空裂隙分支，并在 `AgaitolosIntroLayers` 增加 `RIFT_STEPS=16` 预注册材质与飞镰渲染入口；不改 `royal_blade` / `royal_regalia` 既有战斗默认值。
   - 确认 S1 远景雾窗（`ViewportEvent.RenderFog`）在光影开启与关闭下的底图一致性，避免光影包内置雾吞掉 60 格王座。
3. **对接测试专员 / 副测试员（审阅通过并正式落地后）**：
   - 合并为单批次实机验：无光影 / Oculus 光影开启 / `forceVanillaRendering=true` 三态对照；重点抓帧校验 `t=30t`（王座无雾吞）、`t=176t`（裂隙无穿柱/无重绘）、`t=208t`（特写刃尖完整且无双镰误读）、`t=242t`（入掌环法向准确且不过曝）、`t=440t`（退出与跳过零残留）。

---

## 8. 技能应用回执与经验教训核对

- **实际读取并应用的技能与规则**：
  - `.codex/rules/umbralib-visual/RULE.mdc`：开工前先核查 `libs/UmbralLib` 与冻结补丁 `7711161`，明确全部复用既有公开 API、不新增库接口。
  - `.codex/rules/shader-compatibility/RULE.mdc`：全段方案按“光影后加载（`AFTER_LEVEL` 单次合批）”+ `ClientShaderCompatibility` + 故障回退原版安全路径设计，并注明光影色调映射亮度校准与实机待验边界。
  - `forbidden-hex-visuals/SKILL.md` 与 `references/render-shader.md`：按最小管线选型、离散预注册材质避免运行中篡改共享 uniform、保留像素轮廓不默认全屏模糊。
  - `.agents/skills/forbidden-hex-particle-system/SKILL.md`：采用“玩家读形 + 逐层去层对照”拆分虚空裂隙与旋镰残影，明确区分持续/爆发与预算硬上限。
- **经验教训防复发核对**：
  - `FH-AGA-GRIP-03`：明确飞镰拖尾与接握交接必须采样真实刃根/刃尖与掌心变换，严禁以中心点代替。
  - `FH-PARTICLE-LAYER-01`：限制旋镰残影 ≤ 3 层、去白热高光、拖尾 α ≤ 0.62，杜绝误读为多把镰刀。
  - `FH-AGA-RING-02`：长厅 45–60 格主形豁免 `detailScale` 距离截断，防远景主形意外消失。
  - `FH-L047`：本轮为纯设计方案与离线关键帧稿，未启动任何游戏、构建或 Java 进程，零侵入冻结包 `d6cb82a`。
- **已验证 / 未验证边界**：
  - **已验证（静态源码核对）**：冻结基线 `d6cb82a` 的 `royal_fracture/blade/regalia` 着色器源码、`AgaitolosIntroLayers`、`CinematicCueDispatcher`、`CinematicScreenSpace`、`AgaitolosBladeTrail` 及 `UmbralLib 0.4.1 (7711161)` 补丁接口均已逐文件核实。
  - **未验证（待审阅通过并正式实现后实机验收）**：真实王庭 45–60 格光影雾效表现、`royal_fracture` 虚空裂隙新分支 GLSL 编译、Oculus 光影下 `postCompositeGlowScale` 实拍亮度校准、以及 20fps 实机录屏刃尖裁切复核。
