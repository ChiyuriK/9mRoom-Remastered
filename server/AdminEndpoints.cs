namespace NineMRoom.Server;

public static class AdminEndpoints
{
    private const string AdminCookie = "nm_admin";

    public static void MapAdminEndpoints(
        this WebApplication app,
        ServerDatabase database,
        SyncStore syncStore,
        RoomRegistry registry,
        int friendRoomInactiveDays,
        int friendRoomIpLimit,
        int friendRoomMaxTotal)
    {
        AdminRecord? CurrentAdmin(HttpContext context) =>
            database.SessionAdmin(context.Request.Cookies[AdminCookie]);

        app.MapGet("/admin", (HttpContext context) =>
        {
            var admin = CurrentAdmin(context);
            if (admin is null)
            {
                return Results.Content(
                    AdminPage.Login(context.Request.Query["error"]),
                    "text/html; charset=utf-8");
            }

            return Results.Content(
                AdminPage.Rooms(
                    admin,
                    database.ListRooms(),
                    registry.OnlineCount,
                    database.ListAdmins(),
                    registry.OnlineMemberCount,
                    database.GetDatabaseSizeBytes(),
                    syncStore.CountSpaces(),
                    friendRoomInactiveDays,
                    friendRoomIpLimit,
                    friendRoomMaxTotal,
                    context.Request.Query["error"],
                    context.Request.Query["notice"]),
                "text/html; charset=utf-8");
        });

        app.MapPost("/admin/login", async (HttpContext context) =>
        {
            var form = await context.Request.ReadFormAsync();
            var admin = database.Authenticate(
                form["username"].ToString(),
                form["password"].ToString());

            if (admin is null)
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("用户名或密码错误"));
            }

            var token = database.CreateSession(admin.Id);
            var forceSecure = string.Equals(
                Environment.GetEnvironmentVariable("NINEMROOM_COOKIE_SECURE"),
                "1",
                StringComparison.OrdinalIgnoreCase);
            context.Response.Cookies.Append(AdminCookie, token, new CookieOptions
            {
                HttpOnly = true,
                Secure = forceSecure || context.Request.IsHttps,
                SameSite = SameSiteMode.Lax,
                Path = "/",
                Expires = DateTimeOffset.UtcNow.AddHours(12)
            });
            return Results.Redirect("/admin");
        });

        app.MapPost("/admin/logout", (HttpContext context) =>
        {
            database.DeleteSession(context.Request.Cookies[AdminCookie]);
            context.Response.Cookies.Delete(AdminCookie);
            return Results.Redirect("/admin");
        });

        app.MapPost("/admin/rooms/create", async (HttpContext context) =>
        {
            if (CurrentAdmin(context) is null)
            {
                return Results.Redirect("/admin");
            }

            var form = await context.Request.ReadFormAsync();
            var code = form["code"].ToString().Trim().ToLowerInvariant();
            var name = form["name"].ToString().Trim();
            if (code.Length is 0 or > 64 ||
                !code.All(character => char.IsAsciiLetterOrDigit(character) || character == '-') ||
                name.Length is 0 or > 40)
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("房间码或名称不合法"));
            }

            if (!database.CreateRoom(code, name, "server", CurrentAdmin(context)?.Id))
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("房间码已存在"));
            }

            return Results.Redirect("/admin");
        });

        app.MapPost("/admin/rooms/rename", async (HttpContext context) =>
        {
            if (CurrentAdmin(context) is null)
            {
                return Results.Redirect("/admin");
            }

            var form = await context.Request.ReadFormAsync();
            var code = form["code"].ToString().Trim().ToLowerInvariant();
            var name = form["name"].ToString().Trim();
            if (code.Length == 0 || name.Length is 0 or > 40)
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("房间名称需为 1–40 字"));
            }

            if (!database.RenameRoom(code, name))
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("修改房间名称失败"));
            }

            return Results.Redirect("/admin");
        });

        app.MapPost("/admin/rooms/delete", async (HttpContext context) =>
        {
            if (CurrentAdmin(context) is null)
            {
                return Results.Redirect("/admin");
            }

            var form = await context.Request.ReadFormAsync();
            var code = form["code"].ToString().Trim().ToLowerInvariant();
            if (database.DeleteRoom(code))
            {
                await registry.DropRoomAsync(code);
            }

            return Results.Redirect("/admin");
        });

        app.MapPost("/admin/rooms/prune-inactive", async (HttpContext context) =>
        {
            if (CurrentAdmin(context) is null)
            {
                return Results.Redirect("/admin");
            }

            var pruned = database.PruneInactiveUserRooms(friendRoomInactiveDays);
            foreach (var code in pruned)
            {
                await registry.DropRoomAsync(code);
            }

            var msg = pruned.Count > 0
                ? $"已清理 {pruned.Count} 个超过 {friendRoomInactiveDays} 天无活跃的好友自建房"
                : $"当前没有超过 {friendRoomInactiveDays} 天无活跃的好友自建房";
            return Results.Redirect("/admin?notice=" + Uri.EscapeDataString(msg));
        });

        app.MapPost("/admin/admins/create", async (HttpContext context) =>
        {
            var current = CurrentAdmin(context);
            if (current is null)
            {
                return Results.Redirect("/admin");
            }

            if (!current.IsSuper)
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("只有超级管理员可以创建管理员"));
            }

            var form = await context.Request.ReadFormAsync();
            var username = form["username"].ToString().Trim();
            var password = form["password"].ToString();
            if (username.Length is 0 or > 32 ||
                username.Any(char.IsWhiteSpace) ||
                password.Length is < 8 or > 128)
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("用户名需为 1–32 位且不含空格，密码至少 8 位"));
            }

            if (database.CreateAdmin(username, password, isSuper: false) is null)
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("用户名已存在"));
            }

            return Results.Redirect("/admin");
        });

        app.MapPost("/admin/admins/password", async (HttpContext context) =>
        {
            var current = CurrentAdmin(context);
            if (current is null)
            {
                return Results.Redirect("/admin");
            }

            if (!current.IsSuper)
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("只有超级管理员可以修改管理员密码"));
            }

            var form = await context.Request.ReadFormAsync();
            if (!long.TryParse(form["id"].ToString(), out var id))
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("管理员不存在"));
            }

            var password = form["password"].ToString();
            if (password.Length is < 8 or > 128)
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("密码至少 8 位"));
            }

            if (database.AdminById(id) is null || !database.SetAdminPassword(id, password))
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("管理员不存在"));
            }

            return Results.Redirect("/admin");
        });

        app.MapPost("/admin/admins/delete", async (HttpContext context) =>
        {
            var current = CurrentAdmin(context);
            if (current is null)
            {
                return Results.Redirect("/admin");
            }

            if (!current.IsSuper)
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("只有超级管理员可以删除管理员"));
            }

            var form = await context.Request.ReadFormAsync();
            if (!long.TryParse(form["id"].ToString(), out var id))
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("管理员不存在"));
            }

            var target = database.AdminById(id);
            if (target is null)
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("管理员不存在"));
            }

            if (target.IsSuper)
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("超级管理员不能被删除"));
            }

            if (!database.DeleteAdmin(id))
            {
                return Results.Redirect("/admin?error=" + Uri.EscapeDataString("删除管理员失败"));
            }

            return Results.Redirect("/admin");
        });
    }
}
