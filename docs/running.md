# 运行与维护 BlockBoard 0.3

## 玩家

1. 每个人在自己的客户端安装 `BlockBoard-1.7.10.jar`，放在 Prism 实例的 `.minecraft/mods` 下并重启游戏。Minecraft 服务端不用改动。首发目标是 GTNH 2.8.4 的 Java 17–25 版，实测环境为 Java 21。
2. 管理员在网页的「工作区设置」生成单次邀请链接，私下交给队友。链接有效期一天。队友用自己的用户名注册，已有账号则登录后接受邀请。只分享工作区地址不会自动加入。
3. 进入目标存档后执行 `/bb bind https://board.example.com/w/gtnh`。自签名部署在空格后附加从管理员处核对过的 SHA-256 证书指纹，支持十六进制及更短的无填充 Base64URL。旧版聊天长度有限，推荐后者。
4. 客户端将授权页链接复制到剪贴板。在浏览器打开，登录后核对工作区与游戏内短码，确认授权。也可以在网页「工作区设置 → 输入授权码」手动绑定。短码五分钟有效，游戏大约每五秒查询一次。每位成员使用自己的账号。
5. K 打开任务池，Shift + K 快建。也可在按键设置中单独绑定快速记录。第一行是标题，第二行是描述。勾选标签后回车提交。截图可能含 HUD、聊天、小地图及坐标，提交前可去图、移除位置或重新拍摄。Esc 取消。
6. 点击任务行打开详情。点击图片放大，点击描述复制全文。目标导航优先指向准星命中的方块，现场导航指向提出人原位置。顶部提示方向与高差，异维度显示维度号。按 K 后可停止导航。
7. 点「认领」后只有本人可以完成。未认领时直接完成会记在自己名下。重新打开后重新认领，旧贡献保留。游戏内标签管理点名称修改，在输入框填 #RRGGBB 后点「颜色」保存。网页支持多标签筛选与折叠分组。

| 客户端命令 | 用途 |
| --- | --- |
| `/bb` 或 `/bb open` | 打开面板 |
| `/bb add 标题` | 快速添加纯文字任务 |
| `/bb status` | 查看链接与当前用户 |
| `/bb chat`、`/bb chat off`、`/bb chat on` | 查看、关闭或开启当前世界的实时聊天播报，设置保存在本地 |
| `/bb report` | 重看本次进入世界的离线简报 |
| `/bb report 1` | 本次离线区间的详细记录，页码从 1 开始，每页 8 条 |
| `/bb history 1` | 全部近期任务动态，省略页码时看第一页 |
| `/bb login` | 重新授权 |
| `/bb logout` | 清除本地授权，保留链接 |
| `/bb unbind` | 清除当前世界绑定 |

设备授权有效期 30 天。配置在实例的 `config/blockboard.properties`，按服务器地址或单人存档隔离。0.1.1 起，Windows NTFS 使用仅文件所有者可访问的 ACL，Linux 使用 0600 权限。若实例目录不支持这两种权限，尝试在用户主目录的 `.blockboard` 下按实例分别保存。配置内含设备令牌，请勿分享。分享实例前排除此文件及游戏日志。失去设备或离线登出后，从网页首页撤销本账号全部游戏授权。

## 0.3 的任务动态和离线简报

