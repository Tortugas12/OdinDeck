using System;
using System.Collections.Generic;
using System.Linq;
using Playnite.SDK.Data;
using Playnite.SDK.Models;

namespace OdinDeckPlayniteBridge
{
    public class BridgeGamePayload
    {
        public string id { get; set; }
        public string name { get; set; }
        public bool isInstalled { get; set; }
        public bool isInstalling { get; set; }
        public string lastActivity { get; set; }
        public ulong playCount { get; set; }
        public ulong playtimeSeconds { get; set; }
        public string source { get; set; }
        public List<string> platforms { get; set; }
        public string steamAppId { get; set; }
        public string controllerSupport { get; set; }
        public List<string> rawFeatures { get; set; }
        public bool hasCover { get; set; }
        public string updatedAt { get; set; }
    }

    public static class LibrarySerializer
    {
        public static readonly Guid SteamLibraryPluginId = new Guid("cb91dfc9-b977-43bf-8e70-55f46e410fab");

        public static string SerializeGames(IEnumerable<Game> games)
        {
            var list = games
                .Where(g => g != null && !g.Hidden)
                .Select(MapGame)
                .ToList();
            return Serialization.ToJson(list);
        }

        public static BridgeGamePayload MapGame(Game game)
        {
            var features = game.Features != null
                ? game.Features.Select(f => f.Name).Where(n => !string.IsNullOrWhiteSpace(n)).ToList()
                : new List<string>();

            var platforms = game.Platforms != null
                ? game.Platforms.Select(p => p.Name).Where(n => !string.IsNullOrWhiteSpace(n)).ToList()
                : new List<string>();

            string steamAppId = null;
            if (game.PluginId == SteamLibraryPluginId && !string.IsNullOrWhiteSpace(game.GameId))
            {
                steamAppId = game.GameId.Trim();
            }

            return new BridgeGamePayload
            {
                id = game.Id.ToString("D").ToUpperInvariant(),
                name = game.Name ?? string.Empty,
                isInstalled = game.IsInstalled,
                isInstalling = game.IsInstalling,
                lastActivity = game.LastActivity?.ToUniversalTime().ToString("o"),
                playCount = game.PlayCount,
                playtimeSeconds = game.Playtime,
                source = game.Source?.Name ?? (steamAppId != null ? "Steam" : "PC"),
                platforms = platforms,
                steamAppId = steamAppId,
                controllerSupport = NormalizeControllerSupport(features),
                rawFeatures = features,
                hasCover = !string.IsNullOrWhiteSpace(game.CoverImage),
                updatedAt = (game.Modified ?? DateTime.UtcNow).ToUniversalTime().ToString("o"),
            };
        }

        public static string NormalizeControllerSupport(IEnumerable<string> rawFeatures)
        {
            var foundPartial = false;
            foreach (var raw in rawFeatures ?? Enumerable.Empty<string>())
            {
                var norm = (raw ?? string.Empty).Trim().ToLowerInvariant();
                if (norm.Contains("full controller") || norm == "controller support" || norm == "gamepad")
                {
                    return "FULL";
                }
                if (norm.Contains("partial controller") || norm.Contains("partial gamepad"))
                {
                    foundPartial = true;
                }
            }
            return foundPartial ? "PARTIAL" : "UNKNOWN";
        }
    }
}
