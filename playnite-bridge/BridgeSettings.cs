using System;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using Playnite.SDK;
using Playnite.SDK.Data;

namespace OdinDeckPlayniteBridge
{
    public sealed class PairingSessionManager
    {
        private const int MaxFailedAttempts = 5;
        private static readonly TimeSpan CodeLifetime = TimeSpan.FromMinutes(10);

        private readonly object syncLock = new object();
        private string currentCode;
        private DateTime expiresAtUtc;
        private int failedAttempts;

        public PairingSessionManager()
        {
            currentCode = string.Empty;
            expiresAtUtc = DateTime.MinValue;
            failedAttempts = 0;
        }

        public string CurrentCode
        {
            get
            {
                lock (syncLock)
                {
                    return currentCode;
                }
            }
        }

        public string FormattedCode
        {
            get
            {
                var raw = CurrentCode;
                if (string.IsNullOrEmpty(raw))
                {
                    return "Closed (click Pair)";
                }
                return raw.Length == 6 ? $"{raw.Substring(0, 3)}-{raw.Substring(3, 3)}" : raw;
            }
        }

        public DateTime ExpiresAtUtc
        {
            get
            {
                lock (syncLock)
                {
                    return expiresAtUtc;
                }
            }
        }

        public string Regenerate()
        {
            lock (syncLock)
            {
                currentCode = GenerateSixDigitCode();
                expiresAtUtc = DateTime.UtcNow.Add(CodeLifetime);
                failedAttempts = 0;
                return currentCode;
            }
        }

        public BridgeActionResult ValidateCode(string submittedCode)
        {
            lock (syncLock)
            {
                if (string.IsNullOrEmpty(currentCode))
                {
                    return new BridgeActionResult(false, "Pairing is closed. Click Pair New Device in Playnite settings.");
                }
                if (failedAttempts >= MaxFailedAttempts)
                {
                    return new BridgeActionResult(false, "Too many failed pairing attempts. Generate a new code in Playnite.");
                }
                if (DateTime.UtcNow > expiresAtUtc)
                {
                    return new BridgeActionResult(false, "Pairing code expired. Generate a new code in Playnite.");
                }

                var normalized = NormalizeCode(submittedCode);
                if (string.IsNullOrEmpty(normalized) || !string.Equals(normalized, currentCode, StringComparison.Ordinal))
                {
                    failedAttempts++;
                    return new BridgeActionResult(false, "Invalid 6-digit pairing code.");
                }

                currentCode = string.Empty;
                expiresAtUtc = DateTime.MinValue;
                failedAttempts = 0;
                return new BridgeActionResult(true, "Paired successfully.");
            }
        }

        private static string NormalizeCode(string raw)
        {
            if (string.IsNullOrWhiteSpace(raw))
            {
                return string.Empty;
            }
            var chars = new List<char>(6);
            foreach (var ch in raw)
            {
                if (char.IsDigit(ch))
                {
                    chars.Add(ch);
                }
            }
            return new string(chars.ToArray());
        }

        private static string GenerateSixDigitCode()
        {
            var bytes = new byte[4];
            using (var rng = RandomNumberGenerator.Create())
            {
                rng.GetBytes(bytes);
            }
            var value = BitConverter.ToUInt32(bytes, 0) % 1000000;
            return value.ToString("D6");
        }
    }

    public class BridgeSettings : ObservableObject
    {
        private const string DpapiPrefix = "dpapi:";

        private int port = 47995;
        private string sharedLanToken = string.Empty;
        private string protectedSharedLanToken = string.Empty;
        private bool allowRemoteInstall = true;
        private bool allowRemoteLaunch = true;
        private bool allowRemoteInput = false;
        private string steamBigPictureAppUuid = string.Empty;

        public int Port
        {
            get => port;
            set => SetValue(ref port, value);
        }

        [DontSerialize]
        public string SharedLanToken
        {
            get => sharedLanToken;
            set
            {
                var normalized = value ?? string.Empty;
                if (!string.Equals(sharedLanToken, normalized, StringComparison.Ordinal))
                {
                    SetValue(ref sharedLanToken, normalized);
                    protectedSharedLanToken = ProtectToken(normalized);
                }
            }
        }

