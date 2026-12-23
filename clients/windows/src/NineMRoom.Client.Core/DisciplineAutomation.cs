using System.Globalization;

namespace NineMRoom.Client.Core;

public sealed class DisciplineAutomation
{
    private string? _lastOffendingKey;
    private int _offendingSeconds;
    private bool _triggeredForCurrentStreak;

    public void ResetFocusGuardStreak()
    {
        _lastOffendingKey = null;
        _offendingSeconds = 0;
        _triggeredForCurrentStreak = false;
    }

    /// <summary>
    /// 每秒调用一次：检测当前前台应用是否触犯活跃 CTDP 主链的专注监考规则。
    /// </summary>
    public CtdpViolationEvent? EvaluateCtdpFocusGuard(CtdpState state, UsageSample? currentSample)
    {
        if (state.ActiveSession is not { Phase: "focus" } session || currentSample is null)
        {
            ResetFocusGuardStreak();
            return null;
        }

        var chain = state.Chains.FirstOrDefault(c => c.Id == session.ChainId);
        if (chain is null || chain.FocusGuard.Mode == "off")
        {
            ResetFocusGuardStreak();
            return null;
        }

        // 本机 9mRoom 客户端本身永远不触发违规
        if (string.Equals(currentSample.AppId, "9mroom", StringComparison.OrdinalIgnoreCase) ||
            string.Equals(currentSample.AppId, "ninemroom", StringComparison.OrdinalIgnoreCase) ||
            currentSample.AppId.Contains("ninemroom", StringComparison.OrdinalIgnoreCase))
        {
            ResetFocusGuardStreak();
            return null;
        }

        // 尊重本链「下必为例」判例法典
        if (chain.Precedents.Any(p =>
                !string.IsNullOrWhiteSpace(p.AllowedAppId) &&
                string.Equals(p.AllowedAppId, currentSample.AppId, StringComparison.OrdinalIgnoreCase)))
        {
            ResetFocusGuardStreak();
            return null;
        }

        var isOffending = IsSampleOffending(chain.FocusGuard, currentSample);
        if (!isOffending)
        {
            ResetFocusGuardStreak();
            return null;
        }

        var key = $"{chain.Id}:{currentSample.AppId.ToLowerInvariant()}";
        if (!string.Equals(_lastOffendingKey, key, StringComparison.Ordinal))
        {
            _lastOffendingKey = key;
            _offendingSeconds = 1;
            _triggeredForCurrentStreak = false;
        }
        else
        {
            _offendingSeconds++;
        }

        if (_offendingSeconds >= Math.Max(3, chain.FocusGuard.GraceSeconds) && !_triggeredForCurrentStreak)
        {
            _triggeredForCurrentStreak = true;
            return new CtdpViolationEvent(
                chain.Id,
                chain.Name,
                currentSample.AppId,
                string.IsNullOrWhiteSpace(currentSample.AppName) ? currentSample.AppId : currentSample.AppName,
                currentSample.Category,
                _offendingSeconds);
        }

        return null;
    }

