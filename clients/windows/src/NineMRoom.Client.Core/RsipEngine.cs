using System.Globalization;
using System.Text.Json;

namespace NineMRoom.Client.Core;

public sealed record RsipTreeRow(
    RsipNode Node,
    int Depth,
    int DescendantCount,
    int InternalizationDays,
    int InternalizationLevel);

public sealed class RsipEngine
{
    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web)
    {
        WriteIndented = true
    };

    private readonly string _filePath;
    private readonly object _sync = new();
    private RsipState _state;

    public RsipEngine(string filePath)
    {
        _filePath = filePath;
        _state = LoadOrCreate();
    }

    public event Action? StateChanged;

    public RsipState GetStateSnapshot()
    {
        lock (_sync)
        {
            var raw = JsonSerializer.Serialize(_state, Json);
            return JsonSerializer.Deserialize<RsipState>(raw, Json) ?? new RsipState();
        }
    }

    public void ReplaceState(RsipState incoming, long? revision = null)
    {
        lock (_sync)
        {
            _state = incoming ?? new RsipState();
            EnsureValidLocked();
            if (revision.HasValue)
            {
                _state.SyncRevision = revision.Value;
            }

            SaveLocked();
        }

        StateChanged?.Invoke();
    }

    public void UpdatePreferences(bool syncToRoomStatus, string statusTemplate, bool strictDailyOneLimit)
    {
        lock (_sync)
        {
            _state.SyncToRoomStatus = syncToRoomStatus;
            _state.StatusTemplate = string.IsNullOrWhiteSpace(statusTemplate)
                ? StatusComposer.RsipTemplate
                : statusTemplate.Trim();
            _state.StrictDailyOneLimit = strictDailyOneLimit;
            TouchAndSaveLocked();
        }

        StateChanged?.Invoke();
    }

    public bool CanAddNodeToday(string? today = null)
    {
        var date = today ?? TodayString();
        lock (_sync)
        {
            if (!_state.StrictDailyOneLimit)
            {
                return true;
            }

            return !string.Equals(_state.LastAddedDate, date, StringComparison.Ordinal);
        }
    }

    public bool AddNode(RsipNode node, out string message)
    {
        var today = TodayString();
        lock (_sync)
        {
            if (_state.StrictDailyOneLimit && string.Equals(_state.LastAddedDate, today, StringComparison.Ordinal))
            {
                message = "RSIP 铁律：每日最多新增 1 条国策节点（如在初始化建树阶段，可先在顶部临时关闭「每日限增 1 节点」开关）。";
                return false;
            }

            NormalizeNode(node, today);
            if (!string.IsNullOrWhiteSpace(node.ParentId) &&
                _state.Nodes.All(n => n.Id != node.ParentId))
            {
                node.ParentId = null;
            }

            _state.Nodes.Add(node);
            _state.LastAddedDate = today;
            TouchAndSaveLocked();

            var prevDays = _state.Internalization.TryGetValue(node.Title, out var d) ? d : 0;
            message = prevDays > 0
                ? $"已重新部署国策「{node.Title}」（继承历史内化进度：{prevDays} 天 · Lv.{DisciplinePresets.InternalizationLevel(prevDays)}）。"
                : $"已新增国策节点「{node.Title}」。";
        }

        StateChanged?.Invoke();
        return true;
    }

    public bool UpdateNode(RsipNode updated, out string message)
    {
        lock (_sync)
        {
            var idx = _state.Nodes.FindIndex(n => n.Id == updated.Id);
            if (idx < 0)
            {
                message = "未找到对应国策节点。";
                return false;
            }

            var existing = _state.Nodes[idx];
            NormalizeNode(updated, existing.CreatedDate);

            // 防止形成环：父节点不能是自身或自己的后代
            if (!string.IsNullOrWhiteSpace(updated.ParentId))
            {
                var subtree = GetSubtreeIdsLocked(existing.Id);
                if (subtree.Contains(updated.ParentId))
                {
                    message = "父节点不能设为自己或自己的子节点。";
                    return false;
                }
            }

            updated.ConsecutiveDays = existing.ConsecutiveDays;
            updated.FaultUsed = Math.Min(existing.FaultUsed, updated.FaultTolerance);
            _state.Nodes[idx] = updated;
            TouchAndSaveLocked();
            message = $"已更新国策「{updated.Title}」。";
        }

        StateChanged?.Invoke();
        return true;
    }

    public IReadOnlyList<RsipNode> PreviewCascadeDelete(string nodeId)
    {
        lock (_sync)
        {
            var ids = GetSubtreeIdsLocked(nodeId);
            return _state.Nodes.Where(n => ids.Contains(n.Id)).ToList();
        }
    }

    public bool ReportViolation(string nodeId, string reason, out string message)
    {
        lock (_sync)
        {
            var target = _state.Nodes.FirstOrDefault(n => n.Id == nodeId);
            if (target is null)
            {
                message = "未找到对应国策节点。";
                return false;
            }

            var cleanReason = string.IsNullOrWhiteSpace(reason) ? "未按约定执行" : reason.Trim();

            if (_state.Watertight.Active)
            {
                DismissAlertsForNodesLocked(new HashSet<string> { nodeId });
                TouchAndSaveLocked();
                message = $"水密隔舱已开启（{_state.Watertight.Reason}），本次「{target.Title}」暂缓剪枝结算。";
                StateChanged?.Invoke();
                return true;
            }

            // 查找自身或祖先中的容错国策组
            var absorber = FindFaultTolerantAncestorLocked(target);
            if (absorber is not null)
            {
                absorber.FaultUsed++;
                _state.CollapseLogs.Insert(0, new RsipCollapseLog
                {
                    Timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                    TriggerNodeTitle = target.Title,
                    Reason = cleanReason,
                    AbsorbedByFaultTolerance = true
                });
                DismissAlertsForNodesLocked(new HashSet<string> { nodeId });
                TouchAndSaveLocked();
                var remaining = Math.Max(0, absorber.FaultTolerance - absorber.FaultUsed);
                message = $"容错国策组「{absorber.Title}」吸收了本次失误（剩余容错次数：{remaining}），子树安全保留。";
                StateChanged?.Invoke();
                return true;
            }

            // 栈式连坐剪枝：删除节点及其全部后代，同时永久累计 Roguelike 内化进度
            var doomedIds = GetSubtreeIdsLocked(target.Id);
            var doomedNodes = _state.Nodes.Where(n => doomedIds.Contains(n.Id)).ToList();
            var removedTitles = new List<string>(doomedNodes.Count);

            foreach (var n in doomedNodes)
            {
                removedTitles.Add(n.Title);
                var existingDays = _state.Internalization.TryGetValue(n.Title, out var prev) ? prev : 0;
                _state.Internalization[n.Title] = Math.Max(existingDays, existingDays + Math.Max(0, n.ConsecutiveDays));
            }

            _state.Nodes.RemoveAll(n => doomedIds.Contains(n.Id));
            DismissAlertsForNodesLocked(doomedIds);

            _state.CollapseLogs.Insert(0, new RsipCollapseLog
            {
                Timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                TriggerNodeTitle = target.Title,
                Reason = cleanReason,
                RemovedTitles = removedTitles,
                AbsorbedByFaultTolerance = false
            });
            if (_state.CollapseLogs.Count > 80)
            {
                _state.CollapseLogs.RemoveRange(80, _state.CollapseLogs.Count - 80);
            }

            if (_state.Nodes.Count == 0)
            {
                _state.StableDays = 0;
            }

            TouchAndSaveLocked();
            message = removedTitles.Count > 1
                ? $"已执行栈式连坐剪枝，移除「{target.Title}」及 {removedTitles.Count - 1} 个子节点；内化进度已永久保留。"
                : $"已剪枝移除国策「{target.Title}」；内化进度已永久保留。";
        }

        StateChanged?.Invoke();
        return true;
    }

    public bool SettleToday(out string message)
    {
        var today = TodayString();
        lock (_sync)
        {
            if (string.Equals(_state.LastSettledDate, today, StringComparison.Ordinal))
            {
                message = $"今日（{today}）已完成国策结算。";
                return false;
            }

            if (_state.Watertight.Active)
            {
                _state.LastSettledDate = today;
                TouchAndSaveLocked();
                message = "今日处于水密隔舱保护中，跳过稳态扣减并保持树体完整。";
                StateChanged?.Invoke();
                return true;
            }

            if (_state.Nodes.Count == 0)
            {
                message = "国策树目前为空，先添加一个根节点吧。";
                return false;
            }

            _state.StableDays++;
            _state.LastSettledDate = today;
            foreach (var node in _state.Nodes)
            {
                node.ConsecutiveDays++;
                var prev = _state.Internalization.TryGetValue(node.Title, out var p) ? p : 0;
                _state.Internalization[node.Title] = prev + 1;
            }

            TouchAndSaveLocked();
            message = $"今日国策稳态结算完成！{_state.Nodes.Count} 条国策全员存活，稳态累计 {_state.StableDays} 天。";
        }

        StateChanged?.Invoke();
        return true;
    }

    public void SetWatertight(bool active, string reason)
    {
        lock (_sync)
        {
            _state.Watertight.Active = active;
            _state.Watertight.Reason = active
                ? (string.IsNullOrWhiteSpace(reason) ? "临时不可抗力保护" : reason.Trim())
                : string.Empty;
            _state.Watertight.StartedAt = active ? DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() : 0;
            TouchAndSaveLocked();
        }

        StateChanged?.Invoke();
    }

    public bool UpsertViolationAlert(RsipViolationAlert alert)
    {
        var added = false;
        lock (_sync)
        {
            var existing = _state.PendingViolations.FirstOrDefault(v =>
                v.NodeId == alert.NodeId && string.Equals(v.Date, alert.Date, StringComparison.Ordinal));
            if (existing is not null)
            {
                if (!existing.Dismissed)
                {
                    existing.ObservedSeconds = alert.ObservedSeconds;
                    existing.Reason = alert.Reason;
                    SaveLocked();
                }

                return false;
            }

            _state.PendingViolations.Insert(0, alert);
            if (_state.PendingViolations.Count > 30)
            {
                _state.PendingViolations.RemoveRange(30, _state.PendingViolations.Count - 30);
            }

            SaveLocked();
            added = true;
        }

        if (added)
        {
            StateChanged?.Invoke();
        }

        return added;
    }

    public void DismissAlert(string nodeId, string date)
    {
        var changed = false;
        lock (_sync)
        {
            foreach (var alert in _state.PendingViolations)
            {
                if (alert.NodeId == nodeId && alert.Date == date && !alert.Dismissed)
                {
                    alert.Dismissed = true;
                    changed = true;
                }
            }

            if (changed)
            {
                SaveLocked();
            }
        }

        if (changed)
        {
            StateChanged?.Invoke();
        }
    }

    public IReadOnlyList<RsipTreeRow> GetOrderedTree()
    {
        lock (_sync)
        {
            var result = new List<RsipTreeRow>();
            var visited = new HashSet<string>(StringComparer.Ordinal);
            var roots = _state.Nodes.Where(n => string.IsNullOrWhiteSpace(n.ParentId) || _state.Nodes.All(p => p.Id != n.ParentId)).ToList();

            void Visit(RsipNode node, int depth)
            {
                if (!visited.Add(node.Id))
                {
                    return;
                }

                var descendants = Math.Max(0, GetSubtreeIdsLocked(node.Id).Count - 1);
                var days = _state.Internalization.TryGetValue(node.Title, out var d) ? d : node.ConsecutiveDays;
                result.Add(new RsipTreeRow(node, depth, descendants, days, DisciplinePresets.InternalizationLevel(days)));

                foreach (var child in _state.Nodes.Where(n => n.ParentId == node.Id))
                {
                    Visit(child, depth + 1);
                }
            }

            foreach (var root in roots)
            {
                Visit(root, 0);
            }

            foreach (var orphan in _state.Nodes.Where(n => !visited.Contains(n.Id)))
            {
                Visit(orphan, 0);
            }

            return result;
        }
    }

    public RsipStatusSnapshot? BuildStatusSnapshot()
    {
        lock (_sync)
        {
            if (!_state.SyncToRoomStatus || _state.Nodes.Count == 0)
            {
                return null;
            }

            var tree = GetOrderedTree();
            var maxDepth = tree.Count == 0 ? 0 : tree.Max(r => r.Depth) + 1;
            var top = _state.Nodes.OrderByDescending(n => n.ConsecutiveDays).FirstOrDefault()?.Title ?? string.Empty;
            return new RsipStatusSnapshot(
                _state.Nodes.Count,
                maxDepth,
                _state.StableDays,
                top,
                _state.StatusTemplate);
        }
    }

    private RsipNode? FindFaultTolerantAncestorLocked(RsipNode start)
    {
        var visited = new HashSet<string>(StringComparer.Ordinal);
        RsipNode? cursor = start;
        while (cursor is not null && visited.Add(cursor.Id))
        {
            if (cursor.FaultTolerance > 0 && cursor.FaultUsed < cursor.FaultTolerance)
            {
                return cursor;
            }

            cursor = string.IsNullOrWhiteSpace(cursor.ParentId)
                ? null
                : _state.Nodes.FirstOrDefault(n => n.Id == cursor.ParentId);
        }

        return null;
    }

    private HashSet<string> GetSubtreeIdsLocked(string rootId)
    {
        var ids = new HashSet<string>(StringComparer.Ordinal) { rootId };
        var queue = new Queue<string>();
        queue.Enqueue(rootId);
        while (queue.Count > 0)
        {
            var current = queue.Dequeue();
            foreach (var child in _state.Nodes.Where(n => n.ParentId == current))
            {
                if (ids.Add(child.Id))
                {
                    queue.Enqueue(child.Id);
                }
            }
        }

        return ids;
    }

    private void DismissAlertsForNodesLocked(HashSet<string> nodeIds)
    {
        foreach (var alert in _state.PendingViolations)
        {
            if (nodeIds.Contains(alert.NodeId))
            {
                alert.Dismissed = true;
            }
        }
    }

    private RsipState LoadOrCreate()
    {
        try
        {
            if (File.Exists(_filePath))
            {
                var text = File.ReadAllText(_filePath);
                var parsed = JsonSerializer.Deserialize<RsipState>(text, Json);
                if (parsed is not null)
                {
                    _state = parsed;
                    EnsureValidLocked();
                    return _state;
                }
            }
        }
        catch
        {
            // 文件损坏时退回初始状态
        }

        var initial = new RsipState
        {
            Version = 1,
            UpdatedAt = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
            SyncToRoomStatus = true,
            StatusTemplate = StatusComposer.RsipTemplate,
            StrictDailyOneLimit = true
        };
        _state = initial;
        SaveLocked();
        return initial;
    }

    private void EnsureValidLocked()
    {
        _state.Nodes ??= new List<RsipNode>();
        _state.Internalization ??= new Dictionary<string, int>(StringComparer.Ordinal);
        _state.PendingViolations ??= new List<RsipViolationAlert>();
        _state.CollapseLogs ??= new List<RsipCollapseLog>();
        _state.Watertight ??= new RsipWatertightState();
        var today = TodayString();
        foreach (var node in _state.Nodes)
        {
            NormalizeNode(node, today);
        }
    }

    private static void NormalizeNode(RsipNode node, string defaultDate)
    {
        node.Id = string.IsNullOrWhiteSpace(node.Id) ? Guid.NewGuid().ToString("N")[..10] : node.Id.Trim();
        node.Title = string.IsNullOrWhiteSpace(node.Title) ? "未命名国策" : node.Title.Trim();
        node.Description = (node.Description ?? string.Empty).Trim();
        node.NodeType = node.NodeType is "passive" or "semi_passive" or "active" or "group" or "watertight"
            ? node.NodeType
            : "passive";
        node.AnchorTrigger = (node.AnchorTrigger ?? string.Empty).Trim();
        node.ColorHex = string.IsNullOrWhiteSpace(node.ColorHex) ? "#4F8CFF" : node.ColorHex.Trim();
        node.FaultTolerance = Math.Clamp(node.FaultTolerance, 0, 10);
        node.CreatedDate = string.IsNullOrWhiteSpace(node.CreatedDate) ? defaultDate : node.CreatedDate;
        node.Rule ??= new RsipAutomationRule();
        node.Rule.Kind = node.Rule.Kind is "none" or "time_window_ban" or "post_unlock_ban" or "daily_category_cap"
            ? node.Rule.Kind
            : "none";
        node.Rule.Categories ??= new List<string>();
        node.Rule.AppKeywords ??= new List<string>();
        node.Rule.PostUnlockMinutes = Math.Clamp(node.Rule.PostUnlockMinutes, 1, 240);
        node.Rule.DailyCapMinutes = Math.Clamp(node.Rule.DailyCapMinutes, 1, 720);
        node.Rule.GraceSeconds = Math.Clamp(node.Rule.GraceSeconds, 0, 600);
    }

    private static string TodayString() =>
        DateOnly.FromDateTime(DateTime.Now).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);

    private void TouchAndSaveLocked()
    {
        _state.UpdatedAt = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        SaveLocked();
    }

    private void SaveLocked()
    {
        try
        {
            var dir = Path.GetDirectoryName(_filePath);
            if (!string.IsNullOrEmpty(dir))
            {
                Directory.CreateDirectory(dir);
            }

            var tmp = _filePath + ".tmp";
            File.WriteAllText(tmp, JsonSerializer.Serialize(_state, Json));
            File.Move(tmp, _filePath, overwrite: true);
        }
        catch
        {
            // 持久化异常时不打断主流程
        }
    }
}
