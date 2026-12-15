# CTDP + RSIP 自制力工程协议与同步契约（Phase 2）

本文档定义 `9mRoom ~ Remastered` 中 **CTDP（链式时延协议）** 与 **RSIP（递归稳态迭代协议）** 的跨端数据结构、自动化规则 DSL 以及房间状态块扩展。

所有个人状态通过 Phase 0 建立的 `/api/sync/blobs/{ns}` 乐观锁接口同步（命名空间：`ctdp`、`rsip`），不绑定 Sync Key 时纯本机离线可用。

---

## 1. CTDP 同步模型（namespace: `ctdp`）

```jsonc
{
  "version": 1,
  "syncToRoomStatus": true,
  "statusTemplateFocus": "⛓️ {chain} #{node} {remaining}",
  "statusTemplateBooking": "⏳ 预约 {chain} {remaining}",
  "chains": [
    {
      "id": "chain-1",
      "name": "深度编程主链",
      "icon": "⚔️",
      "unitType": "突击",                 // 突击 / 侦查 / 指挥 / 特勤 / 工程 / 炊事 或任意自定义文本
      "role": "elite",                    // elite 精英主链 | normal 普通链 | heir 储君链
      "sacredSeat": "坐上书桌椅，深呼吸 3 次",
      "durationMinutes": 60,              // 1..360
      "allowProbeMode": true,             // 是否支持 5 分钟侦查试探
      "probeMinutes": 5,
      "bookingEnabled": true,             // 是否启用线性时延预约辅助链
      "bookingSignal": "打一个响指",
      "bookingDelayMinutes": 15,          // 1..60
      "nodeCount": 12,                    // 主链当前节点数（#1..#N）
      "auxNodeCount": 9,                  // 预约辅助链节点数
      "bestNodeCount": 18,                // 历史最高链长
      "focusGuard": {
        "mode": "blacklist",              // off | blacklist | whitelist
        "categories": ["game", "media", "social"],
        "appKeywords": ["douyin", "bilibili"],
        "graceSeconds": 15                // 切出容错宽限秒数
      },
      "precedents": [
        {
          "id": "p-1",
          "ruleText": "专注期间允许切去微信回复紧急消息",
          "allowedAppId": "wechat",
          "createdAt": 1730000000000
        }
      ]
    }
  ],
  "activeSession": {
    "chainId": "chain-1",
    "phase": "focus",                     // focus | booking | probe
    "startedAt": 1730000000000,
    "durationMinutes": 60
  },
  "logs": []
}
```

---

## 2. RSIP 同步模型（namespace: `rsip`）

```jsonc
{
  "version": 1,
  "syncToRoomStatus": true,
  "statusTemplate": "🌳 国策 {nodes} 节点 · 稳态 {days} 天",
  "strictDailyOneLimit": true,            // 铁律：每日限增 1 节点（初始化建树阶段用户可临时关闭）
  "lastAddedDate": "2026-12-15",
  "stableDays": 9,
  "lastSettledDate": "2026-12-15",
  "watertight": {
    "active": false,                      // 水密隔舱：不可抗力冻结结算
    "reason": "",
    "startedAt": 0
  },
  "nodes": [
    {
      "id": "n-1",
      "parentId": null,                   // null 表示根节点
      "title": "电子宵禁",
      "description": "23:30–07:00 不打开娱乐与游戏应用",
      "nodeType": "passive",              // passive 被动 | semi_passive 半被动 | active 主动 | group 国策组 | watertight 水密隔舱
      "anchorTrigger": "",                // 半被动型锚定事件（如：进家门 → 15 分钟内洗澡）
      "colorHex": "#4F8CFF",
      "faultTolerance": 0,                // 国策组允许失败次数（>0 时不立即连坐剪枝）
      "faultUsed": 0,
      "createdDate": "2026-12-01",
      "consecutiveDays": 14,
      "rule": {
        "kind": "time_window_ban",        // none | time_window_ban | post_unlock_ban | daily_category_cap
        "enabled": true,
        "startMinute": 1410,              // 23:30 (23*60+30)，支持跨午夜 startMinute > endMinute
        "endMinute": 420,                 // 07:00
        "postUnlockMinutes": 30,          // post_unlock_ban 专用：醒后禁令分钟数
        "dailyCapMinutes": 30,            // daily_category_cap 专用：每日上限分钟数
        "categories": ["game", "media"],
        "appKeywords": [],
        "graceSeconds": 30                // 误触宽限秒数
      }
    }
  ],
  "internalization": {
    "电子宵禁": 32                        // Roguelike 局外内化累计天数，跨剪枝永久保留
  },
  "pendingViolations": []
}
```

---

## 3. 房间状态块扩展（`ctdp` 与 `rsip`）

与现有 `app` / `media` / `timer` / `todo` / `text` 完全兼容，旧客户端自动忽略：

| type | data 字段 | 占位符 | 刷新方式 |
| --- | --- | --- | --- |
| `ctdp` | `chainName`、`unitType`、`nodeCount`、`phase`、`startedAt`、`durationMinutes` | `{chain}` `{unit}` `{node}` `{elapsed}` `{remaining}` | 接收端本地走秒 |
| `rsip` | `activeNodes`、`maxDepth`、`stableDays`、`topNode` | `{nodes}` `{depth}` `{days}` `{top}` | 节点变化/结算时更新 |