    /// <summary>
    /// 基于 Phase 1 本地屏幕时间账本，评估每条启用了自动规则的 RSIP 国策节点。
    /// </summary>
    public Dictionary<string, RsipRuleEvaluation> EvaluateRsipRules(
        RsipState state,
        UsageDatabase database,
        DateTimeOffset now,
        out List<RsipViolationAlert> newlyViolatedAlerts)
    {
        newlyViolatedAlerts = new List<RsipViolationAlert>();
        var evaluations = new Dictionary<string, RsipRuleEvaluation>(StringComparer.Ordinal);
        var localNow = now.ToLocalTime();
        var today = localNow.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        var yesterday = localNow.AddDays(-1).ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
        var todayStart = new DateTimeOffset(localNow.Year, localNow.Month, localNow.Day, 0, 0, 0, localNow.Offset);
        var todayStartMs = todayStart.ToUnixTimeMilliseconds();
        var nowMs = localNow.ToUnixTimeMilliseconds();

        var recentSessions = new List<UsageSessionRecord>();
        recentSessions.AddRange(database.GetSessionsForDate(yesterday));
        recentSessions.AddRange(database.GetSessionsForDate(today));
        recentSessions.Sort((a, b) => a.StartTs.CompareTo(b.StartTs));

        foreach (var node in state.Nodes)
        {
            var rule = node.Rule;
            if (rule is null || !rule.Enabled || rule.Kind == "none")
            {
                evaluations[node.Id] = new RsipRuleEvaluation(node.Id, "none", 0, 0, "手动国策");
                continue;
            }

            Func<UsageSessionRecord, bool> matcher = rec => MatchesRule(rule, rec.Category, rec.AppId, rec.AppName);

            switch (rule.Kind)
            {
                case "time_window_ban":
                {
                    var observed = QueryTimeWindowSeconds(database, todayStart, localNow, rule.StartMinute, rule.EndMinute, matcher);
                    var limit = Math.Max(1, rule.GraceSeconds);
                    var violated = observed > limit;
                    var status = violated ? "violated" : (observed > 0 ? "warning" : "safe");
                    var windowText = $"{DisciplinePresets.FormatMinuteOfDay(rule.StartMinute)}–{DisciplinePresets.FormatMinuteOfDay(rule.EndMinute)}";
                    var summary = violated
                        ? $"时段 {windowText} 内检测到违规 {FormatDuration(observed)}（宽限 {limit}s）"
                        : $"时段禁令 {windowText} · 今日合规";

                    evaluations[node.Id] = new RsipRuleEvaluation(node.Id, status, observed, limit, summary);
                    if (violated)
                    {
                        newlyViolatedAlerts.Add(new RsipViolationAlert
                        {
                            NodeId = node.Id,
                            NodeTitle = node.Title,
                            Date = today,
                            Reason = summary,
                            ObservedSeconds = observed,
                            DetectedAt = nowMs
                        });
                    }

                    break;
                }

                case "post_unlock_ban":
                {
                    var wakeStartMin = Math.Clamp(rule.WakeWindowStartMinute, 0, 12 * 60);
                    var minSleepGapMin = Math.Clamp(rule.MinSleepGapMinutes <= 0 ? 180 : rule.MinSleepGapMinutes, 30, 600);
                    var wakeStartText = DisciplinePresets.FormatMinuteOfDay(wakeStartMin);
                    var wakeAtMs = DetectMorningWakeMs(recentSessions, todayStart, localNow, wakeStartMin, minSleepGapMin);
                    if (!wakeAtMs.HasValue)
                    {
                        var waitingHint = nowMs < todayStart.AddMinutes(wakeStartMin).ToUnixTimeMilliseconds()
                            ? $"待 {wakeStartText} 后识别今日醒来"
                            : $"醒后 {rule.PostUnlockMinutes}m 禁令（{wakeStartText}起算）· 待唤醒";
                        evaluations[node.Id] = new RsipRuleEvaluation(node.Id, "safe", 0, rule.GraceSeconds, waitingHint);
                        break;
                    }

                    var wakeClock = DateTimeOffset.FromUnixTimeMilliseconds(wakeAtMs.Value).ToLocalTime().ToString("HH:mm", CultureInfo.InvariantCulture);
                    var windowEndMs = Math.Min(nowMs, wakeAtMs.Value + rule.PostUnlockMinutes * 60_000L);
                    var observed = database.QueryRangeSeconds(wakeAtMs.Value, windowEndMs, matcher);
                    var limit = Math.Max(1, rule.GraceSeconds);
                    var violated = observed > limit;
                    var status = violated ? "violated" : (observed > 0 ? "warning" : "safe");
                    var summary = violated
                        ? $"醒来 {wakeClock} 后 {rule.PostUnlockMinutes}m 内违规使用 {FormatDuration(observed)}"
                        : $"醒来 {wakeClock} · 前 {rule.PostUnlockMinutes}m 禁令合规";

                    evaluations[node.Id] = new RsipRuleEvaluation(node.Id, status, observed, limit, summary);
                    if (violated)
                    {
                        newlyViolatedAlerts.Add(new RsipViolationAlert
                        {
                            NodeId = node.Id,
                            NodeTitle = node.Title,
                            Date = today,
                            Reason = summary,
                            ObservedSeconds = observed,
                            DetectedAt = nowMs
                        });
                    }

                    break;
                }

                case "daily_category_cap":
                {
                    var observed = database.QueryRangeSeconds(todayStartMs, nowMs, matcher);
                    var capSec = Math.Max(60L, rule.DailyCapMinutes * 60L);
                    var hardLimit = capSec + Math.Max(0, rule.GraceSeconds);
                    var violated = observed > hardLimit;
                    var warning = !violated && observed >= (long)(capSec * 0.8);
                    var status = violated ? "violated" : (warning ? "warning" : "safe");
                    var summary = $"今日已用 {FormatDuration(observed)} / 上限 {rule.DailyCapMinutes}m";

                    evaluations[node.Id] = new RsipRuleEvaluation(node.Id, status, observed, capSec, summary);
                    if (violated)
                    {
                        newlyViolatedAlerts.Add(new RsipViolationAlert
                        {
                            NodeId = node.Id,
                            NodeTitle = node.Title,
                            Date = today,
                            Reason = $"超出每日上限：{FormatDuration(observed)} > {rule.DailyCapMinutes}m",
                            ObservedSeconds = observed,
                            DetectedAt = nowMs
                        });
                    }

                    break;
                }
            }
        }

        return evaluations;
    }

