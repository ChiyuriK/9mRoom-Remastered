# Sync Key 与屏幕使用时间扩展协议（Phase 0 + Phase 1）

本文档定义 `9mRoom` 扩展的**跨设备个人同步空间（Sync Key）**与**屏幕使用时间统计**跨端契约，同时为 Phase 2（CTDP / RSIP 与自动化国策）预留通用同步通道。

## 1. 设计原则

- **游客向后兼容**：不配置 Sync Key 时，所有房间功能、本地屏幕时间统计完全可用，不影响原有免登录体验。
- **零注册、强隐私**：Sync Key 为服务端生成的 192-bit 高熵密钥（格式 `9mr_<32位hex>`）；服务端数据库**仅保存其 SHA-256 哈希（`space_id`）**，不存明文密钥。
- **明细留本机、摘要可同步**：逐段使用时间轴、窗口标题、原始进程名/包名仅保存在本机；同步到服务端的仅限归一化后的每日分类时长与 Top 应用汇总。
- **按设备分片免冲突**：屏幕时间每日摘要按 `(space_id, device_id, date)` 独立存储，Windows 与 Android 并发上报互不覆盖。

---

## 2. 鉴权方式

所有 `/api/sync/*` 接口（创建空间除外）通过请求头传递密钥：

```http
X-Sync-Key: 9mr_<32位小写十六进制>
```

服务端校验流程：
1. 去除首尾空白并校验前缀与长度（总长 20–128 字符）。
2. 计算 `space_id = sha256(syncKey)`（小写十六进制）。
3. 查询 `sync_spaces` 表；不存在则返回 `401 Unauthorized`（`{ "error": "invalid_sync_key" }`）。

---

## 3. HTTP 接口契约

### 3.1 创建个人同步空间

`POST /api/sync/spaces`

请求体可选：

```json
{
  "deviceId": "client-id-string",
  "deviceType": "windows",
  "deviceName": "My-PC"
}
```

响应 `200 OK`：

```json
{
  "syncKey": "9mr_a1b2c3d4e5f6...",
  "createdAt": "2026-12-15T07:00:00.0000000+00:00"
}
```

### 3.2 校验 / 查看同步空间概况

`GET /api/sync/spaces/me`（需 `X-Sync-Key`）

响应 `200 OK`：

```json
{
  "valid": true,
  "createdAt": "2026-12-15T07:00:00.0000000+00:00",
  "updatedAt": "2026-12-15T07:30:00.0000000+00:00",
  "devices": [
    {
      "deviceId": "pc-01",
      "deviceType": "windows",
      "deviceName": "My-PC",
      "lastSeenAt": "2026-12-15T07:30:00.0000000+00:00"
    }
  ],
  "namespaces": ["ctdp", "rsip"]
}
```

### 3.3 通用命名空间状态同步（供 Phase 2 CTDP / RSIP 使用）

允许的 `namespace` 白名单：`ctdp`、`rsip`、`discipline_rules`、`preferences`。单条 `payload` 上限 `256 KiB`。

- `GET /api/sync/blobs/{namespace}`（需 `X-Sync-Key`）
  - 存在时返回 `200 OK`：`{ "namespace": "rsip", "revision": 3, "updatedAt": "...", "updatedBy": "pc-01", "payload": { ... } }`
  - 不存在返回 `404 Not Found`：`{ "error": "not_found" }`
- `PUT /api/sync/blobs/{namespace}`（需 `X-Sync-Key`）
  - 请求体：
    ```json
    {
      "baseRevision": 2,
      "force": false,
      "deviceId": "pc-01",
      "payload": { }
    }
    ```
  - 乐观锁校验：若 `force` 为 `false` 且服务端当前 `revision != baseRevision`，返回 `409 Conflict` 并附带服务端最新 `{ namespace, revision, updatedAt, updatedBy, payload }`。
  - 成功返回 `200 OK`：`{ "namespace": "rsip", "revision": 3, "updatedAt": "..." }`

### 3.4 每日屏幕使用时间摘要上报

`PUT /api/sync/usage/daily/{date}`（需 `X-Sync-Key`，`date` 格式 `YYYY-MM-DD`）

请求体：

```json
{
  "deviceId": "client-id-string",
  "deviceType": "windows",
  "deviceName": "DESKTOP-XYZ",
  "totalSeconds": 18420,
  "categories": {
    "coding": 12000,
    "browsing": 4200,
    "media": 2220
  },
  "topApps": [
    {
      "appId": "vscode",
      "name": "Visual Studio Code",
      "category": "coding",
      "seconds": 10800
    }
  ]
}
```

限制与校验：
- `totalSeconds`：`0 .. 86400`
- `categories`：最多 32 项，每项秒数 `0 .. 86400`
- `topApps`：最多 30 项，按 `seconds` 降序

响应 `200 OK`：`{ "ok": true, "date": "2026-12-15", "updatedAt": "..." }`

### 3.5 查询多端合并的屏幕使用时间摘要

`GET /api/sync/usage/daily?days=7`（需 `X-Sync-Key`，`days` 默认 7，范围 `1..30`）

响应 `200 OK`：

```json
{
  "days": 7,
  "entries": [
    {
      "date": "2026-12-15",
      "deviceId": "pc-01",
      "deviceType": "windows",
      "deviceName": "DESKTOP-XYZ",
      "totalSeconds": 18420,
      "categories": { "coding": 12000, "browsing": 4200, "media": 2220 },
      "topApps": [
        { "appId": "vscode", "name": "Visual Studio Code", "category": "coding", "seconds": 10800 }
      ],
      "updatedAt": "2026-12-15T07:30:00.0000000+00:00"
    }
  ]
}
```

客户端可将相同 `date` 下所有设备的 `entries` 聚合为「跨设备总时长 / 分类汇总 / 各设备明细」。

---

## 4. 本地屏幕使用时间数据模型

为满足 Phase 1 的 24 小时时间轴展示以及 Phase 2 的 RSIP 自动化规则（如夜间宵禁、醒后 30 分钟禁令、专注期防切出）：

- **Windows**：本地 SQLite 数据库（与 `settings.json` 同目录的 `usage.db`，WAL 模式），核心表 `usage_sessions`：
  - `id INTEGER PRIMARY KEY AUTOINCREMENT`
  - `date TEXT NOT NULL`（本地日期 `YYYY-MM-DD`）
  - `app_id TEXT NOT NULL`（归一化 `appId`）
  - `app_name TEXT NOT NULL`（展示名）
  - `category TEXT NOT NULL`（分类 ID）
  - `start_ts INTEGER NOT NULL`（UTC 毫秒时间戳）
  - `end_ts INTEGER NOT NULL`（UTC 毫秒时间戳）
  - `duration_sec INTEGER NOT NULL`（持续秒数）
  - 空闲 ≥ 5 分钟或锁屏时暂停累计；相邻同应用秒段自动合并，每 30 秒及切应用/锁屏/退出时落盘。
- **Android**：基于系统 `UsageStatsManager.queryEvents(dayStartMs, nowMs)` 实时重建会话区间（`MOVE_TO_FOREGROUND` / `ACTIVITY_RESUMED` → `MOVE_TO_BACKGROUND` / `ACTIVITY_PAUSED` / `SCREEN_NON_INTERACTIVE` / `KEYGUARD_SHOWN`），结合 `AppRuleStore` 与 `ForegroundAppReader` 映射为统一的 `(date, appId, appName, category, startTs, endTs, durationSec)` 模型。
