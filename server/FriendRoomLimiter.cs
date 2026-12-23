using System.Collections.Concurrent;

namespace NineMRoom.Server;

/// <summary>
/// 极轻量的内存级好友房防刷保护：单 IP 每小时最多创建 N 个好友房，
/// 配合全服好友房总量上限，零外部依赖保护轻量服务器 SQLite 不被脚本刷爆。
/// </summary>
public sealed class FriendRoomLimiter
{
    private readonly int _maxPerIpPerHour;
    private readonly int _maxTotalUserRooms;
    private readonly ConcurrentDictionary<string, Queue<long>> _byIp = new(StringComparer.Ordinal);
    private readonly object _gate = new();

    public FriendRoomLimiter(int maxPerIpPerHour = 3, int maxTotalUserRooms = 500)
    {
        _maxPerIpPerHour = Math.Max(1, maxPerIpPerHour);
        _maxTotalUserRooms = Math.Max(10, maxTotalUserRooms);
    }

    public int MaxTotalUserRooms => _maxTotalUserRooms;

    public bool TryAcquire(string ip, int currentUserRoomCount, out string reason)
    {
        if (currentUserRoomCount >= _maxTotalUserRooms)
        {
            reason = "room_capacity_reached";
            return false;
        }

        var key = string.IsNullOrWhiteSpace(ip) ? "unknown" : ip.Trim();
        var nowMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var cutoff = nowMs - 3_600_000L;

        lock (_gate)
        {
            if (_byIp.Count > 2048)
            {
                foreach (var pair in _byIp.ToArray())
                {
                    while (pair.Value.Count > 0 && pair.Value.Peek() < cutoff)
                    {
                        pair.Value.Dequeue();
                    }

                    if (pair.Value.Count == 0)
                    {
                        _byIp.TryRemove(pair.Key, out _);
                    }
                }
            }

            var queue = _byIp.GetOrAdd(key, _ => new Queue<long>());
            while (queue.Count > 0 && queue.Peek() < cutoff)
            {
                queue.Dequeue();
            }

            if (queue.Count >= _maxPerIpPerHour)
            {
                reason = "rate_limited";
                return false;
            }

            queue.Enqueue(nowMs);
            reason = string.Empty;
            return true;
        }
    }
}
