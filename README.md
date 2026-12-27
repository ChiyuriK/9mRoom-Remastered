<div align="center">

<img src="docs/screenshots/cover.png" width="100%" alt="9mRoom+ 封面" />

# 9mRoom+

和朋友一起安静自习的小工具，支持 Windows、Android 与自建服务端。

[![Releases](https://img.shields.io/github/v/release/ChiyuriK/9mRoom-Remastered?include_prereleases&label=Release&color=e56b93)](https://github.com/ChiyuriK/9mRoom-Remastered/releases)
[![Platforms](https://img.shields.io/badge/Platform-Windows%20%7C%20Android%20%7C%20Docker-5c6bc0)](#下载使用)
[![爱发电](https://img.shields.io/badge/%E7%88%B1%E5%8F%91%E7%94%B5-%E6%94%AF%E6%8C%81%E9%A1%B9%E7%9B%AE-946ce6)](https://afdian.com/a/chiyurik)

[下载使用](#下载使用) | [界面预览](#界面预览) | [功能一览](#功能一览) | [与原版并存](#与原版-9mroom-的并存说明) | [自建服务端](#自建服务端docker) | [开发构建](#本地开发与构建)

</div>

> 本项目源于 [Miyu3710/9mRoom](https://github.com/Miyu3710/9mRoom)（原作者：朔月）。在原版「同桌感状态同步」的基础上，针对个人日常使用陆续加入了跨设备统计、CTDP / RSIP 自律工具、好友自建房间、免注册跨端同步以及 2.0 版本的双端界面重写。

## 界面预览

### Windows 端

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/win-room.png" alt="Windows 自习室" /></td>
    <td width="50%"><img src="docs/screenshots/win-focus.png" alt="Windows 专注表盘" /></td>
  </tr>
  <tr>
    <td align="center"><sub>在线自习室与自定义状态块（支持 PowerShell 动态脚本）</sub></td>
    <td align="center"><sub>番茄倒计时 / 正计时、全屏沉浸与待办联动</sub></td>
  </tr>
  <tr>
    <td colspan="2" align="center"><img src="docs/screenshots/win-stats.png" width="76%" alt="Windows 统计与 90 天热力图" /></td>
  </tr>
  <tr>
    <td colspan="2" align="center"><sub>跨设备屏幕时长统计、四层应用分类与 90 天专注热力</sub></td>
  </tr>
</table>

### Android 端

<p align="center">
  <img src="docs/screenshots/android-room.png" width="30%" alt="Android 自习室" />
  &nbsp;&nbsp;
  <img src="docs/screenshots/android-focus.png" width="30%" alt="Android 专注表盘" />
  &nbsp;&nbsp;
  <img src="docs/screenshots/android-stats.png" width="30%" alt="Android 屏幕统计" />
</p>

## 功能一览

### 和朋友一起自习
- **状态块同步**：自动识别当前前台应用与正在播放的媒体，支持自定义展示模板（`{app}`、`{category}`、`{title}`、`{remaining}`、`{todo}`），Windows 端还支持挂载 PowerShell 脚本块动态输出本机状态。
- **好友自习室**：在客户端里直接新建房间并复制邀请文案，朋友粘贴就能进房，不需要进后台手动配房间；内置无痕聊天和「戳一下」，聊天消息不落库。
- **锁屏不断线**：锁屏或手机切到后台会进入宽限期（默认 15 分钟），不会切出去一会就被踢出房间。输入服务器地址时只填域名也能自动识别 HTTPS / HTTP。

### 专注与自律
- **番茄钟与正计时**：支持倒计时和自由正计时，可以绑定待办事项。点击表盘进入全屏沉浸模式，支持自定义沉浸背景，手机端支持横屏摆放。
- **桌面叠加层与手机悬浮条**：Windows 端有支持点击穿透、自定义全局快捷键、双击收起到角落的悬浮条；Android 端通过前台服务维持常驻，支持拖动双窗口悬浮显示。
- **CTDP 任务链 & RSIP 国策树**：
  - CTDP 实现神圣座位主链、预约缓冲、侦查模式、下必为例裁决和储君继承，状态可以同步到房间里。
  - RSIP 提供可缩放拖拽的 2D 国策树画布（带独立主题）、每日限增 1 项、连坐剪枝、水密隔舱与签到。
  - 配合屏幕时间规则（电子宵禁、先发制人、分类限额、专注切出监考）和内置原理教程，方便新用户从零上手。

### 统计、同步与外观
- **屏幕使用统计与 90 天热力图**：Windows 用本地 SQLite 切片记录（空闲或锁屏暂停），Android 通过 `UsageStatsManager` 精确回放事件流；内置 170+ 常见应用分类库，展示 24 小时分布、近 7 天趋势和近 90 天专注热力，离线数据联网后自动合并。
- **免注册跨端同步**：本地生成同步码（`9mr_...`），服务端只保存其 SHA-256 哈希。待办、任务链、国策树、热力图均可逐项开关同步，也支持一键复制配对码在电脑和手机间快速导入服务器、同步码和房间。
- **自定义外观**：双端统一半透明卡片风格，内置多套日/夜主题，支持自定义主背景与沉浸背景裁剪并自动取色；提供「琉璃樱粉」和「朔月美游」两套程序图标切换；双端均支持应用内一键检查更新。

## 与原版 9mRoom 的并存说明

**9mRoom+** 和原版做了完整的环境隔离，同一台设备上可以同时装两个版本，互不影响：

| 平台 | 隔离内容 | 9mRoom+ |
| :--- | :--- | :--- |
| Android | 包名与签名 | `com.ninemroom.remastered`（独立签名，后续版本可直接覆盖升级） |
| Windows | 配置与数据目录 | `%AppData%\9mRoom-Remastered` / `%LocalAppData%\9mRoom-Remastered` |
| Windows | 单实例锁与自启动 | 独立互斥锁和开机自启项，可与原版同时运行 |
| 服务端 | 协议兼容 | 可以正常连接原版服务端进房；连接 V2 服务端后解锁好友房与跨端同步空间 |

Windows 端首次从旧版升级时，会自动把原目录的配置、统计和自律记录拷贝到新目录，并生成新的客户端 ID，避免双开时在同一个房间里互相踢下线。

## 隐私说明

这是自习和自律工具，不是监控软件：

- 默认不上传窗口标题、文件名、网页 URL 和屏幕内容，没有键盘记录或截屏。
- 原始进程名、包名和详细时间轴只存在本机，房间状态只同步归一化后的应用名和分类。
- 房间聊天只在在线成员之间转发，服务端不保存历史记录。
- 同步码完全可选，开启后也只上传你勾选的待办、自律规则和每日汇总数据。

## 下载使用

直接到 [GitHub Releases](https://github.com/ChiyuriK/9mRoom-Remastered/releases) 下载对应平台版本：

- **Windows**：下载便携压缩包解压，运行 `NineMRoom.Client.App.exe`（需要 .NET 8/9 Desktop Runtime）。
- **Android**：下载正式签名 APK 安装（Android 8.0 及以上）。
- **服务端**：拉取仓库用 Docker 启动，或下载 Release 里的服务端压缩包。

> 客户端已默认预填公共体验服务器 `https://9mroom.patchouli.work`，下载后无需自己部署服务器即可直接新建好友自习室体验，也可以随时切换为你自己的 Docker 服务器。

## 自建服务端（Docker）

服务端基于 ASP.NET Core (.NET 8) + SQLite + WebSocket，平时轻载运行内存占用不高，自带网页管理页 `/admin` 和健康检查 `/healthz`。

```bash
git clone https://github.com/ChiyuriK/9mRoom-Remastered.git 9mroom
cd 9mroom
cp .env.example .env
# 编辑 .env，填入至少 16 位的 NINEMROOM_ADMIN_PASSWORD
docker compose up -d --build
```

默认监听 `5080` 端口。常用 `.env` 配置：

| 变量名 | 默认值 | 说明 |
| :--- | :--- | :--- |
| `NINEMROOM_ADMIN_USER` | `admin` | `/admin` 登录用户名 |
| `NINEMROOM_ADMIN_PASSWORD` | 无（必填） | `/admin` 密码，至少 16 位 |
| `NINEMROOM_PORT` | `5080` | 宿主机端口 |
| `NINEMROOM_COOKIE_SECURE` | `0` | 挂了 HTTPS 反向代理时建议设为 `1` |
| `NINEMROOM_LOCK_GRACE_MS` | `900000` | 锁屏断连宽限时长（毫秒，默认 15 分钟） |
| `NINEMROOM_FRIEND_ROOM_IP_LIMIT` | `3` | 单 IP 24 小时内最多新建的好友房数量 |
| `NINEMROOM_FRIEND_ROOM_MAX_TOTAL` | `500` | 服务器好友房总数上限 |
| `NINEMROOM_FRIEND_ROOM_INACTIVE_DAYS` | `7` | 好友房闲置自动回收天数 |
| `NINEMROOM_DISABLE_FRIEND_ROOMS` | `0` | 设为 `1` 关闭用户自助建房 |

如果前面挂了 Nginx / Caddy / 宝塔做 HTTPS 反代，记得开启 WebSocket 转发并透传 `X-Forwarded-Proto` 和 `X-Forwarded-Host`。详细步骤可参考 [docs/deploy-docker.md](docs/deploy-docker.md)。

## 本地开发与构建

```text
clients/windows/   Windows WPF 客户端（.NET 8 / Material Design 3）
clients/android/   Android 客户端（Kotlin / Jetpack Compose）
server/            ASP.NET Core 服务端 + SQLite + 冒烟测试
shared/            跨端协议文档、应用分类目录与测试用例
design/            Design Tokens、双版图标资源与生成脚本
docs/              架构说明、部署文档与演进记录
```

```powershell
# 服务端（默认 http://127.0.0.1:5080）
powershell -ExecutionPolicy Bypass -File .\server\build.ps1
powershell -ExecutionPolicy Bypass -File .\server\run.ps1

# Windows 客户端
powershell -ExecutionPolicy Bypass -File .\clients\windows\build.ps1
powershell -ExecutionPolicy Bypass -File .\clients\windows\run-app.ps1

# Android 客户端（Debug 包可与正式版并存）
powershell -ExecutionPolicy Bypass -File .\clients\android\build.ps1 assembleDebug
```

协议与结构细节见 [Structure.md](Structure.md)、[shared/protocol/README.md](shared/protocol/README.md) 和 [shared/protocol/sync-and-usage.md](shared/protocol/sync-and-usage.md)。

## 后续想法

- 自习室「一起听」（共享歌单 / 背景音乐同步播放）
- 专注周报与阶段记录分享卡片
- 桌面和手机端专注小组件
- 可选语音小房间（旁挂 LiveKit）

## 支持项目

**9mRoom+** 的客户端、服务端与全部功能均免费开放，不设任何付费墙。如果这个小工具刚好帮到了你，欢迎在 [爱发电](https://afdian.com/a/chiyurik) 自愿请我喝杯奶茶，用来分担一点演示服务器与域名的续费开支；点个 Star 也是很大的鼓励。

## 致谢

- 原项目 [Miyu3710/9mRoom](https://github.com/Miyu3710/9mRoom) 与原作者 [朔月](https://github.com/Miyu3710)
- edmond《[可能是迄今为止（2025）中文互联网上，对自制力最硬核的技术讨论](https://zhuanlan.zhihu.com/p/1930893902623245386)》（CTDP 与 RSIP 方法论以 MIT 协议开放）
- 维护：[ChiyuriK](https://github.com/ChiyuriK)
