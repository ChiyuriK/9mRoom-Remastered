using System.IO;
using System.Text.Json;

namespace NineMRoom.Client.App;

public sealed class AppSettings
{
    public const string DefaultServerBase = "https://9mroom.patchouli.work";

    public string ServerBase { get; set; } = DefaultServerBase;
    public string Room { get; set; } = "demo";
    public string RoomName { get; set; } = string.Empty;
    public string HomeRoom { get; set; } = string.Empty;
    public string Name { get; set; } = Environment.UserName;
    public string ClientId { get; set; } = string.Empty;
    public bool AutoStart { get; set; }
    public string Theme { get; set; } = "system";
    public string ThemePreset { get; set; } = "sakura";
    public bool DynamicWallpaperColor { get; set; }
    public string RsipTheme { get; set; } = "parchment";
    public bool DisciplineGuideDismissed { get; set; }
    public string ImmersiveBgMode { get; set; } = "twilight";
    public string ImmersiveCustomImagePath { get; set; } = string.Empty;
    public int ImmersiveDimPercent { get; set; } = 35;
    public int ImmersiveBlurPx { get; set; } = 4;
    public string AppIcon { get; set; } = "standard";
    public string BackgroundImagePath { get; set; } = string.Empty;
    public double BackgroundOpacity { get; set; } = 0.24;
    public double BackgroundBlur { get; set; } = 10;
    public bool CloseToTray { get; set; } = true;
    public bool NavRailCollapsed { get; set; }
    public bool CloseToTrayHintShown { get; set; }
    public bool AutoConnect { get; set; } = true;
    public bool ShareMusic { get; set; } = true;
    public string MediaSourceFilter { get; set; } = string.Empty;
    public bool ShareWindowTitles { get; set; }
    public string TitleWhitelistJson { get; set; } = string.Empty;
    public bool NotifyOnClose { get; set; } = true;
    public bool NotifyRoomEvents { get; set; } = true;
    public bool NotifyRoomChat { get; set; }
    public string TodoText { get; set; } = string.Empty;
    public string TodosJson { get; set; } = string.Empty;
    public string StatusLayoutJson { get; set; } = string.Empty;
    public string AppTemplatesJson { get; set; } = string.Empty;
    public string AppRulesJson { get; set; } = string.Empty;
    public string AppCategoriesJson { get; set; } = string.Empty;
    public string AppSortMode { get; set; } = "recent";
    public bool StatsEnabled { get; set; } = true;
    public string StatsHistoryJson { get; set; } = string.Empty;
    public int DailyGoalMinutes { get; set; } = 120;
    public bool UsageTrackingEnabled { get; set; } = true;
    public string SyncServerBase { get; set; } = string.Empty;
    public string SyncKey { get; set; } = string.Empty;
    public bool SyncUsageEnabled { get; set; } = true;
    public bool SyncTodosEnabled { get; set; } = true;
    public bool SyncCtdpEnabled { get; set; } = true;
    public bool SyncRsipEnabled { get; set; } = true;

    public string GetEffectiveSyncServerBase() =>
        string.IsNullOrWhiteSpace(SyncServerBase) ? ServerBase : SyncServerBase.Trim();
    public bool UsageShowMerged { get; set; } = true;
    public int TimerFocusMinutes { get; set; } = 25;
    public int TimerBreakMinutes { get; set; } = 5;
    public bool TimerCycleEnabled { get; set; }
    public bool CommandEnabled { get; set; }
    public string CommandExpression { get; set; } = string.Empty;
    public bool OverlayEnabled { get; set; } = true;
    public bool OverlayClickThrough { get; set; }
    public string OverlayPreset { get; set; } = "theme";
    public string OverlayThemeJson { get; set; } = string.Empty;
    public double? OverlayLeft { get; set; }
    public double? OverlayTop { get; set; }
    public double? OverlayBottom { get; set; }
    public string RecentServersJson { get; set; } = string.Empty;
    public string RecentRoomsJson { get; set; } = string.Empty;
    public string FriendRoomOwnerTokensJson { get; set; } = string.Empty;
    public bool HotkeyTimerEnabled { get; set; } = true;
    public string HotkeyTimerGesture { get; set; } = "Ctrl+Alt+Shift+T";
    public bool HotkeyOverlayEnabled { get; set; } = true;
    public string HotkeyOverlayGesture { get; set; } = "Ctrl+Alt+H";
    public bool StudyAppReminderEnabled { get; set; } = true;
}

