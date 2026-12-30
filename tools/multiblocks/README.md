# 多方块模型与验证

在配套模组根目录使用 PowerShell 7、JDK 21、Python 3.11+、Pillow、numpy、nbtlib。实际使用 Python 3.14 与 nbtlib 2.0.4。无需清理 Gradle 目录。下列脚本不会向模组资源目录复制其他模组的图集。

## 第三阶段的两机

`refining.py` 定义截面、塔背隔热板、固定件和普通方块模型，`refining_assets.py` 绘制 16×16 纹理和分帧动画。按整合包的 `notes/mc_texture_design_guide.md` 检查颜色、拼接、原版邻接、物品栏与等距图。两台设备的成型外观来自每格方块。0.6.1、0.6.0、0.5.1 及 0.2.0 模板只用于兼容，不能用新布局覆盖。

新版分离阵列的工作区是前后两对磁极之间的空隙，塔的螺旋位于两端喷嘴之间。修改截面时一并核对 `AdvancedSocket`、`refining_preview.py`、`ChamberField` 和主控的可见范围。只有 0.6.2 起新结构的主控保存 `fieldChamber`，旧 NBT 缺少此标记时关闭。停机与最少粒子不提交光带。按相机到腔心的距离，24 格以内每台最多 16 / 72 个四边形，减少粒子或 24 至 36 格以内最多 8 / 32 个，36 格起关闭。

`refining_connected.py` 绘制 21 张 Fusion Full 图集，供 22 个方块模型选用。每张 8×6 格，每格 16×16，47 种连接形态和 1 个填充格。零连接保留完整边框。控制器、仪表、接口和模块的图标与机壳底纹一同生成，覆盖 14 张功能图集，无需叠加渲染。玻璃整窗中心留空，两处角反光显示窗面。按纹理方向，从上边顺时针给四个边和从右上起的四个角编号。每个角的两个邻边都接通时才考虑该角。

`FusionPanels` 在客户端向 Fusion 注册 `crust_to_cosmos:machine_panel`，并启用模组内置资源包 `resourcepacks/ctc_connected`。散放及拆机后，各功能块独立显示，仅普通机壳彼此拼接。成型后，同一装配类型的外露面中，普通机壳、两个控制器、开关、仪表、固定接口、空槽、可换接口和升级件互连。控制器成型后由主控提供装配类型。玻璃、框架、绕组、绝缘环各自拼接同种材料。物品和发光芯保留独立模型。投影用 `SurfaceView` 提供虚拟邻格，预览的部件沿用成型贴图且只与相邻的投影拼接。实际已放置的方块保留自己的边缘，错误方块不参与连纹。0.6.3 起投影发生变化时只刷新改动位置和周围一格内的模型面。资源重载会清空投影模型缓存。独立服务端和无 Fusion 客户端无需加载这套资源。

```powershell
python -B tools/multiblocks/generate.py --refining-only --check --materials
python -B tools/multiblocks/refining_connected.py $vanillaJar
python -B tools/multiblocks/generate.py --refining-only --check --preview build/structure-review --vanilla $vanillaJar
python -B tools/multiblocks/preview_advanced_ui.py --layer 2 --output build/structure-review/guide.png
python -B tools/check_advanced.py
python -B tools/test_check_advanced.py
.\gradlew.bat runGameTestServer --offline --no-configuration-cache -I tools/isolated_gametest.gradle "-Pctc.advancedOnly=true"
```

将 `$vanillaJar` 设为本地 1.21.1 原版客户端 JAR 路径。离线图使用微软雅黑，存放在指定输出目录。生成器加 `--check` 不改源码资源，去掉才会写入。校验失败退出码非零。自研 GameTest 在 `build/gametests` 下创建独立临时世界。图像、状态提示、配方和接口能力的离线核对不能替代实际游戏画面或第三方设备验证。

### 第三阶段性能对照

JDK 21 和预缓存的 NeoForge 21.1.268 依赖，工作目录为配套工程。先设置 `CTC_MODS_DIR` 指向已有依赖。仅在授权的独立开发环境使用。每次启动都会新建 UUID 子目录，旧世界不会复用。下面的脚本从本地 Git 导出固定的 0.6.2 源码 `031eeb3` 到 `build/b62-*`，复制当前测试工具，不切换分支。导出和基准均不安装 JAR。

```powershell
python -X utf8 -B tools/multiblocks/perf_baseline.py --create
.\gradlew.bat runGameTestServer --offline --no-configuration-cache -I tools/isolated_gametest.gradle "-Pctc.advancedOnly=true" "-Pctc.perf=true"
.\gradlew.bat runClient --offline --no-configuration-cache -I tools/isolated_client.gradle "-Pctc.sodium=true" "-Pctc.profile=true"
```

