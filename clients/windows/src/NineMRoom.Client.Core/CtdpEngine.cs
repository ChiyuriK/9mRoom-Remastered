using System.Text.Json;

namespace NineMRoom.Client.Core;

public sealed class CtdpEngine
{
    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web)
    {
        WriteIndented = true
    };

    private readonly string _filePath;
    private readonly object _sync = new();
    private CtdpState _state;

    public CtdpEngine(string filePath)
    {
        _filePath = filePath;
        _state = LoadOrCreate();
    }

    public event Action? StateChanged;

    public CtdpState GetStateSnapshot()
    {
        lock (_sync)
        {
            var raw = JsonSerializer.Serialize(_state, Json);
            return JsonSerializer.Deserialize<CtdpState>(raw, Json) ?? new CtdpState();
        }
    }

    public void ReplaceState(CtdpState incoming, long? revision = null)
    {
        lock (_sync)
        {
            _state = incoming ?? new CtdpState();
            EnsureValidLocked();
            if (revision.HasValue)
            {
                _state.SyncRevision = revision.Value;
            }

            SaveLocked();
        }

        StateChanged?.Invoke();
    }

    public void UpdateSyncSettings(bool syncToRoomStatus, string focusTemplate, string bookingTemplate)
    {
        lock (_sync)
        {
            _state.SyncToRoomStatus = syncToRoomStatus;
            _state.StatusTemplateFocus = string.IsNullOrWhiteSpace(focusTemplate)
                ? StatusComposer.CtdpTemplate
                : focusTemplate.Trim();
            _state.StatusTemplateBooking = string.IsNullOrWhiteSpace(bookingTemplate)
                ? "⏳ 预约 {chain} {remaining}"
                : bookingTemplate.Trim();
            TouchAndSaveLocked();
        }

        StateChanged?.Invoke();
    }

    public CtdpChain SaveChain(CtdpChain chain)
    {
        lock (_sync)
        {
            NormalizeChain(chain);
            var idx = _state.Chains.FindIndex(c => c.Id == chain.Id);
            if (idx >= 0)
            {
                // 保留已有运行计数与判例，防止编辑配置时误清零
                var existing = _state.Chains[idx];
                chain.NodeCount = existing.NodeCount;
                chain.AuxNodeCount = existing.AuxNodeCount;
                chain.BestNodeCount = Math.Max(existing.BestNodeCount, existing.NodeCount);
                chain.Precedents = existing.Precedents;
                _state.Chains[idx] = chain;
            }
            else
            {
                _state.Chains.Add(chain);
            }

            TouchAndSaveLocked();
        }

        StateChanged?.Invoke();
        return chain;
    }

    public bool DeleteChain(string chainId)
    {
        var removed = false;
        lock (_sync)
        {
            if (_state.ActiveSession?.ChainId == chainId)
            {
                _state.ActiveSession = null;
            }

            removed = _state.Chains.RemoveAll(c => c.Id == chainId) > 0;
            if (removed)
            {
                TouchAndSaveLocked();
            }
        }

        if (removed)
        {
            StateChanged?.Invoke();
        }

        return removed;
    }

    public bool StartBooking(string chainId, out string message)
    {
        lock (_sync)
        {
            var chain = _state.Chains.FirstOrDefault(c => c.Id == chainId);
            if (chain is null)
            {
                message = "未找到对应任务链。";
                return false;
            }

            if (!chain.BookingEnabled)
            {
                message = "该任务链未开启预约辅助链，请直接启动或开启预约设置。";
                return false;
            }

            _state.ActiveSession = new CtdpActiveSession
            {
                ChainId = chain.Id,
                Phase = "booking",
                StartedAt = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                DurationMinutes = Math.Clamp(chain.BookingDelayMinutes, 1, 60)
            };
            TouchAndSaveLocked();
            message = $"已发出「{chain.BookingSignal}」预约信号，{chain.BookingDelayMinutes} 分钟内进入神圣座位。";
        }

        StateChanged?.Invoke();
        return true;
    }

    public bool StartFocus(string chainId, bool isProbe, out string message)
    {
        lock (_sync)
        {
            var chain = _state.Chains.FirstOrDefault(c => c.Id == chainId);
            if (chain is null)
            {
                message = "未找到对应任务链。";
                return false;
            }

            var fromBooking = _state.ActiveSession is { Phase: "booking" } active && active.ChainId == chainId;
            if (fromBooking)
            {
                chain.AuxNodeCount++;
                AppendLogLocked(chain, "booking_convert", $"预约兑现，辅助链 #{chain.AuxNodeCount}");
            }

            var duration = isProbe
                ? Math.Clamp(chain.ProbeMinutes, 1, 30)
                : Math.Clamp(chain.DurationMinutes, 1, 360);

            _state.ActiveSession = new CtdpActiveSession
            {
                ChainId = chain.Id,
                Phase = isProbe ? "probe" : "focus",
                StartedAt = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                DurationMinutes = duration
            };
            TouchAndSaveLocked();
            message = isProbe
                ? $"已启动「{chain.Name}」{duration} 分钟侦查试探（可随时无罪退出或转正）。"
                : $"已落座「{chain.Name}」主链（{duration} 分钟）。";
        }

        StateChanged?.Invoke();
        return true;
    }

    public bool PromoteProbeToFocus(out string message)
    {
        lock (_sync)
        {
            if (_state.ActiveSession is not { Phase: "probe" } session)
            {
                message = "当前没有进行中的侦查任务。";
                return false;
            }

            var chain = _state.Chains.FirstOrDefault(c => c.Id == session.ChainId);
            if (chain is null)
            {
                _state.ActiveSession = null;
                TouchAndSaveLocked();
                message = "任务链不存在。";
                return false;
            }

            session.Phase = "focus";
            session.DurationMinutes = Math.Clamp(chain.DurationMinutes, 1, 360);
            AppendLogLocked(chain, "probe_promote", "侦查状态良好，已转正为正式主链单元");
            TouchAndSaveLocked();
            message = $"侦查已转正为「{chain.Name}」正式专注单元（{session.DurationMinutes} 分钟）！";
        }

        StateChanged?.Invoke();
        return true;
    }

    public bool ExitProbeGuiltFree(out string message)
    {
        lock (_sync)
        {
            if (_state.ActiveSession is not { Phase: "probe" } session)
            {
                message = "当前没有进行中的侦查任务。";
                return false;
            }

            var chain = _state.Chains.FirstOrDefault(c => c.Id == session.ChainId);
            _state.ActiveSession = null;
            if (chain is not null)
            {
                AppendLogLocked(chain, "probe_exit", "侦查试探无罪退出，主链计数完好保留");
            }

            TouchAndSaveLocked();
            message = "已无罪退出侦查模式，主链计数不受影响。";
        }

        StateChanged?.Invoke();
        return true;
    }

    public bool CompleteActiveUnit(out string message)
    {
        lock (_sync)
        {
            if (_state.ActiveSession is not { } session)
            {
                message = "当前没有进行中的任务链。";
                return false;
            }

            var chain = _state.Chains.FirstOrDefault(c => c.Id == session.ChainId);
            if (chain is null)
            {
                _state.ActiveSession = null;
                TouchAndSaveLocked();
                message = "对应任务链已不存在。";
                return false;
            }

            if (session.Phase == "booking")
            {
                chain.AuxNodeCount++;
                AppendLogLocked(chain, "booking_convert", $"预约兑现并转入主链（辅助链 #{chain.AuxNodeCount}）");
                _state.ActiveSession = new CtdpActiveSession
                {
                    ChainId = chain.Id,
                    Phase = "focus",
                    StartedAt = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
                    DurationMinutes = Math.Clamp(chain.DurationMinutes, 1, 360)
                };
                TouchAndSaveLocked();
                message = $"预约兑现成功！已进入「{chain.Name}」正式专注。";
            }
            else
            {
                chain.NodeCount++;
                chain.BestNodeCount = Math.Max(chain.BestNodeCount, chain.NodeCount);
                _state.ActiveSession = null;
                AppendLogLocked(chain, "complete", $"完成单元，链长推进至 {DisciplinePresets.FormatHierarchy(chain.NodeCount)}");
                TouchAndSaveLocked();
                message = $"「{chain.Name}」节点完成！当前 {DisciplinePresets.FormatHierarchy(chain.NodeCount)}。";
            }
        }

        StateChanged?.Invoke();
        return true;
    }

    public bool VerdictAllowPrecedent(string chainId, string ruleText, string? allowedAppId, out string message)
    {
        lock (_sync)
        {
            var chain = _state.Chains.FirstOrDefault(c => c.Id == chainId);
            if (chain is null)
            {
                message = "未找到对应任务链。";
                return false;
            }

            var cleanRule = string.IsNullOrWhiteSpace(ruleText)
                ? (string.IsNullOrWhiteSpace(allowedAppId) ? "允许本次例外情形" : $"专注期间允许临时使用 {allowedAppId}")
                : ruleText.Trim();

            var normalizedAppId = string.IsNullOrWhiteSpace(allowedAppId) ? null : allowedAppId.Trim().ToLowerInvariant();
            var exists = normalizedAppId is not null &&
                         chain.Precedents.Any(p => string.Equals(p.AllowedAppId, normalizedAppId, StringComparison.OrdinalIgnoreCase));
            if (!exists)
            {
                chain.Precedents.Insert(0, new CtdpPrecedent
                {
                    RuleText = cleanRule,
                    AllowedAppId = normalizedAppId,
                    CreatedAt = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()
                });
            }

            AppendLogLocked(chain, "precedent", $"下必为例 · 写入判例：{cleanRule}");
            TouchAndSaveLocked();
            message = $"已写入「{chain.Name}」判例法典：此后该情形在本链生命周期内永久合法。";
        }

        StateChanged?.Invoke();
        return true;
    }

    public bool VerdictBreakChain(string chainId, string? heirChainId, string reason, out string message)
    {
        lock (_sync)
        {
            var chain = _state.Chains.FirstOrDefault(c => c.Id == chainId);
            if (chain is null)
            {
                message = "未找到对应任务链。";
                return false;
            }

            var oldNodes = chain.NodeCount;
            if (_state.ActiveSession?.ChainId == chainId)
            {
                _state.ActiveSession = null;
            }

            CtdpChain? heir = null;
            if (!string.IsNullOrWhiteSpace(heirChainId))
            {
                heir = _state.Chains.FirstOrDefault(c => c.Id == heirChainId && c.Id != chainId);
            }

            if (heir is not null && heir.NodeCount > 0)
            {
                var inherited = heir.NodeCount;
                chain.NodeCount = inherited;
                chain.BestNodeCount = Math.Max(chain.BestNodeCount, inherited);
                heir.NodeCount = 0;
                AppendLogLocked(chain, "heir_inherit",
                    $"主链原 #{oldNodes} 断裂（{reason}），储君「{heir.Name}」继位 → 保留 #{inherited}");
                TouchAndSaveLocked();
                message = $"储君继承生效！「{heir.Name}」将 #{inherited} 传承给「{chain.Name}」，原主链判例已保留。";
            }
            else
            {
                chain.NodeCount = 0;
                chain.Precedents.Clear();
                AppendLogLocked(chain, "break", $"判链断裂（原 #{oldNodes}）：{reason}；链长归零并重置判例");
                TouchAndSaveLocked();
                message = $"「{chain.Name}」已判链断裂（原 #{oldNodes} → #0），判例法典随本链周期重置。";
            }
        }

        StateChanged?.Invoke();
        return true;
    }

    public bool RemovePrecedent(string chainId, string precedentId)
    {
        var removed = false;
        lock (_sync)
        {
            var chain = _state.Chains.FirstOrDefault(c => c.Id == chainId);
            if (chain is not null)
            {
                removed = chain.Precedents.RemoveAll(p => p.Id == precedentId) > 0;
                if (removed)
                {
                    TouchAndSaveLocked();
                }
            }
        }

        if (removed)
        {
            StateChanged?.Invoke();
        }

        return removed;
    }

    public bool CancelBookingOrSession(out string message)
    {
        lock (_sync)
        {
            if (_state.ActiveSession is not { } session)
            {
                message = "当前没有进行中的任务。";
                return false;
            }

            var chain = _state.Chains.FirstOrDefault(c => c.Id == session.ChainId);
            if (session.Phase == "booking" && chain is not null)
            {
                chain.AuxNodeCount = 0;
                AppendLogLocked(chain, "cancel", "预约超时或取消，辅助链计数归零");
                message = $"已取消「{chain.Name}」预约，预约辅助链已重置。";
            }
            else
            {
                if (chain is not null)
                {
                    AppendLogLocked(chain, "cancel", "手动停止当前会话");
                }

                message = "已结束当前会话。";
            }

            _state.ActiveSession = null;
            TouchAndSaveLocked();
        }

        StateChanged?.Invoke();
        return true;
    }

    public CtdpStatusSnapshot? BuildStatusSnapshot()
    {
        lock (_sync)
        {
            if (!_state.SyncToRoomStatus || _state.ActiveSession is not { } session)
            {
                return null;
            }

            var chain = _state.Chains.FirstOrDefault(c => c.Id == session.ChainId);
            if (chain is null)
            {
                return null;
            }

            var template = session.Phase == "booking"
                ? _state.StatusTemplateBooking
                : _state.StatusTemplateFocus;

            return new CtdpStatusSnapshot(
                chain.Name,
                chain.UnitType,
                chain.NodeCount,
                session.Phase,
                session.StartedAt,
                session.DurationMinutes,
                template);
        }
    }

    public bool IsAppAllowedByPrecedent(string chainId, string appId)
    {
        if (string.IsNullOrWhiteSpace(appId))
        {
            return false;
        }

        lock (_sync)
        {
            var chain = _state.Chains.FirstOrDefault(c => c.Id == chainId);
            return chain?.Precedents.Any(p =>
                !string.IsNullOrWhiteSpace(p.AllowedAppId) &&
                string.Equals(p.AllowedAppId, appId, StringComparison.OrdinalIgnoreCase)) ?? false;
        }
    }

    private CtdpState LoadOrCreate()
    {
        try
        {
            if (File.Exists(_filePath))
            {
                var text = File.ReadAllText(_filePath);
                var parsed = JsonSerializer.Deserialize<CtdpState>(text, Json);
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
            // 文件损坏时退回默认配置
        }

        var initial = CreateDefaultState();
        _state = initial;
        SaveLocked();
        return initial;
    }

    private static CtdpState CreateDefaultState()
    {
        var presets = DisciplinePresets.CtdpPresets();
        var state = new CtdpState
        {
            Version = 1,
            UpdatedAt = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
            SyncToRoomStatus = true,
            StatusTemplateFocus = StatusComposer.CtdpTemplate,
            StatusTemplateBooking = "⏳ 预约 {chain} {remaining}"
        };

        // 预置 1 条精英主链 + 1 条储君链，用户可自由修改或删除
        for (var i = 0; i < Math.Min(2, presets.Count); i++)
        {
            var p = presets[i];
            state.Chains.Add(new CtdpChain
            {
                Id = $"chain-{i + 1}",
                Name = p.Name,
                Icon = p.Icon,
                UnitType = p.UnitType,
                Role = p.Role,
                SacredSeat = p.SacredSeat,
                DurationMinutes = p.DurationMinutes,
                AllowProbeMode = true,
                ProbeMinutes = p.ProbeMinutes,
                BookingEnabled = true,
                BookingSignal = p.BookingSignal,
                BookingDelayMinutes = p.BookingDelayMinutes,
                FocusGuard = new CtdpFocusGuard
                {
                    Mode = p.FocusGuard.Mode,
                    Categories = new List<string>(p.FocusGuard.Categories),
                    AppKeywords = new List<string>(p.FocusGuard.AppKeywords),
                    GraceSeconds = p.FocusGuard.GraceSeconds
                }
            });
        }

        return state;
    }

    private void EnsureValidLocked()
    {
        _state.Chains ??= new List<CtdpChain>();
        _state.Logs ??= new List<CtdpLogEntry>();
        foreach (var chain in _state.Chains)
        {
            NormalizeChain(chain);
        }

        if (_state.ActiveSession is not null &&
            _state.Chains.All(c => c.Id != _state.ActiveSession.ChainId))
        {
            _state.ActiveSession = null;
        }
    }

    private static void NormalizeChain(CtdpChain chain)
    {
        chain.Id = string.IsNullOrWhiteSpace(chain.Id) ? Guid.NewGuid().ToString("N")[..10] : chain.Id.Trim();
        chain.Name = string.IsNullOrWhiteSpace(chain.Name) ? "未命名任务链" : chain.Name.Trim();
        chain.Icon = string.IsNullOrWhiteSpace(chain.Icon) ? "⛓️" : chain.Icon.Trim();
        chain.UnitType = string.IsNullOrWhiteSpace(chain.UnitType) ? "突击" : chain.UnitType.Trim();
        chain.Role = chain.Role is "elite" or "normal" or "heir" ? chain.Role : "normal";
        chain.DurationMinutes = Math.Clamp(chain.DurationMinutes, 1, 360);
        chain.ProbeMinutes = Math.Clamp(chain.ProbeMinutes, 1, 30);
        chain.BookingDelayMinutes = Math.Clamp(chain.BookingDelayMinutes, 1, 60);
        chain.FocusGuard ??= new CtdpFocusGuard();
        chain.FocusGuard.Mode = chain.FocusGuard.Mode is "off" or "blacklist" or "whitelist"
            ? chain.FocusGuard.Mode
            : "blacklist";
        chain.FocusGuard.Categories ??= new List<string>();
        chain.FocusGuard.AppKeywords ??= new List<string>();
        chain.FocusGuard.GraceSeconds = Math.Clamp(chain.FocusGuard.GraceSeconds, 3, 300);
        chain.Precedents ??= new List<CtdpPrecedent>();
    }

    private void AppendLogLocked(CtdpChain chain, string eventType, string detail)
    {
        _state.Logs.Insert(0, new CtdpLogEntry
        {
            Timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
            ChainId = chain.Id,
            ChainName = chain.Name,
            EventType = eventType,
            Detail = detail
        });

        if (_state.Logs.Count > 120)
        {
            _state.Logs.RemoveRange(120, _state.Logs.Count - 120);
        }
    }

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