    private static long? DetectMorningWakeMs(
        IReadOnlyList<UsageSessionRecord> sessions,
        DateTimeOffset todayStart,
        DateTimeOffset localNow,
        int wakeStartMinute,
        int minSleepGapMinutes)
    {
        var nowMs = localNow.ToUnixTimeMilliseconds();
        var wakeBoundaryMs = todayStart.AddMinutes(wakeStartMinute).ToUnixTimeMilliseconds();
        if (nowMs < wakeBoundaryMs)
        {
            return null;
        }

        // 动态睡眠检测：优先寻找凌晨起算点后、距上一次活动间隔 >= minSleepGapMinutes 的“长睡后首活动”
        var scanFromMs = todayStart.AddHours(-4).ToUnixTimeMilliseconds();
        var dynamicCutoffMs = todayStart.AddHours(15).ToUnixTimeMilliseconds();
        var minGapMs = minSleepGapMinutes * 60_000L;

        long prevEndMs = 0;
        long? dynamicWakeMs = null;
        long? firstAfterBoundaryMs = null;

        foreach (var s in sessions)
        {
            if (s.EndTs < scanFromMs || s.StartTs > nowMs)
            {
                continue;
            }

            if (s.StartTs >= wakeBoundaryMs && !firstAfterBoundaryMs.HasValue)
            {
                firstAfterBoundaryMs = s.StartTs;
            }

            if (prevEndMs > 0 &&
                s.StartTs >= wakeBoundaryMs &&
                s.StartTs <= dynamicCutoffMs &&
                s.StartTs - prevEndMs >= minGapMs)
            {
                dynamicWakeMs = s.StartTs;
            }

            if (s.EndTs > prevEndMs)
            {
                prevEndMs = s.EndTs;
            }
        }

        return dynamicWakeMs ?? firstAfterBoundaryMs;
    }

    private static long QueryTimeWindowSeconds(
        UsageDatabase database,
        DateTimeOffset todayStart,
        DateTimeOffset now,
        int startMinute,
        int endMinute,
        Func<UsageSessionRecord, bool> matcher)
    {
        var nowMs = now.ToUnixTimeMilliseconds();
        if (startMinute == endMinute)
        {
            return 0;
        }

        if (startMinute < endMinute)
        {
            var s = todayStart.AddMinutes(startMinute).ToUnixTimeMilliseconds();
            var e = Math.Min(nowMs, todayStart.AddMinutes(endMinute).ToUnixTimeMilliseconds());
            return database.QueryRangeSeconds(s, e, matcher);
        }

        // 跨午夜时段（如 23:30–07:00）：检查「昨晚 startMinute → 今晨 endMinute」以及「今晚 startMinute → now」
        var overnightStart = todayStart.AddDays(-1).AddMinutes(startMinute).ToUnixTimeMilliseconds();
        var overnightEnd = Math.Min(nowMs, todayStart.AddMinutes(endMinute).ToUnixTimeMilliseconds());
        var total = database.QueryRangeSeconds(overnightStart, overnightEnd, matcher);

        var tonightStart = todayStart.AddMinutes(startMinute).ToUnixTimeMilliseconds();
        if (nowMs > tonightStart)
        {
            total += database.QueryRangeSeconds(tonightStart, nowMs, matcher);
        }

        return total;
    }

    private static bool IsSampleOffending(CtdpFocusGuard guard, UsageSample sample)
    {
        var matchesTarget = MatchesList(guard.Categories, guard.AppKeywords, sample.Category, sample.AppId, sample.AppName);
        return guard.Mode switch
        {
            "blacklist" => matchesTarget,
            "whitelist" => !matchesTarget,
            _ => false
        };
    }

    private static bool MatchesRule(RsipAutomationRule rule, string category, string appId, string appName) =>
        MatchesList(rule.Categories, rule.AppKeywords, category, appId, appName);

    private static bool MatchesList(
        List<string> categories,
        List<string> keywords,
        string category,
        string appId,
        string appName)
    {
        var catMatched = categories.Any(c => string.Equals(c, category, StringComparison.OrdinalIgnoreCase));
        if (catMatched)
        {
            return true;
        }

        if (keywords.Count == 0)
        {
            return false;
        }

        foreach (var raw in keywords)
        {
            var kw = raw?.Trim();
            if (string.IsNullOrEmpty(kw))
            {
                continue;
            }

            if (appId.Contains(kw, StringComparison.OrdinalIgnoreCase) ||
                appName.Contains(kw, StringComparison.OrdinalIgnoreCase))
            {
                return true;
            }
        }

        return false;
    }

    public static string FormatDuration(long seconds)
    {
        if (seconds < 60)
        {
            return $"{seconds}s";
        }

        var h = seconds / 3600;
        var m = (seconds % 3600) / 60;
        return h > 0 ? $"{h}h {m}m" : $"{m}m";
    }
}