public static class SettingsStore
{
    public const string AppFolderName = "9mRoom-Remastered";
    private const string LegacyFolderName = "9mRoom";
    private const string MigrationMarker = ".migrated-from-legacy";

    private static readonly JsonSerializerOptions Json = new() { WriteIndented = true };
    private static readonly Dictionary<string, bool> WritableDirectories = new(StringComparer.OrdinalIgnoreCase);

    public static string CurrentPath { get; private set; } = string.Empty;

    public static event Action<bool>? Saved;

    /// <summary>
    /// 首次从旧版 9mRoom 升级到隔离目录 9mRoom-Remastered 时，自动复制旧配置、统计与自律数据，
    /// 同时重置 ClientId，确保原版与 Remastered 双开进同一房间时互不顶号。
    /// </summary>
    public static void MigrateLegacyDataIfNeeded()
    {
        try
        {
            var appData = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
            var localAppData = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            if (string.IsNullOrEmpty(appData))
            {
                return;
            }

            var targetRoaming = Path.Combine(appData, AppFolderName);
            var targetSettings = Path.Combine(targetRoaming, "settings.json");
            var markerPath = Path.Combine(targetRoaming, MigrationMarker);
            if (File.Exists(markerPath) || File.Exists(targetSettings))
            {
                return;
            }

            var legacyRoaming = Path.Combine(appData, LegacyFolderName);
            var legacyLocal = string.IsNullOrEmpty(localAppData)
                ? string.Empty
                : Path.Combine(localAppData, LegacyFolderName);
            var targetLocal = string.IsNullOrEmpty(localAppData)
                ? string.Empty
                : Path.Combine(localAppData, AppFolderName);

            var hasLegacyRoaming = Directory.Exists(legacyRoaming);
            var hasLegacyLocal = !string.IsNullOrEmpty(legacyLocal) && Directory.Exists(legacyLocal);
            if (!hasLegacyRoaming && !hasLegacyLocal)
            {
                return;
            }

            Directory.CreateDirectory(targetRoaming);

            if (hasLegacyRoaming)
            {
                foreach (var file in Directory.GetFiles(legacyRoaming))
                {
                    var name = Path.GetFileName(file);
                    if (name.Equals(".write-test", StringComparison.OrdinalIgnoreCase))
                    {
                        continue;
                    }

                    CopyFileShared(file, Path.Combine(targetRoaming, name));
                }
            }

            if (hasLegacyLocal && !string.IsNullOrEmpty(targetLocal))
            {
                foreach (var sub in new[] { "avatar", "wallpapers", "icons" })
                {
                    var srcSub = Path.Combine(legacyLocal, sub);
                    if (!Directory.Exists(srcSub))
                    {
                        continue;
                    }

                    var dstSub = Path.Combine(targetLocal, sub);
                    Directory.CreateDirectory(dstSub);
                    foreach (var file in Directory.GetFiles(srcSub))
                    {
                        CopyFileShared(file, Path.Combine(dstSub, Path.GetFileName(file)));
                    }
                }
            }

            if (File.Exists(targetSettings))
            {
                try
                {
                    var migrated = JsonSerializer.Deserialize<AppSettings>(File.ReadAllText(targetSettings));
                    if (migrated is not null)
                    {
                        // 必须生成新的 ClientId，防止与原版 9mRoom 双开时在房间里互踢
                        migrated.ClientId = Guid.NewGuid().ToString("n")[..16];

                        if (!string.IsNullOrWhiteSpace(migrated.BackgroundImagePath) &&
                            !string.IsNullOrEmpty(legacyLocal) &&
                            !string.IsNullOrEmpty(targetLocal))
                        {
                            var legacyWallDir = Path.Combine(legacyLocal, "wallpapers");
                            if (migrated.BackgroundImagePath.StartsWith(legacyWallDir, StringComparison.OrdinalIgnoreCase))
                            {
                                var candidateWall = Path.Combine(
                                    targetLocal,
                                    "wallpapers",
                                    Path.GetFileName(migrated.BackgroundImagePath));
                                if (File.Exists(candidateWall))
                                {
                                    migrated.BackgroundImagePath = candidateWall;
                                }
                            }
                        }

                        File.WriteAllText(targetSettings, JsonSerializer.Serialize(migrated, Json));
                    }
                }
                catch
                {
                    // 保留已复制的原始配置
                }
            }

            File.WriteAllText(markerPath, DateTimeOffset.UtcNow.ToString("O"));
        }
        catch
        {
            // 迁移失败不应阻塞正常启动
        }
    }

