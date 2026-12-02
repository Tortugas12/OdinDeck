using System;
using System.Diagnostics;
using System.IO;
using System.Windows.Controls;
using Playnite.SDK;
using Playnite.SDK.Events;
using Playnite.SDK.Plugins;

namespace OdinDeckPlayniteBridge
{
    public class OdinDeckPlayniteBridgePlugin : GenericPlugin
    {
        private static readonly ILogger Logger = LogManager.GetLogger();
        private readonly object cacheLock = new object();
        private readonly PairingSessionManager pairingSession = new PairingSessionManager();

        private BridgeSettingsViewModel settingsViewModel;
        private LanHttpServer httpServer;
        private LanDiscoveryResponder discoveryResponder;
        private string cachedGamesJson = "[]";
        private int cachedGameCount;

        public override Guid Id { get; } = Guid.Parse("7f8d3c1a-4b92-4e7d-9a05-2e6f0c1d88a1");

        public OdinDeckPlayniteBridgePlugin(IPlayniteAPI api) : base(api)
        {
            settingsViewModel = new BridgeSettingsViewModel(this);
            Properties = new GenericPluginProperties
            {
                HasSettings = true,
            };
        }

        public override void OnApplicationStarted(OnApplicationStartedEventArgs args)
        {
            RefreshCatalogCache();
            PlayniteApi.Database.Games.ItemCollectionChanged += (_, __) => RefreshCatalogCache();
            PlayniteApi.Database.Games.ItemUpdated += (_, __) => RefreshCatalogCache();
            StartServer();
        }

        public override void OnLibraryUpdated(OnLibraryUpdatedEventArgs args)
        {
            RefreshCatalogCache();
        }

        public override void OnApplicationStopped(OnApplicationStoppedEventArgs args)
        {
            httpServer?.Stop();
            httpServer?.Dispose();
            httpServer = null;

            discoveryResponder?.Stop();
            discoveryResponder?.Dispose();
            discoveryResponder = null;
        }

        public void RestartServer()
        {
            StartServer();
        }

        public string RegeneratePairingCode() => pairingSession.Regenerate();

        public string GetFormattedPairingCode() => pairingSession.FormattedCode;

        public DateTime GetPairingExpiryUtc() => pairingSession.ExpiresAtUtc;

        public override ISettings GetSettings(bool firstRunSettings) => settingsViewModel;

        public override UserControl GetSettingsView(bool firstRunSettings) => new SettingsView(settingsViewModel);

        private void StartServer()
        {
            httpServer?.Stop();
            httpServer?.Dispose();
            httpServer = new LanHttpServer(
                settingsProvider: () => settingsViewModel.Settings,
                cachedGamesJsonProvider: GetCachedGamesJson,
                gameCountProvider: () => cachedGameCount,
                coverBytesProvider: ReadCoverBytes,
                installHandler: TriggerInstallOnUiThread,
                launchHandler: TriggerLaunchOnUiThread,
                pairCodeValidator: pairingSession.ValidateCode,
                networkInfoProvider: LanDiscoveryResponder.DetectLocalNetworkInfo,
                playniteVersion: PlayniteApi.ApplicationInfo.ApplicationVersion.ToString());
            httpServer.Start();

            discoveryResponder?.Stop();
            discoveryResponder?.Dispose();
            discoveryResponder = new LanDiscoveryResponder(() => settingsViewModel.Settings.Port);
            discoveryResponder.Start();
        }

        private void RefreshCatalogCache()
        {
            try
            {
                var games = PlayniteApi.Database.Games;
                var json = LibrarySerializer.SerializeGames(games);
                lock (cacheLock)
                {
                    cachedGamesJson = json;
                    cachedGameCount = games.Count;
                }
            }
            catch (Exception ex)
            {
                Logger.Error(ex, "Failed refreshing Playnite catalog cache");
            }
        }

        private string GetCachedGamesJson()
        {
            lock (cacheLock)
            {
                return cachedGamesJson;
            }
        }

        private byte[] ReadCoverBytes(Guid gameId)
        {
            var game = PlayniteApi.Database.Games.Get(gameId);
            if (game == null || string.IsNullOrWhiteSpace(game.CoverImage))
            {
                return null;
            }
            var fullPath = PlayniteApi.Database.GetFullFilePath(game.CoverImage);
            return !string.IsNullOrWhiteSpace(fullPath) && File.Exists(fullPath)
                ? File.ReadAllBytes(fullPath)
                : null;
        }

        private BridgeActionResult TriggerInstallOnUiThread(Guid gameId)
        {
            var game = PlayniteApi.Database.Games.Get(gameId);
            if (game == null)
            {
                return new BridgeActionResult(false, "Game not found");
            }

            PlayniteApi.MainView.UIDispatcher.Invoke(() =>
            {
                if (game.PluginId == LibrarySerializer.SteamLibraryPluginId && !string.IsNullOrWhiteSpace(game.GameId))
                {
                    Process.Start(new ProcessStartInfo($"steam://install/{game.GameId.Trim()}")
                    {
                        UseShellExecute = true,
                    });
                }
                else
                {
                    PlayniteApi.InstallGame(gameId);
                }
            });

            return new BridgeActionResult(true, $"Triggered install for {game.Name}");
        }

        private BridgeActionResult TriggerLaunchOnUiThread(Guid gameId)
        {
            var game = PlayniteApi.Database.Games.Get(gameId);
            if (game == null)
            {
                return new BridgeActionResult(false, "Game not found");
            }

            PlayniteApi.MainView.UIDispatcher.Invoke(() => PlayniteApi.StartGame(gameId));
            return new BridgeActionResult(true, $"Launched {game.Name}");
        }
    }
}
