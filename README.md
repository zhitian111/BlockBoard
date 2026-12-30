# BlockBoard

Self-hosted multiplayer task board for Minecraft with a web dashboard, in-game screenshots and waypoint navigation. Built for GTNH 2.8.4 on Forge 1.7.10.

给 Minecraft 多人存档使用的共享任务池。玩家对准需要修的机器，按快捷键写一句话，队友就能在网页或游戏里查看截图、认领任务，再从游戏里导航到现场。

**[BlockBoard 0.3.0](https://github.com/zhitian111/BlockBoard/releases/tag/v0.3.0)** 支持游戏内实时任务动态、带称号的聊天通知和上线简报。网页「贡献 → 动态」可回看工作区操作。 Rust 服务内嵌 Vue 网页，数据和截图存入 SQLite。已提供客户端 Mod，目标环境为 GT New Horizons 2.8.4，Minecraft 1.7.10，Forge 10.13.4.1614。Minecraft 服务器无需安装 BlockBoard。

| 文档 | 适合解决的问题 |
| --- | --- |
| [安装、登录与维护](docs/running.md) | 从零构建、绑定游戏、邀请玩家、更新与备份 |
| [贡献与成就包](docs/achievements.md) | 游戏操作、AI 批量生成、JSON 导入、统计与称号规则 |
| [施工方案](docs/implementation.md) | 先做什么、代码怎么拆、每一步如何验收和发布 |
| [产品与数据规则](docs/domain.md) | 谁能修改任务、如何记功、多标签怎样展示、如何导航 |
| [接口与存储](docs/protocol.md) | Web、Mod 与后端如何交换数据，怎样处理并发、授权和截图 |
| [加载器与跨版本调研](docs/compatibility.md) | 2.8.4 的版本依据、可复用的开源项目、实机验证清单 |

## 快速使用

1. 管理员部署一个实例，创建工作区 `gtnh`，邀请成员。
2. 浏览器打开 `https://board.example.com/w/gtnh`。在对应存档中执行客户端指令 `/bb bind https://board.example.com/w/gtnh`，通过浏览器授权。
3. 用可改键的快捷键打开任务池或快速记录现场。成员独占认领，谁完成就记给谁。
4. 在绑定的世界中自动接收任务动态。用 `/bb report` 回看离线简报，`/bb history` 查看近期记录，`/bb chat off` 关闭本地实时播报。

服务端构建顺序为先执行 `(cd web && npm ci && npm run build)`，再执行 `(cd server && cargo +stable build --release --locked)`。Mod 使用 `mod/forge-1.7.10/build.sh`，生成 `mod/forge-1.7.10/build/BlockBoard-1.7.10.jar`。

[实测记录与限制](docs/validation.md)列出了目前覆盖的游戏与浏览器环境。未验证的组合请先用副本测试。

## 开发约定

按施工方案的阶段推进。每个可独立验证的改动完成后运行相关检查，检查暂存差异，使用 `docs:`、`feat:`、`fix:`、`test:` 等前缀提交到本地 Git。影响两端的改动同步更新接口样例与验收用例。运行数据、截图、授权凭据和整合包文件不入库。

## 许可证

BlockBoard 的原创代码和文档采用 [MIT 许可证](LICENSE)。Minecraft、Forge、GTNH 及其他第三方依赖各自遵循原有许可。仓库不分发游戏文件或整合包。
