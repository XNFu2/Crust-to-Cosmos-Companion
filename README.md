# Crust to Cosmos Companion

**本项目主要由 AI 完成。** XNFu 负责设计方向、需求、评审和游玩反馈。项目自有代码和素材采用 [MIT 许可证](LICENSE)，第三方依赖遵循各自的许可。

这是 [Crust to Cosmos](https://github.com/XNFu2/Crust-to-Cosmos) 的配套模组，面向 Minecraft 1.21.1 和 NeoForge 21.1.268。它提供沉浸工程多方块、两座独立深空设备、工艺配方、勘探和整合支持。完整进度依赖整合包的配方与任务。

## 当前构建

0.5.0 候选包含 0.4.1 的观察进度修复，新增 `crust_to_cosmos:ig_associated_vein` 和关闭原版巨型铁铜矿脉的混入。安装此候选即会关闭这条生成路径。需搭配 Immersive Geology `0.9.1-b5526` 与同批补矿数据。升级前备份世界，在副本中成套验证。旧区块不会重生矿石。观察任务的改动只影响 CTC 的客户端显示和重发，不结算任务。

在整合包仓库根目录运行 `python -B tools/ig_veins.py --stage` 和 `python -B tools/ig_excavator.py --stage`，将 `outputs/0.5.0/overlay/minecraft/` 中的 17 份配置和脚本与 0.5.0 同步用于测试副本。不要把这批数据混入 0.4.x 实例。候选已通过构建和离线检查，实际落矿仍待验证。当前整合包主线依赖 [0.4.0 源码](https://github.com/XNFu2/Crust-to-Cosmos-Companion/tree/7851332c3cdcc74ded328db3073000f34e90e4d4)。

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

首次构建需要联网下载 Gradle 插件及 NeoForge 依赖。仓库不包含第三方 Wrapper，可用 `gradle wrapper --gradle-version 9.2.1 --distribution-type bin` 在本地生成。产物位于 `build/libs/crust_to_cosmos-0.5.0.jar`。构建不会改动游戏实例。安装时先退出游戏，备份旧文件，只保留一份启用的配套模组。

## 验证

源码检查使用 Python 3.11 或更新版本，依赖 nbtlib、NumPy 和 Pillow。

```sh
python -B tools/check_advanced.py
python -B tools/test_check_advanced.py
```

这两项检查覆盖深空设备的源码约束与正式资源，不能验证游戏中的画面、帧率或其他模组的保护规则。进行强制重编译时可加 `--rerun-tasks`，请保留 `build/moddev/` 中的 IDE 运行配置。
