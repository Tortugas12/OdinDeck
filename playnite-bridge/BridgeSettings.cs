using System;
using System.Collections.Generic;
using System.Security.Cryptography;
using Playnite.SDK;
using Playnite.SDK.Data;

namespace OdinDeckPlayniteBridge
{
    public class BridgeSettings : ObservableObject
    {
        private int port = 47995;
        private string sharedLanToken = GenerateToken();
        private bool allowRemoteInstall = true;
        private bool allowRemoteLaunch = true;
        private string steamBigPictureAppUuid = string.Empty;

        public int Port
        {
            get => port;
            set => SetValue(ref port, value);
        }

        public string SharedLanToken
        {
            get => sharedLanToken;
            set => SetValue(ref sharedLanToken, value);
        }

        public bool AllowRemoteInstall
        {
            get => allowRemoteInstall;
            set => SetValue(ref allowRemoteInstall, value);
        }

        public bool AllowRemoteLaunch
        {
            get => allowRemoteLaunch;
            set => SetValue(ref allowRemoteLaunch, value);
        }

        public string SteamBigPictureAppUuid
        {
            get => steamBigPictureAppUuid;
            set => SetValue(ref steamBigPictureAppUuid, value);
        }

        public static string GenerateToken()
        {
            var bytes = new byte[24];
            using (var rng = RandomNumberGenerator.Create())
            {
                rng.GetBytes(bytes);
            }
            return Convert.ToBase64String(bytes)
                .Replace("+", "")
                .Replace("/", "")
                .Replace("=", "");
        }
    }

    public class BridgeSettingsViewModel : ObservableObject, ISettings
    {
        private readonly OdinDeckPlayniteBridgePlugin plugin;
        private BridgeSettings editingClone;
        private BridgeSettings settings;

        public BridgeSettings Settings
        {
            get => settings;
            set => SetValue(ref settings, value);
        }

        public BridgeSettingsViewModel(OdinDeckPlayniteBridgePlugin plugin)
        {
            this.plugin = plugin;
            var saved = plugin.LoadPluginSettings<BridgeSettings>();
            Settings = saved ?? new BridgeSettings();
            if (string.IsNullOrWhiteSpace(Settings.SharedLanToken))
            {
                Settings.SharedLanToken = BridgeSettings.GenerateToken();
                plugin.SavePluginSettings(Settings);
            }
        }

        public void BeginEdit()
        {
            editingClone = Serialization.GetClone(Settings);
        }

        public void CancelEdit()
        {
            Settings = editingClone;
        }

        public void EndEdit()
        {
            plugin.SavePluginSettings(Settings);
            plugin.RestartServer();
        }

        public bool VerifySettings(out List<string> errors)
        {
            errors = new List<string>();
            if (Settings.Port < 1024 || Settings.Port > 65535)
            {
                errors.Add("Port must be between 1024 and 65535.");
            }
            if (string.IsNullOrWhiteSpace(Settings.SharedLanToken))
            {
                errors.Add("Shared LAN token cannot be empty.");
            }
            return errors.Count == 0;
        }
    }
}
