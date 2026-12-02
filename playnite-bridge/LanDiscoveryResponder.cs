using System;
using System.Linq;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Playnite.SDK;
using Playnite.SDK.Data;

namespace OdinDeckPlayniteBridge
{
    public sealed class LocalNetworkInfo
    {
        public string HostName { get; set; } = string.Empty;
        public string LanIp { get; set; } = string.Empty;
        public string TailscaleIp { get; set; } = string.Empty;
        public string MacAddress { get; set; } = string.Empty;
    }

    /// <summary>
    /// UDP port 47996 LAN discovery responder ("ODINDECK_DISCOVER_V1").
    /// Replies with host metadata (hostName, lanIp, tailscaleIp, port) and never broadcasts secrets or tokens.
    /// </summary>
    public sealed class LanDiscoveryResponder : IDisposable
    {
        public const int DiscoveryPort = 47996;
        public const string DiscoveryProbe = "ODINDECK_DISCOVER_V1";

        private static readonly ILogger Logger = LogManager.GetLogger();

        private readonly Func<int> httpPortProvider;
        private UdpClient udpClient;
        private CancellationTokenSource cts;

        public LanDiscoveryResponder(Func<int> httpPortProvider)
        {
            this.httpPortProvider = httpPortProvider;
        }

        public void Start()
        {
            Stop();
            try
            {
                cts = new CancellationTokenSource();
                var socket = new Socket(AddressFamily.InterNetwork, SocketType.Dgram, ProtocolType.Udp);
                socket.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
                socket.EnableBroadcast = true;
                socket.Bind(new IPEndPoint(IPAddress.Any, DiscoveryPort));
                udpClient = new UdpClient { Client = socket };
                Logger.Info($"OdinDeckPlayniteBridge UDP discovery listening on port {DiscoveryPort}");
                Task.Run(() => ReceiveLoopAsync(cts.Token));
            }
            catch (Exception ex)
            {
                Logger.Warn(ex, $"Could not start UDP discovery on port {DiscoveryPort}");
            }
        }

        public void Stop()
        {
            try
            {
                cts?.Cancel();
                udpClient?.Close();
                udpClient?.Dispose();
            }
            catch (Exception ex)
            {
                Logger.Warn(ex, "Error stopping LanDiscoveryResponder");
            }
            finally
            {
                udpClient = null;
                cts = null;
            }
        }

        public void Dispose()
        {
            Stop();
        }

        private async Task ReceiveLoopAsync(CancellationToken token)
        {
            while (!token.IsCancellationRequested)
            {
                try
                {
                    var activeClient = udpClient;
                    if (activeClient == null)
                    {
                        break;
                    }
                    var result = await activeClient.ReceiveAsync().ConfigureAwait(false);
                    var text = Encoding.UTF8.GetString(result.Buffer).Trim();
                    if (!string.Equals(text, DiscoveryProbe, StringComparison.OrdinalIgnoreCase))
                    {
                        continue;
                    }

                    var netInfo = DetectLocalNetworkInfo();
                    var replyJson = Serialization.ToJson(new
                    {
                        hostName = netInfo.HostName,
                        lanIp = netInfo.LanIp,
                        tailscaleIp = netInfo.TailscaleIp,
                        port = httpPortProvider(),
                    });
                    var replyBytes = Encoding.UTF8.GetBytes(replyJson);
                    await activeClient.SendAsync(replyBytes, replyBytes.Length, result.RemoteEndPoint).ConfigureAwait(false);
                }
                catch (ObjectDisposedException)
                {
                    break;
                }
                catch (SocketException)
                {
                    if (token.IsCancellationRequested)
                    {
                        break;
                    }
                }
                catch (Exception ex)
                {
                    if (!token.IsCancellationRequested)
                    {
                        Logger.Warn(ex, "UDP discovery receive error");
                    }
                }
            }
        }