在当前工程和导出的工程分别运行同样的两条 Gradle 命令。每次检查退出码，记录日志中的目录。普通 GameTest 回归去掉两个性能参数并使用原工程。性能模式仅注册两个 `ctc_perf` 空场地，用首刻结束时固定的随机种子控制测试网格原点，不改变玩家世界。每版服务端跑三轮，按新版、基线交替启动，使用各自的 Gradle 标准输出日志，或全部使用 `build/gametests/<UUID>/logs/latest.log`。每版客户端跑一轮，使用 `build/client-scenes/<UUID>/complete.txt`。对照工具检查两边采样参数、锚点、依赖与成功标记，缺行、重复项和不一致均非零退出。将下方示例路径替换为对应的实际路径。追加 `--csv` 可将原始分位数行输出到标准输出。`python -B tools/multiblocks/test_perf_report.py` 检验缺项、重复、错位和无效数据的拒绝逻辑。客户端另用 `scene_review.py` 校验 25 张 1440×900 截图，1×1 的最小化窗口截图不参与画面验收。

```powershell
python -X utf8 -B tools/multiblocks/perf_report.py --base-server b1.log b2.log b3.log --new-server n1.log n2.log n3.log --base-client baseline/complete.txt --new-client candidate/complete.txt
```

- 每机预热 48 轮，再测 81 轮。每轮旧版完整模板识别 4 次，辅助建造预检、玩家成型、模拟 15 条不命中后 1 条命中的单原料匹配、拆解各 1 次。每次拆解核对所有材料还原。成型包括其自身的完整预检，不与辅助工具的时间相加。
- 空闲、无外部信号加工、正面红石块供电且反转控制的加工，每轮各在同一服务端游戏刻调用 512 次。核对进度和能耗。分位数来自每轮单次调用均值，单线程分配按 ThreadMXBean 统计。结果排除首次编译结构方案、首次准备主控坐标、异步区块构建、外部物流及网络延迟，无法外推整服 MSPT。
- 客户端计量使用实际投影。控制器以外为空时预热 12 次，再测 42 次。静止、空手与速度模块交替、同一块围护玻璃放拆分别统计刷新与缺失模型重烘焙。世界写入在计时外。预热末两次对照逐格重烘焙的顶点、UV、精灵、方向、着色和剔除标志。含测试反射和缓存遍历，未测整帧和 GPU。
- 另在 0.6.3 客户端将 `"-Pctc.profile=true"` 换为 `"-Pctc.checkGuide=true"`，检查玻璃放拆重建上限、远格缓存、真实方块、遮挡、最低施工层与模块超限及恢复。可再加 `"-Pctc.noFusion=true"` 验证普通材质。计量和校验探针只在测试源集注册，不进入成品。

### 独立客户端画面回归

使用 JDK 21、NeoForge 21.1.268、预缓存的客户端资源和与 `build.gradle` 匹配的本地依赖。仅在获准运行独立客户端时启动，每次都在 `build/client-scenes/<UUID>` 新建游戏目录及超平坦世界。脚本拒绝非空目录和其他 Gradle 任务。IE 和 IG 只用于加载已有车间。连纹使用 Fusion 1.3.20。可选 Sodium 场景从同一依赖目录读取整合包的 0.8.15 文件，只复制到本次独立目录。Gradle 离线参数仅限制构建依赖解析。

```powershell
.\gradlew.bat runClient --offline --no-configuration-cache -I tools/isolated_client.gradle "-Pctc.sodium=true" "-Pctc.frames=true"
.\gradlew.bat runClient --offline --no-configuration-cache -I tools/isolated_client.gradle "-Pctc.sodium=true" "-Pctc.noFusion=true" "-Pctc.frames=true"
.\gradlew.bat runClient --offline --no-configuration-cache -I tools/isolated_client.gradle "-Pctc.noFusion=true" "-Pctc.frames=true"
python -B tools/multiblocks/scene_review.py $connectedScene $baseScene --control $controlScene --preview build/scene-review
```

各次运行结束后检查退出码和该目录下的 `complete.txt`、25 张 PNG、`logs/latest.log`。失败时查看 `failure.txt` 或 Gradle 日志。依次将三个场景的目录赋给 `$connectedScene`、`$controlScene` 和 `$baseScene`。最后一条不加 `--preview` 仅读取。`--control` 要求两组对照使用相同渲染器。整机和控制台对照图上排使用普通材质，下排使用连接纹理。窗口图左侧为普通材质，右侧为连接纹理。换装图上下分别是分离阵列和精炼塔。传入 `--previous <0.6.1 的连纹场景目录>` 后还会检查机位并生成上下两排的整机对照图。画面需要另行目视评估。

前六张是同机位的搭好未成型、空手右击成型、蹲下空手右击拆机。`lifecycle.webp` 左列阵列、右列塔，从上到下展示这三个状态。脚本对照主控方块身份，检查两座控制台拆解后 1112×430 区域的 RGB 与原图一致。

