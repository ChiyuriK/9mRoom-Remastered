# 9mRoom+ 项目结构

> 适用于 9mRoom+ 2.0（Windows / Android / ASP.NET Core 服务端）

## 顶层目录

```text
9mRoom-Remastered/
├─ .github/
│  ├─ FUNDING.yml                 GitHub Sponsor（爱发电）配置
│  └─ workflows/release.yml       标签触发全平台构建与 GitHub Release 发布
├─ clients/
│  ├─ windows/
│  │  ├─ src/NineMRoom.Client.Core   采集与协议（前台窗口 / SMTC / 空闲 / 状态块 / 同步客户端 / CTDP & RSIP 引擎）
│  │  ├─ src/NineMRoom.Client.Cli    命令行调试探针
│  │  └─ src/NineMRoom.Client.App    WPF 界面（自习室 / 专注与沉浸 / 国策树 / 统计 / 待办 / 叠加层 / 设置）
│  └─ android/                    Android 客户端（Kotlin / Jetpack Compose / UsageStats / 前台常驻与悬浮条）
├─ server/                        ASP.NET Core (.NET 8) + SQLite + WebSocket 服务端与 /admin 管理后台
├─ shared/
│  ├─ protocol/                   HTTP 与 WebSocket 协议文档（含 sync-and-usage 同步契约）
│  ├─ app-catalog/                170+ 常见应用归一化与分类目录（catalog.json）
│  └─ status-blocks/              状态块规格与跨端一致性测试用例
├─ design/
│  ├─ tokens.json                 双端同源 Design Tokens 定义
│  ├─ generate-tokens.ps1         自动生成 Windows Tokens*.xaml 与 Android Color.kt
│  └─ app-icon/                   双版图标源文件（标准版 / 朔月美游特别版）
├─ docs/
│  ├─ screenshots/                README 封面图与双端实机展示截图
│  ├─ releases/                   各版本发布日志（v*.md）
│  ├─ adr/                        架构决策记录
│  ├─ archive/                    1.x 阶段历史记录归档
│  └─ deploy-docker.md            Docker 生产部署与反向代理说明
├─ packaging/                     服务端启动脚本、更新脚本与打包资源
├─ docker-compose.yml             服务端 Docker Compose 编排
├─ .env.example                   服务端环境变量模板
├─ update-*.json                  双端与服务端应用内检查更新清单
├─ README.md                      项目主页说明
├─ Structure.md                   本文件
└─ ToDo.md                        2.0 完成态与 2.1+ 后续计划
```

## 核心设计约定

1. **双端原生实现 + 共享契约**：Windows（WPF / .NET 8）与 Android（Compose / Kotlin）各自保持原生体验，跨端只通过 `shared/` 共享协议文档、应用目录与黄金用例，以及通过 `design/generate-tokens.ps1` 同步双端配色 Token。
2. **隐私优先**：原始进程名、包名与详细时间轴保存在本机 SQLite / 系统存储，房间状态只发送归一化后的 `appId` 与分类；聊天消息仅在线转发，不落库；同步码服务端仅存 SHA-256 哈希。
3. **环境完全隔离**：Android 使用独立包名 `com.ninemroom.remastered` 与正式签名；Windows 使用独立配置目录 `%AppData%\9mRoom-Remastered` 与单实例互斥锁，可与原版 `9mRoom` 并存运行。
