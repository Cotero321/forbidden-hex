# 正式粒子与魔法贴图的可编辑副本

从 `src/main/resources/assets/forbidden_hex/textures/` 的正式 PNG 制作离线工作包，不改注册、游戏资源或 `mcmeta`。91 张是必须保留的基线，而不是总数上限。本包不是上游资产备份或分层美术原稿。

先按[全局粒子库准入规则](../../docs/visual-resources/particle-library.md)判断任务范围。只整理库或 Skill 时，不执行下列导出示例；素材出现在工作包里也不代表允许重绘或发行。

## 从项目根运行（Python 3.9+，无需安装包）

```powershell
$out = 'E:/项目文件/协作资料/ForbiddenHex/visual/全局粒子库_20261119/editable_sources_next' # 必须不存在；勿使用已有 v1
python -B -m unittest discover -s tools/particle_sources -v
python -B tools/particle_sources/export_sources.py export --out $out
python -B tools/particle_sources/export_sources.py verify --out $out
```

`export` 必须指向仓库外**不存在**的目录，先独占创建，再用 `xb` 写文件。已有空目录也拒绝；不会删除或“修复”别人的输出。失败时保留不完整目录供诊断，重跑须换新目录。`verify` 只读，与**当前**正式 PNG 和 NOTICE 逐件对照，不是校验任意年代或已编辑副本。使用 `-B` 防止在工具目录产生字节码。

## 新增素材与格式边界

- 递归收录 `particle/` 和 `magic/` 下的合法小写资源路径（含子目录、点和连字符）。按 `tools/data/particle_library.json` 中的旧槽与名字逐张要求 70+20 张 32×32 贴图和对应 NOTICE；添加其他同尺寸图也不能替代缺失的旧 ID。额外静态图不限制为方形；没有逐张来源映射时导出为 `unknown`，不继承邻图的作者或许可。
- 仅固定 ID `magic/rework/ward_impact.png` 必须是 96×1440，并按 15 个 96×96 帧预览。其他图即使也是 1:15 的竖条，也只占一个预览格，按整张比例最近邻缩放、居中留边。PNG 和 ORA 保留原尺寸与全部像素，缩放仅用于预览。
- 复用项目非交错 RGBA8 解码器：单边最多 16384 像素、总计最多 16777216 像素、文件最多 80000000 字节。RGB、索引色、APNG、带 `animation` 段的 `.png.mcmeta` 等未支持输入会报出纹理路径及原因，不会略过或只取首帧。
- 运行上面的 unittest 会在 `tools/particle_sources/` 的临时夹具导出并复核第 92 张（8×120、未知来源），检查工作层原字节、上下边与预览留白；结束后清理夹具，不向游戏文件和 v1 写入。

## 使用工作包

- 打开 `index.html` 按名称找图；`png/` 存放与正式资源字节相同的基准，`editable/` 提供同目录结构的 OpenRaster (`.ora`) 文档。把需要的 ORA 另存到自己的工作目录再编辑，可添加自己的层。每份只有一个可编辑像素层；该层与 `mergedimage.png` 都嵌入完整原 PNG，包括 alpha=0 的隐藏 RGB。不要从预览反推素材。
- `manifest.json` 按贴图资源路径提供不依赖排序的 `asset_id`（例如 `forbidden_hex:textures/magic/rework/ward_impact.png`，不是粒子注册 ID）、原 PNG 路径、打包路径、尺寸、PNG/ORA/解码 RGBA/alpha SHA-256、透明度计数。`provenance.notices` 的键指向顶层 `notices` 的原件路径、副本和文件 SHA-256；Iron‑Elden 的 `mapping_line` 是 NOTICE 的 1 起始行号，同一行可能有两个映射。
- Iron‑Elden 的 90 个映射取自 `META-INF/third_party_notices.txt`；仅两张 brewing PNG 有明确的导入提交。没有证据的提交或上游 PNG 摘要为 `null`，从未用正式 PNG 的 SHA 冒充上游 SHA；没有逐张映射时明确为 `unknown`，不按目录猜作者。NOTICE 记载了导入去色和两个 `an` 素材的边缘修正，工作包不撤销这些修改。
- 第 91 张按 `META-INF/licenses/pixelfx-usage.txt` 记为项目原创编排、PixelFX 离线工具生成；附同目录 MIT 与 NOTICE。版本/提交仅指工具，不是原 PNG 上游版本。`ReworkWardVisuals` 按每次命中的年龄选 UV 帧；不添加共享图集动画，不把 15 帧伪装成 15 个原绘图层。
- `preview/particle.png`、`preview/magic.png` 是检查底纹上的最近邻 3× 接触表；`preview/ward_frames.png` 是按行从左到右完整列出的 15 帧，原尺寸、无裁剪。`preview.first_cell` 从 0 开始，只用于定位，不是资产 ID。
- `verification.json` 是导出后从磁盘重读的结果；脚本复用 `tools/pixelfx/convert_sheet.py` 的有界 RGBA8 PNG 解码及编码。复核解码检查 CRC、各通道 SHA 和 alpha 计数，并比较全部工作层、合并图与正式 PNG 的字节。工作包不是 Forge 资源包。离线容器回读不等于编辑器保存重开、JAR 核验、实例播放实测或美术验收。
