using System;
using System.Diagnostics;
using System.Windows;
using System.Windows.Controls;

namespace OdinDeckPlayniteBridge
{
    public partial class SettingsView : UserControl
    {
        private readonly BridgeSettingsViewModel viewModel;

        public SettingsView(BridgeSettingsViewModel viewModel)
        {
            InitializeComponent();
            this.viewModel = viewModel;
            DataContext = viewModel;
        }

        private void OnRegenerateTokenClick(object sender, RoutedEventArgs e)
        {
            viewModel.Settings.SharedLanToken = BridgeSettings.GenerateToken();
        }

        private void OnRegeneratePairingCodeClick(object sender, RoutedEventArgs e)
        {
            viewModel.RefreshPairingAndNetworkInfo(regenerateCode: true);
        }

        private void OnAddFirewallRuleClick(object sender, RoutedEventArgs e)
        {
            try
            {
                var tcpPort = viewModel.Settings.Port > 0 ? viewModel.Settings.Port : 47995;
                var udpPort = LanDiscoveryResponder.DiscoveryPort;
                var psCommand =
                    $"Remove-NetFirewallRule -DisplayName 'OdinDeck Playnite Bridge*' -ErrorAction SilentlyContinue; " +
                    $"New-NetFirewallRule -DisplayName 'OdinDeck Playnite Bridge (TCP)' -Direction Inbound -Protocol TCP -LocalPort {tcpPort} -Action Allow -Profile Private -RemoteAddress LocalSubnet,100.64.0.0/10 | Out-Null; " +
                    $"New-NetFirewallRule -DisplayName 'OdinDeck Playnite Bridge Discovery (UDP)' -Direction Inbound -Protocol UDP -LocalPort {udpPort} -Action Allow -Profile Private -RemoteAddress LocalSubnet,100.64.0.0/10 | Out-Null";

                var psi = new ProcessStartInfo
                {
                    FileName = "powershell.exe",
                    Arguments = $"-NoProfile -ExecutionPolicy Bypass -Command \"{psCommand}\"",
                    UseShellExecute = true,
                    Verb = "runas",
                    WindowStyle = ProcessWindowStyle.Hidden,
                };

                var proc = Process.Start(psi);
                proc?.WaitForExit(15000);
                if (proc != null && proc.ExitCode == 0)
                {
                    viewModel.FirewallStatusText = $"Firewall rules added for TCP {tcpPort} & UDP {udpPort} (Profile: Private, LAN & Tailscale only).";
                }
                else
                {
                    viewModel.FirewallStatusText = "Firewall prompt closed or returned an error. Run PowerShell as Administrator if needed.";
                }
            }
            catch (Exception ex)
            {
                viewModel.FirewallStatusText = $"Could not add firewall rule: {ex.Message}";
            }
        }
    }
}