        public static LocalNetworkInfo DetectLocalNetworkInfo()
        {
            var info = new LocalNetworkInfo
            {
                HostName = Environment.MachineName ?? "Gaming-PC",
            };

            try
            {
                var interfaces = NetworkInterface.GetAllNetworkInterfaces()
                    .Where(n => n.OperationalStatus == OperationalStatus.Up &&
                                n.NetworkInterfaceType != NetworkInterfaceType.Loopback)
                    .ToList();

                string fallbackLanIp = string.Empty;
                string fallbackMac = string.Empty;

                foreach (var nic in interfaces)
                {
                    var props = nic.GetIPProperties();
                    var ipv4Addresses = props.UnicastAddresses
                        .Where(a => a.Address != null && a.Address.AddressFamily == AddressFamily.InterNetwork)
                        .Select(a => a.Address)
                        .ToList();

                    foreach (var addr in ipv4Addresses)
                    {
                        if (IsTailscaleCgnat(addr))
                        {
                            if (string.IsNullOrEmpty(info.TailscaleIp))
                            {
                                info.TailscaleIp = addr.ToString();
                            }
                            continue;
                        }

                        if (IsPrivateLanIpv4(addr))
                        {
                            var hasGateway = props.GatewayAddresses.Any(g =>
                                g.Address != null &&
                                g.Address.AddressFamily == AddressFamily.InterNetwork &&
                                !IPAddress.Any.Equals(g.Address));
                            var isPhysical = IsPhysicalAdapter(nic);
                            var formattedMac = FormatMac(nic.GetPhysicalAddress());

                            if (string.IsNullOrEmpty(info.LanIp) && isPhysical && hasGateway)
                            {
                                info.LanIp = addr.ToString();
                                if (!string.IsNullOrEmpty(formattedMac))
                                {
                                    info.MacAddress = formattedMac;
                                }
                            }
                            else if (string.IsNullOrEmpty(fallbackLanIp))
                            {
                                fallbackLanIp = addr.ToString();
                                fallbackMac = formattedMac;
                            }
                        }
                    }
                }

                if (string.IsNullOrEmpty(info.LanIp))
                {
                    info.LanIp = fallbackLanIp;
                }
                if (string.IsNullOrEmpty(info.MacAddress))
                {
                    info.MacAddress = fallbackMac;
                }
            }
            catch (Exception ex)
            {
                Logger.Warn(ex, "Failed detecting local network interfaces");
            }

            return info;
        }

        private static bool IsTailscaleCgnat(IPAddress address)
        {
            var bytes = address.GetAddressBytes();
            return bytes.Length == 4 && bytes[0] == 100 && (bytes[1] & 0xC0) == 64;
        }

        private static bool IsPrivateLanIpv4(IPAddress address)
        {
            var bytes = address.GetAddressBytes();
            if (bytes.Length != 4)
            {
                return false;
            }
            if (bytes[0] == 10)
            {
                return true;
            }
            if (bytes[0] == 172 && bytes[1] >= 16 && bytes[1] <= 31)
            {
                return true;
            }
            if (bytes[0] == 192 && bytes[1] == 168)
            {
                return true;
            }
            return false;
        }

        private static bool IsPhysicalAdapter(NetworkInterface nic)
        {
            if (nic.NetworkInterfaceType != NetworkInterfaceType.Ethernet &&
                nic.NetworkInterfaceType != NetworkInterfaceType.Wireless80211 &&
                nic.NetworkInterfaceType != NetworkInterfaceType.GigabitEthernet)
            {
                return false;
            }
            var desc = (nic.Description ?? string.Empty).ToLowerInvariant();
            var name = (nic.Name ?? string.Empty).ToLowerInvariant();
            return !desc.Contains("virtual") &&
                   !desc.Contains("hyper-v") &&
                   !desc.Contains("vmware") &&
                   !desc.Contains("vbox") &&
                   !desc.Contains("tailscale") &&
                   !desc.Contains("wireguard") &&
                   !name.Contains("vethernet");
        }

        private static string FormatMac(PhysicalAddress physicalAddress)
        {
            if (physicalAddress == null)
            {
                return string.Empty;
            }
            var bytes = physicalAddress.GetAddressBytes();
            if (bytes == null || bytes.Length != 6 || bytes.All(b => b == 0))
            {
                return string.Empty;
            }
            return string.Join(":", bytes.Select(b => b.ToString("X2")));
        }
    }
}