        public string ProtectedSharedLanToken
        {
            get
            {
                if (string.IsNullOrEmpty(protectedSharedLanToken) && !string.IsNullOrEmpty(sharedLanToken))
                {
                    protectedSharedLanToken = ProtectToken(sharedLanToken);
                }
                return protectedSharedLanToken;
            }
            set
            {
                protectedSharedLanToken = value ?? string.Empty;
                var unprotected = UnprotectToken(protectedSharedLanToken);
                SetValue(ref sharedLanToken, unprotected);
            }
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

        public bool AllowRemoteInput
        {
            get => allowRemoteInput;
            set => SetValue(ref allowRemoteInput, value);
        }

        public string SteamBigPictureAppUuid
        {
            get => steamBigPictureAppUuid;
            set => SetValue(ref steamBigPictureAppUuid, value);
        }

        public static string ProtectToken(string plainToken)
        {
            if (string.IsNullOrWhiteSpace(plainToken))
            {
                return string.Empty;
            }
            var bytes = Encoding.UTF8.GetBytes(plainToken);
            var protectedBytes = ProtectedData.Protect(bytes, null, DataProtectionScope.CurrentUser);
            return DpapiPrefix + Convert.ToBase64String(protectedBytes);
        }

        public static string UnprotectToken(string storedToken)
        {
            if (string.IsNullOrWhiteSpace(storedToken))
            {
                return string.Empty;
            }
            if (storedToken.StartsWith(DpapiPrefix, StringComparison.Ordinal))
            {
                try
                {
                    var cipherBytes = Convert.FromBase64String(storedToken.Substring(DpapiPrefix.Length));
                    var plainBytes = ProtectedData.Unprotect(cipherBytes, null, DataProtectionScope.CurrentUser);
                    return Encoding.UTF8.GetString(plainBytes);
                }
                catch
                {
                    return string.Empty;
                }
            }
            return storedToken;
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

    internal sealed class LegacyBridgeSettings
    {
        public string SharedLanToken { get; set; }
    }

    public class BridgeSettingsViewModel : ObservableObject, ISettings
    {
        private readonly OdinDeckPlayniteBridgePlugin plugin;
        private BridgeSettings editingClone;
        private BridgeSettings settings;
        private string pairingCodeDisplay = string.Empty;
        private string pairingCodeExpiryText = string.Empty;
        private string detectedLanIp = string.Empty;
        private string detectedTailscaleIp = string.Empty;
        private string detectedMacAddress = string.Empty;
        private string firewallStatusText = string.Empty;

        public BridgeSettings Settings
        {
            get => settings;
            set => SetValue(ref settings, value);
        }

        public string PairingCodeDisplay
        {
            get => pairingCodeDisplay;
            set => SetValue(ref pairingCodeDisplay, value);
        }

        public string PairingCodeExpiryText
        {
            get => pairingCodeExpiryText;
            set => SetValue(ref pairingCodeExpiryText, value);
        }

        public string DetectedLanIp
        {
            get => detectedLanIp;
            set => SetValue(ref detectedLanIp, value);
        }

        public string DetectedTailscaleIp
        {
            get => detectedTailscaleIp;
            set => SetValue(ref detectedTailscaleIp, value);
        }

        public string DetectedMacAddress
        {
            get => detectedMacAddress;
            set => SetValue(ref detectedMacAddress, value);
        }

        public string FirewallStatusText
        {
            get => firewallStatusText;
            set => SetValue(ref firewallStatusText, value);
        }

        public BridgeSettingsViewModel(OdinDeckPlayniteBridgePlugin plugin)
        {
            this.plugin = plugin;
            var saved = plugin.LoadPluginSettings<BridgeSettings>();
            Settings = saved ?? new BridgeSettings();
            if (string.IsNullOrWhiteSpace(Settings.SharedLanToken))
            {
                var legacyToken = TryReadLegacyPlaintextToken(plugin.GetPluginUserDataPath());
                Settings.SharedLanToken = !string.IsNullOrWhiteSpace(legacyToken)
                    ? legacyToken
                    : BridgeSettings.GenerateToken();
                plugin.SavePluginSettings(Settings);
            }
            RefreshPairingAndNetworkInfo(regenerateCode: false);
        }

        private static string TryReadLegacyPlaintextToken(string userDataPath)
        {
            try
            {
                if (string.IsNullOrWhiteSpace(userDataPath))
                {
                    return null;
                }
                var configPath = Path.Combine(userDataPath, "config.json");
                if (!File.Exists(configPath))
                {
                    return null;
                }
                var json = File.ReadAllText(configPath, Encoding.UTF8);
                var legacy = Serialization.FromJson<LegacyBridgeSettings>(json);
                return legacy?.SharedLanToken;
            }
            catch
            {
                return null;
            }
        }

        public void RefreshPairingAndNetworkInfo(bool regenerateCode)
        {
            if (regenerateCode)
            {
                plugin.RegeneratePairingCode();
            }
            PairingCodeDisplay = plugin.GetFormattedPairingCode();
            var expiryUtc = plugin.GetPairingExpiryUtc();
            PairingCodeExpiryText = expiryUtc <= DateTime.UtcNow
                ? "Pairing closed — click Generate New Code to open a 10 min window"
                : $"Valid until {expiryUtc.ToLocalTime():HH:mm:ss} (10 min window)";

            var net = LanDiscoveryResponder.DetectLocalNetworkInfo();
            DetectedLanIp = string.IsNullOrWhiteSpace(net.LanIp) ? "(not detected)" : net.LanIp;
            DetectedTailscaleIp = string.IsNullOrWhiteSpace(net.TailscaleIp) ? "(not detected)" : net.TailscaleIp;
            DetectedMacAddress = string.IsNullOrWhiteSpace(net.MacAddress) ? "(not detected)" : net.MacAddress;
        }

        public void BeginEdit()
        {
            editingClone = Serialization.GetClone(Settings);
            RefreshPairingAndNetworkInfo(regenerateCode: false);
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