    private static void CopyFileShared(string sourcePath, string destPath)
    {
        try
        {
            if (File.Exists(destPath))
            {
                return;
            }

            using var src = new FileStream(sourcePath, FileMode.Open, FileAccess.Read, FileShare.ReadWrite);
            using var dst = new FileStream(destPath, FileMode.CreateNew, FileAccess.Write, FileShare.None);
            src.CopyTo(dst);
        }
        catch
        {
            // 单文件占用或不可读时跳过
        }
    }

    public static AppSettings Load()
    {
        foreach (var path in Candidates())
        {
            try
            {
                var directory = Path.GetDirectoryName(path);
                if (string.IsNullOrEmpty(directory) || !CanWriteDirectory(directory))
                {
                    continue;
                }

                if (!File.Exists(path))
                {
                    continue;
                }

                var settings = JsonSerializer.Deserialize<AppSettings>(File.ReadAllText(path));
                if (settings is not null)
                {
                    if (string.IsNullOrWhiteSpace(settings.ServerBase))
                    {
                        settings.ServerBase = AppSettings.DefaultServerBase;
                    }
                    CurrentPath = path;
                    return settings;
                }
            }
            catch
            {
                // 损坏的配置直接跳过，使用默认值
            }
        }

        return new AppSettings();
    }

    public static void Save(AppSettings settings, bool notify = true)
    {
        var saved = false;

        foreach (var path in Candidates())
        {
            try
            {
                var directory = Path.GetDirectoryName(path);
                if (string.IsNullOrEmpty(directory) || !CanWriteDirectory(directory))
                {
                    continue;
                }

                Directory.CreateDirectory(directory);
                File.WriteAllText(path, JsonSerializer.Serialize(settings, Json));
                CurrentPath = path;
                saved = true;
                break;
            }
            catch
            {
                // 尝试下一个候选位置
            }
        }

        if (notify)
        {
            Saved?.Invoke(saved);
        }
    }

    private static bool CanWriteDirectory(string directory)
    {
        if (WritableDirectories.TryGetValue(directory, out var cached))
        {
            return cached;
        }

        try
        {
            Directory.CreateDirectory(directory);
            var probe = Path.Combine(directory, ".write-test");
            File.WriteAllText(probe, string.Empty);
            File.Delete(probe);
            WritableDirectories[directory] = true;
            return true;
        }
        catch
        {
            WritableDirectories[directory] = false;
            return false;
        }
    }

    public static string GetDataDirectory()
    {
        if (!string.IsNullOrEmpty(CurrentPath))
        {
            var dir = Path.GetDirectoryName(CurrentPath);
            if (!string.IsNullOrEmpty(dir))
            {
                return dir;
            }
        }

        foreach (var path in Candidates())
        {
            var directory = Path.GetDirectoryName(path);
            if (!string.IsNullOrEmpty(directory) && CanWriteDirectory(directory))
            {
                return directory;
            }
        }

        return AppContext.BaseDirectory;
    }

    private static IEnumerable<string> Candidates()
    {
        var appData = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
        if (!string.IsNullOrEmpty(appData))
        {
            yield return Path.Combine(appData, AppFolderName, "settings.json");
        }

        var localAppData = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
        if (!string.IsNullOrEmpty(localAppData))
        {
            yield return Path.Combine(localAppData, AppFolderName, "settings.json");
        }

        yield return Path.Combine(AppContext.BaseDirectory, "settings.json");
    }
}
