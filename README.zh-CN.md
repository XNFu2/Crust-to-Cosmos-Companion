# Crust to Cosmos Companion

[English](README.md) | 简体中文

**本项目主要由 AI 完成。** [XNFu](https://github.com/XNFu2) 负责设计方向、需求、评审和反馈，[gao918929](https://github.com/gao918929) 提供 ChatGPT 6.3 Astra 使用额度支持。项目自有代码和素材采用 [MIT 许可证](LICENSE)，第三方依赖遵循各自的许可。

这是 [Crust to Cosmos](https://github.com/XNFu2/Crust-to-Cosmos) 的配套模组，面向 Minecraft 1.21.1 和 NeoForge 21.1.268。它提供沉浸工程多方块、两座独立深空设备、工艺配方、勘探和整合支持。完整进度依赖整合包的配方与任务。

## 当前构建

0.6.9 为燧石碎片添加获取提示 tooltip（不提及合成配方）：生存模式下每挖掉一块沙砾，有 25% 概率额外掉落 2 片燧石碎片。

0.6.8 为 11 条自定义 `crust_to_cosmos:ig_associated_vein` 放置特征新增独立 JEI 类别「伴生矿脉」。客户端目录直接读取 KubeJS 数据包的 `configured_feature`、`placed_feature` 与 `neoforge/biome_modifier` JSON；每页显示维度、高度范围（绝对 Y 或高度图偏移）、稀有度、矿脉形态/规模/半高/密度、母岩方块，以及每种矿石在同母岩下的权重与占比，母岩与矿石槽位均支持 JEI 查询。本版本同时包含 0.6.7 源码中最终定稿的燧石工具与碎片重绘贴图。

0.6.7 将五种燧石工具的耐久提高到与原版石制工具一致的 131 点。耐久降至 0 时工具不再损毁，会保留在物品栏中，但在修复前无法挖掘、攻击或执行工具动作；每片燧石碎片现在可修复 48 点耐久。五种工具贴图（剑、镐、斧、锹、锄）均按原版 Minecraft 工具模板逐像素重绘——沿用原版铁/石/钻石工具相同的轮廓、颈部衔接和木柄布局——并重着色为共享燧石色阶 `o/a/b/c/e`（统一近黑轮廓）及既有燧石工具木柄配色 `t/w/h/r`。燧石碎片贴图为不透明的 8×8 像素（49 像素）打制燧石块：最外圈统一使用同一种近黑 `o`，石体受光面 `b`、右下暗面 `a`；原版高光全部移除，仅在左上受光面加入一条四像素同色 `e` 斜向高光。

0.6.6 重绘燧石碎片、剑、镐、斧、锹和锄的物品贴图。运行 `python -B tools/flint_art.py` 可核对六张贴图及模型引用，添加 `--write` 可重新生成贴图。

0.6.5 在 Brandon's Core 3.2.1.309 读取多方块定义时，仅从本次输入副本中排除 immersiveengineering、immersivepetroleum 和 immersivetechnology 命名空间下含 pointsOfInterest 且无 keys 的对象。原始资源仍供 Immersive Convergence 读取。可选依赖精确锁定为 `[3.2.1.309]`。升级 Brandon's Core 时先复核上游是否已隔离两种格式，冲突已消失则移除该 Mixin、加载条件和版本锁，仍有冲突则重新核对方法签名和过滤范围后再锁定新版本。

0.6.4 新增燧石碎片、剑、斧、镐、锹、锄和保留物品组件的碎片修复配方。生存玩家采掘沙砾时有 25% 的概率额外获得 2 片碎片，五种工具各有 96 点耐久，每片可修复 24 点。工具的制作配方由整合包提供。旧版第三方模组的物品不会自动转换，升级前请备份存档并处理旧物品。

0.6.3 优化两机结构检查、运行和投影。放拆一格后只重新生成周围需要更新的模型，仍显示完整结构。控制器每刻核对红石开关，保留四个插槽的热换和旧布局识别。开发者可按[隔离性能对照](tools/multiblocks/README.md#第三阶段性能对照)复验。

0.6.2 重做第三阶段两机。电磁分离阵列的横梁连接两组磁极，等离子精炼塔以长观察窗、竖向支撑和后隔热板包围单个放电腔。仅新版主控在加工时绘制腔内光束，24 格起简化，36 格外或选择最少粒子时关闭。启用 Fusion 时，控制器、红石开关、仪表、固定接口、四个换件槽和装入的接口或升级件仅在成型后共用机壳的连续外框。散放和拆机后，功能块各自保留边框。功能图标直接绘在连接纹理上。各材料总量和槽位不变。0.6.0 和 0.6.1 完整结构仍可成型与拆回，混搭或未完成时按新图纸调整。

0.6.1 在客户端可用 [Fusion](https://github.com/SuperMartijn642/Fusion/tree/neoforge-1.21) 1.3.20 的连接纹理 API 连通机壳、承压框架、约束玻璃、铜绕组与绝缘环。投影也使用同一种方块模型。未装 Fusion 时仍显示普通方块。独立服务端不需要 Fusion。新版调整了铜柱和陶瓷带，保留旧版完整搭法。材料不能在两版图纸之间随意混搭。详见[生成和隔离验证](tools/multiblocks/README.md)。

0.6.0 将电磁分离阵列和等离子精炼塔改为逐格成型。两机维持原尺寸、基础材料清单和固定接口。控制器沿用成型机身 ID，其他格保留实际构件。原有五台沉浸工程设备的模板未变。下列依赖要求沿用 0.5.1。

0.5.1 移除了针对 Immersive Convergence b125 的拆解光照补丁。安装 IC 时需使用 2.0.0-b126-release 或更新版本，由 IC 自行处理 ScalableLux 下缺失的天空光照数据。升级包搭配 Immersive Technology 3.0.0-b1528-alpha 和新版任务书。保留 IC b125 的实例请继续使用配套 0.5.0。

0.5.0 包含 0.4.1 的观察进度修复，新增 `crust_to_cosmos:ig_associated_vein` 和关闭原版巨型铁铜矿脉的混入。安装此版本即会关闭这条生成路径。需搭配 Immersive Geology `0.9.1-b5526` 与同批补矿数据。升级前备份世界，在副本中成套验证。旧区块不会重生矿石。观察任务的改动只影响 CTC 的客户端显示和重发，不结算任务。

[整合包主线](https://github.com/XNFu2/Crust-to-Cosmos) 已包含对应的 16 份矿脉 JSON 和挖掘机脚本。将这些数据与配套 0.5.x 或本版本一起使用，勿与 0.4.x 混装。主世界新区块已观测到补充矿和 IG 原生矿，其他维度和长期资源平衡仍待游玩确认。

## 深空施工

电磁分离阵列占地 11×11、高 7 格，等离子精炼塔占地 9×9、高 15 格。

1. 手持控制器蹲下对空右击查看分层图纸。控制器位于正面第三层中央，放置时为下方两层留出空间。
2. 对已放置、尚未成型的控制器，空手或持装配工具按住 Shift 右击以切换投影。缺件按实际方块透视显示，最低未完工层加亮。手持可换件即可在空槽预览。红色提示障碍、错件或超限模块。
3. 用装配工具右击控制器正面，从背包补齐缺件。材料不足可以分批施工。已有障碍物需要手动清理。
4. 完工后空手右击正面成型。成型前请保持构件区域与相邻区块已加载。

第二层前、后各两个金色槽位共用。可先放高级工业机壳，或预装额外接口或模块。成型后，主手持替换件直接右击原位，换回机壳即可卸下。物品输入、物品输出、流体输入和能量输入可按需增设，外侧接线。四个槽位内每种模块最多 2 件。并行每件加 16 份，基础 64，最高 96。速度每件减少基础耗时的 15%，节能每件减少单份耗电的 10%。在制批次按开工时的用量、耗时和耗电结算。物品仓各 24 格，流体罐 96,000 mB，全机共享 1,048,576 FE/t 收电上限。

已成型的 0.5.1 机器按原模板读回，保留原接口并支持换件。拆解后或尚未成型时按新模板搭建。由旧版 0.2.0 升级时，请在存档副本中先排液、移出物品并按新版图纸重建。沉浸工程体系的五座多方块沿用工程师手册及其成型方式。

## 开发与构建

使用 JDK 21 和 Gradle 9.2.1。准备与 [整合包清单](https://github.com/XNFu2/Crust-to-Cosmos/blob/main/MODS.md) 匹配的依赖。文件名由 [build.gradle](build.gradle) 中的 `compileOnly` 和 `localRuntime` 指定，含 Fusion 1.3.20、Immersive Engineering、Immersive Geology、Immersive Petroleum、JEI、Jade、Xaero 地图与 FTB Library、FTB Teams、FTB Quests `2101.1.42`。构建时会从 Xaero 世界地图中提取对应版本的嵌套依赖。

把依赖放入项目根目录的 `libs/`，或将 `CTC_MODS_DIR` 指向已安装依赖的目录。也可直接指定路径。

```sh
gradle build "-Pctc.instanceModsDir=/path/to/minecraft/mods"
```

首次构建需要联网下载 Gradle 插件及 NeoForge 依赖。仓库不包含第三方 Wrapper，可用 `gradle wrapper --gradle-version 9.2.1 --distribution-type bin` 在本地生成。产物位于 `build/libs/crust_to_cosmos-0.6.9.jar`。构建不会改动游戏实例。安装时先退出游戏，备份旧文件，只保留一份启用的配套模组。

## 验证

源码检查使用 Python 3.11 或更新版本，依赖 nbtlib、NumPy 和 Pillow。

```sh
python -B tools/check_advanced.py
python -B tools/test_check_advanced.py
python -B tools/multiblocks/generate.py --check --refining-only --materials
python -B tools/generate_machine_panels.py --check --advanced-only
python -B tools/check_advanced.py --jar build/libs/crust_to_cosmos-0.6.9.jar
```

这些检查覆盖深空设备的源码约束与正式资源，不能验证游戏中的画面、帧率或其他模组的保护规则。进行强制重编译时可加 `--rerun-tasks`，请保留 `build/moddev/` 中的 IDE 运行配置。

## 贡献者

- [XNFu](https://github.com/XNFu2) 负责项目设计、需求、评审和反馈。
- [gao918929](https://github.com/gao918929) 提供 ChatGPT 6.3 Astra 使用额度支持。
