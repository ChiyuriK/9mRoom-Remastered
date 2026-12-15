# 9mRoom ~ Remastered 演进架构与路线图

本文档记录 `9mRoom ~ Remastered` 在上游 `Miyu3710/9mRoom` 基础上的总体架构与四阶段功能规划。

## 总体架构

- **契约先行（`shared/`）**：新增功能先定义协议与共享数据（如 `shared/protocol/sync-and-usage.md`、`shared/app-catalog/catalog.json`），再由服务端与双端分别原生实现。
- **轻量个人同步空间（Sync Key）**：在不破坏原版免注册游客进房体验的前提下，通过高熵 `9mr_...` 密钥（服务端仅存 SHA-256 哈希）打通 Windows 与 Android 的个人数据同步。
- **客户端模块化**：Windows 端以独立 ViewModel / Service 接入（避免继续膨胀 `MainViewModel.cs`），Android 端按 `data/` + `feature/` 模块化拆分。

## 分阶段计划

### Phase 0：同步底座与架构准备（已完成）
- 同步上游至 `v1.2.1`（Windows MD3 界面、120s 断线恢复、头像同步、Android 1.1.6）。
- 新增 `/api/sync/spaces`、`/api/sync/spaces/me`、`/api/sync/blobs/{ns}`（乐观锁防覆盖）、`/api/sync/usage/daily`。
- 服务端自动化冒烟测试 `server/tests/sync-smoke.ps1`。

### Phase 1：屏幕使用时间统计与四层智能分类（已完成）
- **Windows**：`UsageDatabase`（本地 SQLite WAL）+ `UsageTracker`（前台追踪 + 5 分钟空闲/锁屏暂停 + `QueryRangeSeconds` 时间窗查询接口）+ 色阶版 `UsageView`。
- **Android**：`UsageTimelineReader`（基于 `UsageStatsManager.queryEvents` 精确重放，含首次解锁时间 `firstUnlockAtMs`）+ 底部一级「统计」页 `UsageScreen`（四档色阶热力图 + 多色堆叠条 + 多设备合并）。
- **四层智能分类**：共享 170+ 应用 `catalog.json`（含社交、生活等 10 类）→ Android `ApplicationInfo.category` → 路径/包名/名称关键词启发式 → 用户手动覆写。

### Phase 2：CTDP + RSIP 与自动国策引擎（已完成）
- **CTDP（链式时延协议）**：
  - 高度可定制任务链（兵种、图标、精英/普通/储君角色、神圣座位仪式、单次与侦查时长、线性时延预约辅助链、3×3 层级计数）。
  - 专注期间结合 Phase 1 屏幕采集实时监考（关闭 / 黑名单 / 白名单 + 自定义分类与关键词 + 宽限秒数）：超宽限时触发「下必为例」二选一裁决（永久写入本链判例法典 vs 判链断裂/储君继位）。
  - 新增 `ctdp` / `rsip` 状态块与自定义模板，同步给房间室友（接收端本地走秒）。
- **RSIP（递归稳态迭代协议）**：
  - **HoI4 / Vic3 风格二维交互国策树画布**（战术网格底纹、直角折线箭头连线、选中高亮连坐分支、缩放与双向滚动，可与列表视图互切）。
  - 支持被动/半被动锚定/主动/容错国策组/水密隔舱、每日限增 1 节点可开关铁律、Roguelike 局外内化等级与栈式连坐剪枝预览。
- **自动国策规则引擎与跨端同步**：
  - 规则引擎：`time_window_ban`（跨午夜电子宵禁）、`post_unlock_ban`（醒后/开机禁令）、`daily_category_cap`（单日分类/关键词上限）、`ctdp_focus_guard`。
  - 通过 `/api/sync/blobs/ctdp` 与 `/api/sync/blobs/rsip` 实现 Windows 与 Android 双向同步，并将双端内置更新源指向 `ChiyuriK/9mRoom-Remastered`。

### Phase 3：自习室一起听（背景音乐）（规划中）
- 服务端管理房间音频库（上传白噪音 / Lofi / 轻音乐或配置公开流直链），HTTP `Range` 分片流式下发。
- WebSocket 广播 `radio.state`（曲目、状态、起始时间戳），客户端用 `serverTime` 校准时钟并本地对齐播放（Windows 本地播放器 / Android `Media3 ExoPlayer`），支持独立开关与音量调节。

### Phase 4：自习室语音小房间（连麦）（规划中）
- `docker-compose.yml` 旁挂开源 `LiveKit Server`（WebRTC SFU），`9mRoom Server` 仅负责语音小房间列表信令与 JWT Token 签发。
- 双端支持查看在线语音频道、自由加入/退出、开关麦与说话状态指示。
