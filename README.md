# Crust to Cosmos Companion

**本项目主要由 AI 完成。** XNFu 负责设计方向、需求、评审和游玩反馈。项目自有代码和素材采用 [MIT 许可证](LICENSE)，第三方依赖遵循各自的许可。

这是 [Crust to Cosmos](https://github.com/XNFu2/Crust-to-Cosmos) 的配套模组，面向 Minecraft 1.21.1 和 NeoForge 21.1.268。它提供沉浸工程多方块、两座独立深空设备、工艺配方、勘探和整合支持。完整进度依赖整合包的配方与任务。

## 当前构建

0.5.1 移除了针对 Immersive Convergence b125 的拆解光照补丁。安装 IC 时需使用 2.0.0-b126-release 或更新版本，由 IC 自行处理 ScalableLux 下缺失的天空光照数据。升级包搭配 Immersive Technology 3.0.0-b1528-alpha 和新版任务书。保留 IC b125 的实例请继续使用配套 0.5.0。

0.5.0 包含 0.4.1 的观察进度修复，新增 `crust_to_cosmos:ig_associated_vein` 和关闭原版巨型铁铜矿脉的混入。安装此版本即会关闭这条生成路径。需搭配 Immersive Geology `0.9.1-b5526` 与同批补矿数据。升级前备份世界，在副本中成套验证。旧区块不会重生矿石。观察任务的改动只影响 CTC 的客户端显示和重发，不结算任务。

[整合包主线](https://github.com/XNFu2/Crust-to-Cosmos) 已包含对应的 16 份矿脉 JSON 和挖掘机脚本。将这些数据与配套 0.5.x 一起使用，勿与 0.4.x 混装。主世界新区块已观测到补充矿和 IG 原生矿，其他维度和长期资源平衡仍待游玩确认。

## 深空施工

0.4.0 的投影与装配工具支持电磁分离阵列和等离子精炼塔。

1. 手持控制器蹲下对空右击查看分层图纸。控制器位于正面第三层中央，放置时为下方两层留出空间。
2. 对已放置、尚未成型的控制器，空手或持装配工具按住 Shift 右击以切换投影。先完成最低未完工层。检查红色标出的障碍和错件。
3. 用装配工具右击控制器正面，从背包补齐缺件。材料不足可以分批施工。已有障碍物需要手动清理。
4. 完工后空手右击正面成型。成型前请保持构件区域与相邻区块已加载。

由旧版 0.2.0 升级时，请在存档副本中先排液、移出物品并按新版图纸重建。沉浸工程体系的五座多方块沿用工程师手册及其成型方式。

## 开发与构建

使用 JDK 21 和 Gradle 9.2.1。准备与 [整合包清单](https://github.com/XNFu2/Crust-to-Cosmos/blob/main/MODS.md) 匹配的依赖。文件名由 [build.gradle](build.gradle) 中的 `compileOnly` 和 `localRuntime` 指定，含 Immersive Engineering、Immersive Geology、Immersive Petroleum、JEI、Jade、Xaero 地图与 FTB Library、FTB Teams、FTB Quests `2101.1.42`。构建时会从 Xaero 世界地图中提取对应版本的嵌套依赖。

把依赖放入项目根目录的 `libs/`，或将 `CTC_MODS_DIR` 指向已安装依赖的目录。也可直接指定路径。

```sh
gradle build "-Pctc.instanceModsDir=/path/to/minecraft/mods"
```

首次构建需要联网下载 Gradle 插件及 NeoForge 依赖。仓库不包含第三方 Wrapper，可用 `gradle wrapper --gradle-version 9.2.1 --distribution-type bin` 在本地生成。产物位于 `build/libs/crust_to_cosmos-0.5.1.jar`。构建不会改动游戏实例。安装时先退出游戏，备份旧文件，只保留一份启用的配套模组。

## 验证

源码检查使用 Python 3.11 或更新版本，依赖 nbtlib、NumPy 和 Pillow。

```sh
python -B tools/check_advanced.py
python -B tools/test_check_advanced.py
```

这两项检查覆盖深空设备的源码约束与正式资源，不能验证游戏中的画面、帧率或其他模组的保护规则。进行强制重编译时可加 `--rerun-tasks`，请保留 `build/moddev/` 中的 IDE 运行配置。
