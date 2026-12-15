# 9mRoom ~ Remastered

> 本项目基于 [Miyu3710/9mRoom](https://github.com/Miyu3710/9mRoom)（原作者：朔月）进行功能扩展与长期演进，保留完整的上游提交历史与隐私底线，并持续同步上游修复。

**9mRoom ~ Remastered** 是一个低打扰、跨平台（Windows + Android + 自建服务端）的「在线自习室与工程化自制力工具」：
在原版「同桌感实时状态同步」的基础上，引入 **跨设备屏幕使用时间统计**、**CTDP / RSIP 工程化自制力协议与自动国策**、**自习室一起听背景音乐** 以及 **可选语音小房间**。

---

## Remastered 扩展路线图

详细架构设计与分阶段清单见 [docs/remastered-roadmap.md](docs/remastered-roadmap.md)。

- [x] **Phase 0 · 跨端同步底座（Sync Key）**
  - 免注册个人同步码（`9mr_...`），服务端仅保存 SHA-256 哈希，完全兼容原版游客进房模式
  - 通用命名空间乐观锁同步接口（`/api/sync/blobs/{ns}`），为 CTDP / RSIP 多端同步预留
- [x] **Phase 1 · 屏幕使用时间统计与四层智能分类**
  - **Windows**：本地 SQLite（`usage.db`）按会话切片统计，空闲 ≥ 5 分钟或锁屏自动暂停
  - **Android**：基于系统 `UsageStatsManager.queryEvents` 精确重放全天与近 7 天事件流（并记录每日首次解锁时刻）
  - **双端色阶可视化**：独立一级「统计」页面、多色分类堆叠占比条、24 小时四档热力色阶柱图、近 7 天活跃趋势与 PC + 手机跨设备合并视图
  - **四层智能应用分类**：170+ 款国内外常见应用共享目录（[shared/app-catalog/catalog.json](shared/app-catalog/catalog.json)）+ 新增「社交 / 生活」内置分类 + Android `ApplicationInfo.category` + 路径与关键词启发式兜底
- [ ] **Phase 2 · CTDP + RSIP 与自动国策引擎**
  - 链式时延协议（CTDP）：神圣座位主链、预约辅助链、下必为例判例裁决、储君继承制与 `ctdp` 状态块同步
  - 递归稳态迭代协议（RSIP）：多叉国策树、每日限增 1 节点、违约栈式剪枝回溯与内化进度保留
  - 基于 Phase 1 屏幕监控的手机/电脑类国策自动判定（电子宵禁、醒后禁令、分类限额、专注期切出监考）
- [ ] **Phase 3 · 自习室一起听（背景音乐）**
  - 服务端音频库 / 外链直推 + WebSocket 时钟校准同步播放，客户端可随时独立开关与调音量
- [ ] **Phase 4 · 自习室语音小房间（连麦）**
  - 旁挂开源 LiveKit (WebRTC SFU) 容器，支持在自习室内自由创建/加入可选语音小房间

---

## 继承自原版的核心能力

- **服务端**：ASP.NET Core (.NET 8) + SQLite + WebSocket，支持 Docker 部署、`/admin` 房间与多管理员后台、120 秒断线优雅恢复、头像哈希分流、无痕聊天与戳一下（Poke）
- **Windows 客户端**：WPF + Material Design 3，前台窗口与 UWP 穿透识别、SMTC 音乐同步、番茄计时、待办、可编排同步列表与 PowerShell 脚本块、点击穿透与贴边折叠桌面叠加层、原生系统托盘
- **Android 客户端**：Kotlin + Jetpack Compose (Material You)，免 Root 前台应用与媒体会话识别、锁屏状态、常驻前台服务与可拖动双窗口悬浮条

## 关于隐私的设计底线

这是协作式自习与个人自律工具，不是监控软件：
- 默认不上传窗口标题、文件名、URL 或屏幕内容，不做键盘记录与截图；
- 原始进程名 / 包名与逐段屏幕时间轴仅保存在本机，服务端只接收归一化后的 `appId` 与类别；
- Sync Key 个人同步空间为可选项，启用后仅同步每日分类/Top 应用摘要与用户主动开启的自律规则，不上传详细时间轴。

---

## 目录结构

```text
clients/windows/   Windows WPF 客户端 + CLI 探针
clients/android/   Android Jetpack Compose 客户端
server/            ASP.NET Core 服务端 + SQLite + 冒烟测试
shared/            跨端协议契约、应用目录与状态块黄金用例
design/            统一 Design Tokens 与生成脚本
docs/              架构决策、部署说明与 Remastered 路线图
```

更多说明见 [Structure.md](Structure.md)、[shared/protocol/README.md](shared/protocol/README.md) 与 [shared/protocol/sync-and-usage.md](shared/protocol/sync-and-usage.md)。

---

## 快速开发与运行

### 1. 服务端

**Docker 部署（推荐生产环境）**：

```bash
cp .env.example .env
# 修改 .env 中的 NINEMROOM_ADMIN_PASSWORD
docker compose up -d --build
```

**本地开发运行**（兼容全局 .NET 8 / .NET 9 SDK）：

```powershell
powershell -ExecutionPolicy Bypass -File .\server\build.ps1
powershell -ExecutionPolicy Bypass -File .\server\run.ps1
```

默认监听 `http://127.0.0.1:5080`（局域网联调可设置 `$env:ASPNETCORE_URLS = 'http://0.0.0.0:5080'`），管理页 `/admin`，健康检查 `/healthz`。

### 2. Windows 客户端

```powershell
powershell -ExecutionPolicy Bypass -File .\clients\windows\build.ps1
powershell -ExecutionPolicy Bypass -File .\clients\windows\run-app.ps1
```

### 3. Android 客户端

```powershell
powershell -ExecutionPolicy Bypass -File .\clients\android\build.ps1 assembleDebug
```

Debug 包输出在 `clients/android/app/build/outputs/apk/debug/app-debug.apk`（包名 `com.ninemroom.app.debug`，可与原版并存）。

---

## 致谢与溯源

- 上游原项目：[Miyu3710/9mRoom](https://github.com/Miyu3710/9mRoom)（维护者：朔月）
- 自制力工程方法论参考：edmond《[可能是迄今为止（2025）中文互联网上，对自制力最硬核的技术讨论](https://zhuanlan.zhihu.com/p/1930893902623245386)》（CTDP 链式时延协议 & RSIP 递归稳态迭代协议，MIT 协议开放）
- Remastered 维护：[ChiyuriK](https://github.com/ChiyuriK)