管理员先备份数据库、旧程序，再替换服务端并重启。玩家退出游戏后用 [0.3.0 客户端](https://github.com/zhitian111/BlockBoard/releases/tag/v0.3.0) 替换原 JAR，保留配置，仍有效的绑定会沿用。网页刷新后可在「贡献 → 动态」查看任务操作。仅安装旧客户端时，原有任务功能仍可用。

* 进入已授权的世界后自动连接，无需打开 K 面板。网页和游戏提交的任务操作都会记录操作人当时佩戴的称号。发布、认领、放弃、解除、完成、重开和删除等消息只显示在本地聊天栏，不会向 Minecraft 公共频道发言。普通编辑只在历史和汇总中显示。一次收到超过 6 条变化时合并为摘要。
* 第一次进入时从当前进度开始。之后有变化才自动展示离线简报，包含时间段、人数、操作分类、队友帮你完成的轮次和最近三条记录。简报时间使用客户端本地时区。实时静音仍同步进度并保留上线简报。
* 正常离开时客户端异步上报。游戏崩溃、网络中断或未能及时上报时，服务端从最近确认的记录续传。最后一批显示后若来不及确认，重连时可能重现。动态按工作区和 BlockBoard 账号共享阅读进度，请勿多人共用账号。网页浏览不会改动游戏进度。
* 服务端从升级后开始记录，旧任务仍保留原有完工档案。删除任务会清除操作历史内的标题。历史不会自动过期。

## 升级至 0.2.0

管理员先按下文备份数据库和旧程序，再替换服务端可执行文件并重启。首次启动会补齐历史完工档案。旧版客户端仍能管理任务。玩家退出游戏，用 [0.2.0 JAR](https://github.com/zhitian111/BlockBoard/releases/tag/v0.2.0) 替换原来的 BlockBoard JAR，只留一份，保留实例配置。有效授权会自动沿用。[贡献页和成就包使用方法](achievements.md)。

## 旧版本说明 · 从 0.1.0 升级客户端至 0.1.1

退出游戏，在原实例 mods 目录用 [0.1.1 JAR](https://github.com/zhitian111/BlockBoard/releases/tag/v0.1.1) 替换旧包，勿同时保留两份。后端无需升级。Windows 旧版只保存了地址和证书指纹，首次进入原服务器后输入 `/bb login` 并确认一次授权。重启后按 K 即可。此前从未绑定过、删除过配置或切换了新实例时才需要 `/bb bind`。同一主机名忽略大小写和默认端口 25565，非默认端口独立保存。

## 构建

从仓库根目录执行。需要 Node.js、npm、Rust stable、C 编译器、Bash、JDK、curl、unzip 和 sha256sum。先生成网页，再构建嵌入网页资源的 Rust 服务。

```sh
(cd web && npm ci && npm run build)
(cd server && cargo +stable build --release --locked)
mod/forge-1.7.10/build.sh
mod/core/test.sh --live
python3 server/tests/workflow.py
(cd web && node tests/smoke.mjs)
```

浏览器测试默认使用 /usr/bin/chromium，可通过 CHROME 指定可执行文件。使用本地 18798 端口及临时数据库。后端测试随机选择回环端口。测试不依赖线上账号。

Mod 脚本默认读取 ~/.local/share/PrismLauncher，设置 PRISM_HOME 可以更改。JDK_HOME 默认 /usr/lib/jvm/java-11-openjdk。先用 Prism 安装并运行一次对应 GTNH 2.8.4。脚本使用本地 1.7.10 客户端、Forge 1614、ASM 9.3、Gson 2.10.1、LWJGL 3.3.3。首次联网获取 MCP SRG 映射并校验 SHA-256。仅编译接口在 build/api.jar，不能分发。唯一客户端制品是 build/BlockBoard-1.7.10.jar。Java 核心使用 HTTP、Gson 和 TLS，不依赖 MC 类。当前仅有一个渲染适配器。

## 本地启动

```sh
mkdir -p data/local
cd data/local
umask 077
read -rs BB_PASSWORD
printf '%s\n' "$BB_PASSWORD" | ../../server/target/release/blockboard admin
unset BB_PASSWORD
../../server/target/release/blockboard
```

首次添加管理员时交互输入至少十位的密码。已有数据库重启直接运行最后一行。访问 http://127.0.0.1:10086，在首页创建工作区。默认数据库是工作目录下的 board.sqlite。非回环监听需要配置 BB_CERT 和 BB_KEY。开发时可以单独运行网页开发服务器。

## Debian 部署

在受控目录准备编译好的 blockboard、初始化完成的 board.sqlite（停服后确认 WAL 数据已合并）、deploy/blockboard.service 和 deploy/install.sh。首次安装以 root 运行 `sh install.sh 公网IPv4`。脚本创建专用服务账号，发现已有目录时退出。程序安装在 /opt/blockboard，状态存放于 /var/lib/blockboard，证书和私钥放在 /etc/blockboard。服务监听 10086，外部访问用 NAT 公网端口。

自签名证书需先通过可信渠道核对指纹，浏览器可能提示不受信任。不要关闭全局证书校验。正式域名可换成受信任的证书链与对应私钥。自签名证书有效期 365 天，换证后通知成员新指纹并重新绑定。不要把私钥发给客户端。

```sh
systemctl status blockboard
journalctl -u blockboard -n 50
openssl x509 -in /etc/blockboard/server.crt -noout -fingerprint -sha256 -enddate
openssl x509 -in /etc/blockboard/server.crt -outform der | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '='
```

执行 `python3 deploy/backup.py /受保护目录/board-日期.sqlite` 创建一致的备份，脚本拒绝覆盖同名文件，并执行完整性与外键检查。主库含图片、成员、登录会话和贡献记录，备份应限制读取。另备份证书和服务配置。恢复前停服务，使用空目录恢复完整一致的快照，恢复属主与 0600 权限，避免混入旧的 WAL 文件。核对数据库完整性并验证图片与任务。升级前保存旧二进制和快照，替换后重启验证。当前版本没有自动备份和自动续证。
