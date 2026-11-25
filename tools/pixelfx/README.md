# PixelFX 离线特效库

用户于2026-11-17确认纳入 Forbidden Hex 的特效制作工具链。它提供离线生成源码、可检索效果及导出素材；实际法术沿项目既有视觉库接入。

## 固定版本与目录

- 上游：<https://github.com/patch-gg/pixelfx>
- 版本：0.3.1，提交 `5294518ce7c72e48b6100a744596e0acf57f2826`。
- 本机入口：`E:/项目文件/工具/美术工作流/PixelFX/README.md`。
- 原件：`E:/项目文件/工具/美术工作流/PixelFX/upstream/pixelfx-5294518ce7c72e48b6100a744596e0acf57f2826`。
- 本地完整目录：`E:/项目文件/工具/美术工作流/PixelFX/catalog.json`，244项、21类。
- 项目登记：[pixelfx_offline_library.json](../data/pixelfx_offline_library.json)。它是开发期文件索引，不是新增MCP工具或游戏资源注册。
- 导出、检查与验收：`E:/项目文件/协作资料/ForbiddenHex/visual/2026-11-17_pixelfx调研/`。

源码已下载，原生PNG导出不需要npm安装。现有 `package-lock.json` 保留，未安装开发依赖或上游Claude插件。上游package.json为0.3.1，锁文件根包仍为0.1.0（lockfileVersion 3）；本轮如实保留，未来需要构建画廊时再单独核对依赖，不能把两者视为已一致。

## 查找和导出

先读取制作技能和 `forbidden-hex-visuals` 的本次相关参考。不要修改固定上游原件；定制时将所需源码及引用复制到本次授权任务的工作副本，保留来源。

在PowerShell中：

```powershell
$pixelFx = 'E:/项目文件/工具/美术工作流/PixelFX/upstream/pixelfx-5294518ce7c72e48b6100a744596e0acf57f2826'
$pixelNode = 'E:/项目文件/工具/运行时/node-v26.13.0/node.exe'

# 可按英文名字、ID、标签或描述查找。
& $pixelNode "$pixelFx/tools/list.mjs" beam

# 示例：输出目录应改为当前任务的新目录，先核不存在，避免覆盖。
$pixelOut = 'E:/项目文件/协作资料/ForbiddenHex/visual/当前任务/pixelfx/首次导出'
if (Test-Path -LiteralPath $pixelOut) { throw '输出目录已存在，请检查已有产物并选择新目录。' }
& $pixelNode "$pixelFx/tools/render.mjs" 'arcane/arcane-beam' --sheet --no-actor --max 6 --zoom 2 --out $pixelOut
if ($LASTEXITCODE -ne 0) { throw 'PixelFX导出失败，检查错误和实际产物。' }
```

必须显式传 `--out`；上游默认向源码目录的 `records/` 写文件。上游会覆盖同名导出，任务内也要先检查已有产物。PNG导出无须启动浏览器、游戏或FFmpeg；GIF/MP4是另行启用的FFmpeg路径，本轮未验证。

每个导出目录包含接触表 `contact.png`、透明网格图 `效果名.png`、Aseprite风格帧数据 `效果名.json`。接触表带预览背景，不能当透明素材入库。`--no-actor`去除预览演员；绘制在默认身体上的效果仍须检查是否包含替身形状或身体依赖。

## Minecraft适配合同

1. 按法术的事件、方向、世界/实体/杖尖锚点和真实阶段确定用途，不用上游固定动画反推伤害和判定。
2. 精灵图是网格排列，JSON包含矩形、原点、帧率和循环；Minecraft不直接加载Aseprite JSON。按目标粒子/材质入口切帧、重排和生成所需描述，检查UV与实际消费者。
3. 上游示例为30fps，单帧JSON时长取整可能产生累计误差；适配时以明确的帧率/事件时间确定采样，不把30fps直接当20tick。光束、护盾和刀光的结束由真实状态控制。
4. 内部color/light缓冲在默认PNG中已合成。游戏中的透明、发光、动态光照和光影效果需另行设计与验证。
5. 60格光束、围绕玩家的独立护盾、近战轨迹等用项目三维几何/状态；侧视整图不能代替多角度表现。先复用现有光束、环带、轨迹和预算，不新增运行mod。
6. 每个正式入库素材记录上游ID、提交、文件/输出哈希、修改、许可、锚点、尺寸、帧率/循环和验收范围。未确认素材不直接复制进 `src/main/resources`。