场景末尾的九张图由服务端驱动。仅测试源集加载两条长时配方。向固定接口送入一块粗铁和 600,000 FE，改动红石控制模式来暂停或恢复。在客户端确认同步的运行状态、控制模式及非零进度信号，再拍摄相同机位的运行、最少粒子、停机、换装和双机运行。通过方块交互在分离阵列换入物品输入和输出，在精炼塔换入流体和能量输入。脚本统计腔内相对停机图的亮度差异，排除普通灯带的小幅动画。高对比像素阈值仅适用此分辨率、机位与测试材质。

在 `runClient` 命令追加 `"-Pctc.frames=true"` 记录 `frames.csv`。固定双机机位和运行订单，1440×900、视距 6 区块、关闭垂直同步、上限 120 FPS。八轮以全部、最少、最少、全部、最少、全部、全部、最少的顺序切换粒子设置，每轮预热 1 秒、采样 3 秒。在渲染帧开始前和结束时用 `glFinish` 同步，只采集确实经过世界绘制的帧。脚本输出各组绘制耗时中位数与 P95。这包含整个场景和同步开销，不能分离特效的纯 GPU 时间或推算整包帧率。计时代码与这两条配方均不得进入正式 JAR。

`tools/client_scene` 只挂到本次客户端源集。SurfaceProbe 按 1.3.20 生成的子纹理编号比对 5 类材料 × 6 面 × 256 邻域，另测 4,219 组功能面邻接，覆盖可见性、遮挡、移除及装配边界。每座控制台在成型前和拆机后各检查 6 个正面和 1 个顶面，在首次成型、重新安装模块、换成对应端口时各检查 6 个正面和 3 个顶面。两机合计检查 82 个实际表面。Sodium 场景在精炼塔投影开启时重载资源并再测一次。升级 Fusion 后须复核 Full 图集顺序及子纹理命名。交付前用 `tools/check_advanced.py --jar <路径>` 核对类、内置资源和版本，禁止打入场景类。

## 沉浸工程五机与全量生成

```powershell
$instance = Read-Host '请输入用于检查模组资源的 Prism 实例根目录'
$mods = Join-Path $instance 'minecraft\mods'
$ie = '..\source_code\ImmersiveEngineering\immersiveengineering-1.21.1\src\main\resources\assets\immersiveengineering\textures\block'
python -B tools/multiblocks/generate.py --textures $ie --preview build/workshop
python -B tools/multiblocks/generate.py --textures $ie --check
python -B tools/generate_machine_panels.py
.\gradlew.bat build runGameTestServer
```

`workshop.py` 定义装配线、冲压机、加工罐和蓄电站，`plant.py` 定义选矿厂。模板坐标从后左下角起算，正面为 +Z，X 向右，Y 向上。每格 16 像素。修改布局后同步检查 Java 主方块、手册、碰撞、输入输出方向和测试点。旧存档应在更换 JAR 前排空并拆机。

`mesh.py` 同时生成模板和 JSON，裁掉内部接触面，独立处理透明窗。动件以整机为坐标系，静态面以所在格为坐标系。每面依次记录方向、起止 XYZ、运行时纹理路径与像素 UV。检查覆盖结构占位、固体重叠、接口完整性、仪表柜拼接、取样边界、透明度和已知误用的图集区域。不要使用 python -O 跳过断言。正交图用于快速看轮廓，动态指示灯、液位及端口实际状态看实机图。

## 实机回归

旧版批测、截图与场景工具已删除。使用 [MC Dev Bridge](https://github.com/XNFu2/MC-Dev-Bridge) 时，先核对测试实例、进程、实际版本、工具权限和存档目录，再按该版本的 SDK 操作。能从代码和数据确定的行为直接核对，需要实机确认的自研内容集中到整合后一次完成。

保留的验收目标包括空场地四向成型、交互与拆解、冲压空机进出料、构件与 GUI 核对，以及测试后的现场恢复。资源热加载不能代替 Java、结构、碰撞或端口变更后的冷启动验证。以下只列离线对照工具。

## IE 与扩展模组对照

```powershell
python -B tools/ie_reference/collect.py "$mods"
python -B tools/ie_reference/audit_ie.py "$mods\ImmersiveEngineering-1.21.1-12.4.2-194.jar"
python -B tools/ie_reference/audit_addons.py "$mods"
python -B tools/ie_reference/gallery.py
```

用浏览器打开 `build/ie-reference/index.html`。可按模组、机器、模型或材质筛选，点击纹理查看原图，固定对比图后用左右键切换。注册表实拍、程序生成结构、组合展示、仅有资源的条目分开记录。素材、逐面 UV、截图和图录只在本机 build 目录生成。保留 `screens` 可以重新生成页面。图集原始素材归相应模组作者所有。
