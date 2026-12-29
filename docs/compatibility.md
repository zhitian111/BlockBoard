# 加载器与跨版本调研

## 首发目标

**GT New Horizons 2.8.4 使用 Minecraft 1.7.10 的 Minecraft Forge，开发基线锁定 Forge 10.13.4.1614。** 首版交付一份客户端 Mod，联机测试要求远端未安装 BlockBoard。下表区分发行信息、运行报告与开发配置。

| 证据 | 可确认的内容 |
| --- | --- |
| [GTNH 2.8.4 发布标签](https://github.com/GTNewHorizons/GT-New-Horizons-Modpack/releases/tag/2.8.4) 与 [CurseForge 文件 7446117](https://www.curseforge.com/minecraft/modpacks/gt-new-horizons/files/7446117) | 该发行文件明确列出 Minecraft 1.7.10、Forge |
| [2.8.4 Prism 用户报告 #23074](https://github.com/GTNewHorizons/GT-New-Horizons-Modpack/issues/23074) | 报告中的 FML 列表包含 Forge 10.13.4.1614。它是具体实例的日志，不能证明所有二次打包版本完全相同 |
| [GTNH 示例工程配置](https://github.com/GTNewHorizons/ExampleMod1.7.10/blob/master/gradle.properties) | minecraftVersion 与 forgeVersion 分别为 1.7.10、10.13.4.1614，作为开发起点 |
| [LWJGL3ify 说明](https://github.com/GTNewHorizons/lwjgl3ify/blob/master/README.MD) | Java 与图形运行环境可有不同组合。现代 Java 和 LWJGL 3 仍可运行 1.7.10，不能据此判断加载器 |

首发已核实本地 Prism 实例并完成隔离运行，见[验证记录](validation.md)。开发前从实际实例的启动日志抄录 MC、Forge、Java、LWJGL、Angelica、输入法相关 Mod 版本，记录系统、启动器和缩放比例。只保留必要版本信息。首选玩家正在使用的组合做验收。

## 哪些开源项目值得复用

评估时把三个问题拆开。构建插件负责编译、映射和打包，运行时库提供跨平台 API，版本预处理解决相近源码的差异。三者能互补，单独一个项目无法证明整条链路可用。

| 项目和一手材料 | 能复用什么 | 对 BlockBoard 的决策 |
| --- | --- | --- |
| [ExampleMod1.7.10](https://github.com/GTNewHorizons/ExampleMod1.7.10) 与 [RetroFuturaGradle](https://github.com/GTNewHorizons/RetroFuturaGradle) | GTNH 团队的示例工程、1.7.10 开发与重映射工具 | 首选旧版构建链。固定模板提交、Gradle Wrapper、插件和工具 JDK，去掉示例内容，验证打包后的 JAR |
| [UniLib 源码镜像](https://github.com/CDAGaming/UniLib-Mirror)、[Forge 1.7.10 实际制品](https://www.curseforge.com/minecraft/mc-mods/unilib/files/7145513)、[CraftPresence 用例](https://github.com/CDAGaming/CraftPresence-Mirror) | 跨版本客户端工具、UI 和渲染。已查到 UniLib 1.2.0 的 1.7.10 Forge 包及 ExtendedScreen 相关说明 | 最值得先验证的运行时库。检查屏幕、文本框、缩放和绘制封装。现有制品只能证明目标版本存在，不能证明兼容该整合包。若采用则明确额外客户端依赖与许可证 |
| [UniversalCraft 构建目标](https://github.com/SparkUniverse/UniversalCraft/blob/HEAD/settings.gradle.kts) | MC、LWJGL 和 GUI 的跨版本封装。查阅时列有 1.8.9 Forge、1.12.2 Forge 及多种现代组合 | 列表未见 1.7.10，暂不作为首版依赖。可借鉴其封装边界 |
| [MultiLoader-Template](https://github.com/jaredlll08/MultiLoader-Template) 与 [Architectury API](https://github.com/architectury/architectury-api) | 前者共享 common 源码并分平台构建，后者抽象不同加载器的事件与调用 | 现代版本优先参考模板。仅当目标版本确有发布且多处重复事件逻辑可以消除时引入 API |
| [Unimined](https://github.com/unimined/Unimined) | 多加载器的 Gradle 构建、映射和运行配置 | 如果独立构建链维护成本显著，另开实验验证指定版本的旧 Forge 和现代目标。先保证现有构建能回退 |
| [Stonecutter](https://github.com/stonecutter-versioning/stonecutter) 与 [ReplayMod 构建脚本](https://github.com/ReplayMod/ReplayMod/blob/stable/root.gradle.kts) | 前者管理多版本源码，后者展示版本映射和条件构建思路。ReplayMod 脚本明确记录更新 Gradle 时停止构建 1.7.10 | 两个相近 MC 版本重复代码明显时再试预处理。保留旧源码不代表仍能构建发布 |

## 首次实验与采用条件

1. 从模板构建最小 Forge 客户端，注册快捷键、客户端指令和空屏。对照组直接用 GuiScreen。进无此 Mod 的服务器，确认握手成功，指令没有发到服务器。
2. 实验组加 UniLib，复做同一个可滚动任务列表、中文输入框、缩略图与按钮。登记实际使用的类、依赖体积、映射和许可证，检查安装是否要求玩家手动加库。不要把整个前置打进自己的 JAR。
3. 两组用相同实例测窗口缩放、中文输入法候选与粘贴、截图取帧、带 Angelica 的世界标记、退出世界再进入。保存构建命令、结果和复现步骤。若只支持粘贴，记录为输入法未通过。
4. UniLib 确有减少界面代码、无冲突且可重复构建时，在适配层内启用。否则先发原生 GuiScreen 版。两条路径都保留项目自己的截图和导航接口，按实测结果决定底层实现。
5. 依赖锁定时记录源码提交、制品坐标、校验值及再分发条件。在第二个目标上编译并跑过同样界面之前，不宣称 UI 已跨版本复用。

## 迁移路线

第一步只发布 `forge-1.7.10`。先用另一个普通 Forge 1.7.10 实例检查是否意外依赖 GTNH。第二步按下一款整合包选择目标，例如 Fabric 1.20.1，验证跨 MC 版本。第三步在相同 MC 版本上加另一个加载器，单独衡量加载器差异。示例版本不是发布承诺。

每个平台独立出包，复用相同协议、任务查询、授权轮询、缓存和导航计算。旧版适配器可以独立运行 Gradle 构建，消费同一份 Java 8 兼容核心库。只有屏幕、输入、命令、游戏对象和渲染接触 MC 类。换平台不迁移服务端数据。发布页按实际通过测试的 MC、加载器、JDK 和前置列出安装组合。