## 项目适配工具（2026-11-17）

新素材优先使用本目录 `export_sheet.mjs`，然后 `convert_sheet.py`。上游原版
`spriteSheet` 的透明底 `canvas.paste` 会将半透明 RGB 再乘一次 alpha；本项目
导出器直接复制 `renderFrames.clear` 的 RGBA，避免暗边。转换器保留输入像素，
不能识别或自动修复已经预乘的旧PNG。上文原生导出命令仍可用于观察上游工具，
旧烟测产物不因此成为已修正的正式素材。

```powershell
$pfTask = 'E:/项目文件/协作资料/ForbiddenHex/visual/法术系统整体重做/pixelfx_2026-11-17'
# 示例输出须尚不存在；其父目录须已存在。定制效果使用任务work副本。
& $pixelNode tools/pixelfx/export_sheet.mjs --source "$pfTask/work" --id forbidden_hex/ward-impact --out "$pfTask/another_export" --fps 20
python -B tools/pixelfx/convert_sheet.py --sheet "$pfTask/another_export/ward-impact.png" --metadata "$pfTask/another_export/ward-impact.json" --out "$pfTask/another_minecraft"
python -B -m unittest discover -s tools/pixelfx -p 'test_*.py' -v
```

只使用已审固定来源/获授权工作副本。两工具拒绝既有输出目录，不改源；无npm或Python
第三方包。支持非交错RGBA8 PNG和PixelFX未裁切/未旋转的均匀帧矩形；拒绝变速帧、
重复/越界矩形、异常尺寸、CRC及解压长度错误。转换保留每个源帧与原点，按fps的
有理数值映射到20TPS，生成竖图、`.png.mcmeta`与`conversion.json`。
整数毫秒duration只用于核对PixelFX的四舍五入值，不能累加代替fps。

**单次受击不能直接用`.mcmeta`起播。** Minecraft图集动画相位在所有使用者间共享，
并且循环；实例必须按服务端事件对应的年龄选择独立sprite/UV，到期删除。
30fps重采样可能跳过最后一个透明源帧，因此停止不能依赖恰好采到末帧。
这些输出是离线资源候选；粒子精灵拆分、注册、独立实例生命周期和游戏验收尚未接入。

当前代表稿与证据见上述任务目录的 `export_release/`、`minecraft_release/`、
`review_v3/preview.html`、`verification.json`及`交付与接入记录.md`。
96×96共15帧/20fps，源采样0—0.70秒；含透明终帧的离散播放占15tick=0.75秒。
独立看图通过本批离线复核，浏览器连续播放、游戏/多人/光影和用户审美仍待验。

## 许可

代码与特效采用MIT，商用/修改/分发按LICENSE保留版权和许可。NOTICE还说明Hugo Duprez与Hollow Crown来源；复用相关代码时同时保留适用来源声明。本地许可副本在 `E:/项目文件/工具/美术工作流/PixelFX/licenses/`。

`gallery/fonts/PatchPixel-Regular.woff2` 不包含在MIT许可内。本次完整上游快照保留它的原始声明，不把该字体纳入项目可复用素材或发布包。

## 本轮验证

244项模块均被上游工具成功读取。6项PNG+JSON导出成功：光束36帧、护盾72帧、刀光24帧、格挡31帧、暗影爆炸115帧、地刺103帧；解码、图集尺寸、帧矩形、正时长及透明/可见像素采样通过。导出后313个上游文件摘要零变化。

本轮实际看了光束和格挡各6帧接触表；不是完整动作/循环或全部素材美术验收。Minecraft适配、游戏/多人/光影/性能与用户审美确认另行验收。本任务仅登记与离线工具验证，未改游戏源码、资源和构建依赖，未启动游戏。
