# 接口与存储设计

本文是首版契约草案。开工时先以 OpenAPI 和共享样例固定字段，Web 与 Mod 共用同一语义。采用 HTTPS、UTF-8 JSON、UTC RFC 3339 时间。ID 对外为不透明字符串。业务字段用 snake_case，路径前缀为 `/api/v1`。

## 从工作区链接到登录

1. 管理员首次从后端本地命令建立站点账号，在控制台新建工作区。设置固定、全站唯一的 slug，例如 `gtnh`。可将现有用户加入或发放限时单次邀请，新成员在浏览器接受。工作区 URL 可以长期分享，不能单凭地址读取数据。
2. `/bb bind https://board.example.com/w/gtnh` 在客户端本地解析。首版约定服务部署在域名根，拒绝 URL 内嵌凭据、查询参数、片段和非预期路径。域名和工作区先显示给用户确认。禁止授权凭据随重定向转发到其它站点。
3. Mod 调用 `POST /device/authorize` 提交 slug，获取 device_code、user_code、verification_uri、expires_in、interval。打开本站验证页或显示可手输地址与短码。设备长码不进浏览器地址和聊天栏。
4. 浏览器登录、核对短码与工作区、确认授权。后端校验成员身份。Mod 按 interval 轮询 `POST /device/token`，处理待确认、降频、拒绝、过期和一次性兑换。流程参照 [RFC 8628](https://www.rfc-editor.org/rfc/rfc8628)。
5. 签发仅限该用户和该区的可撤销设备凭据。Web 使用安全会话 Cookie，变更请求校验 CSRF。Mod 凭据使用系统密钥存储，无法安全持久化时允许仅保留本次会话。绑定配置不存明文密码。每次请求检查成员资格，撤权后清缓存并停止请求。
6. 本地按规范化服务器地址或单人存档标识保存工作区链接、稳定 ID、凭据引用。绑定成功后才替换旧配置。换服时取消旧请求，丢弃迟到响应。未绑定显示入口，断网不切到其他工作区。登出撤销当前设备授权，解绑还清除本地映射。

## 路由清单

下表 `W` 表示 `/workspaces/{workspace_id}`，`T` 表示 `W/tasks/{task_id}`。所有资源用工作区和对象 ID 联合定位。服务端从身份确定行为人，不接受客户端指定记功对象。

| 接口 | 语义 |
| --- | --- |
| POST /session，DELETE /session，GET /me | 网页登录、退出、当前用户与可用工作区 |
| POST /workspaces，GET /workspaces/by-slug/{slug} | 创建、登录后解析工作区 |
| GET / PATCH / DELETE W | 获取、修改、停用工作区，停用需二次确认 |
| GET W/members，POST W/invites，POST /invites/accept | 列成员、邀请、接受邀请 |
| POST W/members，PATCH / DELETE W/members/{id} | 添加已有账号、变更角色、移除成员 |
| GET / POST W/labels，PATCH / DELETE W/labels/{id} | 标签管理，含置顶 |
| PUT W/labels/order | 提交完整有序 ID 列表与标签版本，拒绝缺失、跨区和重复项 |
| GET / POST W/tasks，GET / PATCH / DELETE T | 任务列表、新建、详情、编辑、软删除 |
| POST T/claim、T/unclaim、T/release | 本人认领、本人放弃、管理员解除认领 |
| POST T/complete、T/reopen | 完成或重新打开。直接完成时服务端原子认领 |
| POST W/images，GET W/images/{id} | 上传临时图片、读取授权图片。缩略图使用 size=thumb |
| GET W/completions | 按成员、时间查询完成明细与次数 |
| GET /devices，DELETE /devices/{id} | 查看和撤销本人授权设备 |

创建纯文本任务的最小正文为 `{"title":"检查旧化工区供电"}`。以下为可选字段齐全的请求。

```json
{
  "title": "升级能源仓",
  "description": "看一下后面的供电线路",
  "claim_self": false,
  "label_ids": ["power", "capacity"],
  "pinned": false,
  "context": {
    "minecraft_version": "1.7.10",
    "dimension": {"id": "0", "name": "Overworld"},
    "player": {
      "position": {"x": 128.35, "y": 65.0, "z": -320.76},
      "rotation": {"yaw": 135.2, "pitch": 12.5},
      "pose": "standing"
    },
    "target": {
      "position": {"x": 125, "y": 66, "z": -324},
      "block_id": "gregtech:gt.blockmachines"
    }
  },
  "screenshot_id": "img_85"
}
```

创建返回 201 和任务详情。详情包含领域字段及推导的 status，省略 claim_self。PATCH 仅接受 title、description、label_ids、pinned、context、screenshot_id。缺省保留，可选项显式 null 清空，标签传空数组清空。拒绝非有限坐标和不完整的玩家位置。

## 一致性和同步

- 写请求附客户端生成的 Idempotency-Key。同一用户同一路径同一键重试返回原结果，正文变化拒绝。修改已有任务携带 If-Match 版本。客户端遇到冲突保留草稿并展示最新负责人，禁止静默覆盖。
- 认领用条件更新，同一条 SQL 限定工作区、任务 ID、未删除、未完成、无人认领与版本，成功时递增版本。受影响行数必须为一。两人抢领只有一人成功。
- 完成在同一事务中检查轮次、本人认领或无人认领，写入负责人、完成时间与完成记录。历史表唯一键为任务与轮次。重开加轮次，历史只读。放弃、强制释放、移除成员也递增受影响任务版本。
- 各端打开立即拉取未完成任务摘要与标签，前台默认每 5 秒通过 ETag 条件刷新，无变化返回 304。列表只传图片引用与定位摘要，大图按需加载。活动任务首版按区获取完整轻量摘要，确保全量分组排序。完成历史按完成时间和 ID 游标分页。
- 关闭面板后停止列表轮询，有导航时低频同步单项。写成功立即更新，断网指数退避，标识数据过期。网络恢复先重读状态。未获服务端确认不得显示认领或完成成功。
- 统一错误示例 `{"code":"already_claimed","message":"任务已被认领"}`。401 重新授权，403 权限不足，404 资源不存在或不在可见区，409 业务冲突，412 版本过期，413 图片过大，422 内容不合法，429 按提示退避。

## SQLite 与图片

| 表 | 关键约束或索引 |
| --- | --- |
| users、workspaces、memberships | 账号和 slug 分别唯一，成员复合主键为工作区与用户 |
| invites、sessions、device_grants | 生命周期含到期、使用和撤销，敏感令牌仅保存摘要 |
| tasks | 单负责人外键，完成时间存在时负责人非空。索引覆盖工作区、活动状态、创建时间与负责人 |
| labels、task_labels | 标签名区内唯一。关联表用带 workspace_id 的复合外键排除跨区关联 |
| completions | 任务与轮次唯一，含工作区、完成者、完成时间。索引覆盖工作区、用户与时间 |
| images | 工作区、上传者、存储键、尺寸、大小、类型、创建时间、引用状态 |
| mutation_keys | 用户、区、请求与幂等键关联操作结果，限期清理 |

每连接开启外键。写事务保持短小，编码和网络放在事务外。标签删除时清关联、使受影响的缓存失效。图片先预览，再按需上传，创建任务时校验临时图归属并绑定。图片位于静态站点目录外，以随机存储键访问。参考 [OWASP 上传指南](https://cheatsheetseries.owasp.org/cheatsheets/File_Upload_Cheat_Sheet.html)，仅接收 JPEG/PNG，限大小、像素与并发，解码重编码后生成缩略图，删除元数据。建议单图上限 5 MiB、解码上限 1600 万像素、临时图 24 小时到期。替换后确认无引用再回收。

建议客户端长边 1600 像素，截图失败可改为仅文字或文字加位置，上传失败保留草稿。预览前禁止自动上传，用户可检查聊天和其他 HUD 内容。单张现场图独立于位置，方便保留其中一个。
