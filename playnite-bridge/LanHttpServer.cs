using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Playnite.SDK;
using Playnite.SDK.Data;

namespace OdinDeckPlayniteBridge
{
    public sealed class BridgeActionResult
    {
        public BridgeActionResult(bool ok, string message)
        {
            Ok = ok;
            Message = message;
        }

        public bool Ok { get; }
        public string Message { get; }
    }

    internal sealed class PairRequestPayload
    {
        public string code { get; set; }
    }

    internal sealed class MouseMovePayload
    {
        public int dx { get; set; }
        public int dy { get; set; }
    }

    internal sealed class MouseClickPayload
    {
        public string button { get; set; }
    }

    internal sealed class HotkeyPayload
    {
        public string hotkey { get; set; }
    }

    internal sealed class ParsedHttpRequest
    {
        public string Method { get; set; }
        public string Path { get; set; }
        public Dictionary<string, string> Headers { get; set; }
        public string Body { get; set; }
        public bool IsBadRequest { get; set; }
    }

    /// <summary>
    /// Lightweight pure TcpListener HTTP/1.1 LAN server.
    /// Avoids Windows HTTP.sys / admin netsh urlacl requirements; only requires a standard Windows Firewall rule.
    /// </summary>
    public class LanHttpServer : IDisposable
    {
        private const int MaxHeaderBytes = 8192;
        private const int MaxBodyBytes = 4096;
        private const int MaxConcurrentConnections = 16;
        private static readonly ILogger Logger = LogManager.GetLogger();
        private readonly SemaphoreSlim connectionSlots = new SemaphoreSlim(MaxConcurrentConnections, MaxConcurrentConnections);

        private readonly Func<BridgeSettings> settingsProvider;
        private readonly Func<string> cachedGamesJsonProvider;
        private readonly Func<int> gameCountProvider;
        private readonly Func<Guid, byte[]> coverBytesProvider;
        private readonly Func<Guid, BridgeActionResult> installHandler;
        private readonly Func<Guid, BridgeActionResult> launchHandler;
        private readonly Func<string, BridgeActionResult> pairCodeValidator;
        private readonly Func<LocalNetworkInfo> networkInfoProvider;
        private readonly string playniteVersion;

        private TcpListener listener;
        private CancellationTokenSource cts;

        public LanHttpServer(
            Func<BridgeSettings> settingsProvider,
            Func<string> cachedGamesJsonProvider,
            Func<int> gameCountProvider,
            Func<Guid, byte[]> coverBytesProvider,
            Func<Guid, BridgeActionResult> installHandler,
            Func<Guid, BridgeActionResult> launchHandler,
            Func<string, BridgeActionResult> pairCodeValidator,
            Func<LocalNetworkInfo> networkInfoProvider,
            string playniteVersion)
        {
            this.settingsProvider = settingsProvider;
            this.cachedGamesJsonProvider = cachedGamesJsonProvider;
            this.gameCountProvider = gameCountProvider;
            this.coverBytesProvider = coverBytesProvider;
            this.installHandler = installHandler;
            this.launchHandler = launchHandler;
            this.pairCodeValidator = pairCodeValidator;
            this.networkInfoProvider = networkInfoProvider;
            this.playniteVersion = playniteVersion;
        }

        public void Start()
        {
            Stop();
            var settings = settingsProvider();
            cts = new CancellationTokenSource();
            listener = new TcpListener(IPAddress.Any, settings.Port);
            listener.Start();
            Logger.Info($"OdinDeckPlayniteBridge listening on TCP port {settings.Port}");
            Task.Run(() => AcceptLoopAsync(cts.Token));
        }

        public void Stop()
        {
            try
            {
                cts?.Cancel();
                listener?.Stop();
            }
            catch (Exception ex)
            {
                Logger.Warn(ex, "Error stopping LanHttpServer");
            }
            finally
            {
                listener = null;
                cts = null;
            }
        }

        private async Task AcceptLoopAsync(CancellationToken token)
        {
            while (!token.IsCancellationRequested)
            {
                try
                {
                    var client = await listener.AcceptTcpClientAsync().ConfigureAwait(false);
                    var acquired = await connectionSlots.WaitAsync(TimeSpan.FromSeconds(2), token).ConfigureAwait(false);
                    if (!acquired)
                    {
                        _ = Task.Run(async () =>
                        {
                            using (client)
                            {
                                try
                                {
                                    client.SendTimeout = 2000;
                                    using (var stream = client.GetStream())
                                    {
                                        await WriteJsonAsync(stream, 503, "{\"error\":\"Service Unavailable\"}").ConfigureAwait(false);
                                    }
                                }
                                catch
                                {
                                    // Best effort 503 response
                                }
                            }
                        });
                        continue;
                    }
                    _ = Task.Run(() => HandleClientAsync(client));
                }
                catch (OperationCanceledException)
                {
                    break;
                }
                catch (ObjectDisposedException)
                {
                    break;
                }
                catch (Exception ex)
                {
                    if (!token.IsCancellationRequested)
                    {
                        Logger.Error(ex, "AcceptTcpClientAsync error");
                    }
                }
            }
        }

        private async Task HandleClientAsync(TcpClient client)
        {
            try
            {
                using (client)
                using (var stream = client.GetStream())
                {
                    client.ReceiveTimeout = 5000;
                    client.SendTimeout = 5000;

                    var remoteIp = (client.Client?.RemoteEndPoint as IPEndPoint)?.Address;
                    if (!IsAllowedClientIp(remoteIp))
                    {
                        Logger.Warn($"Rejected connection from non-LAN/Tailscale client {remoteIp}");
                        await WriteJsonAsync(stream, 403, "{\"error\":\"Forbidden\"}").ConfigureAwait(false);
                        return;
                    }

                    var request = await ReadHttpRequestAsync(stream).ConfigureAwait(false);
                    if (request == null)
                    {
                        return;
                    }
                    if (request.IsBadRequest)
                    {
                        await WriteJsonAsync(stream, 400, "{\"error\":\"Bad Request\"}").ConfigureAwait(false);
                        return;
                    }

                    var settings = settingsProvider();

                    if (IsBrowserCsrfOrRebindingRequest(request.Headers, settings.Port))
                    {
                        Logger.Warn($"Rejected potential CSRF/DNS-rebinding request from {remoteIp}");
                        await WriteJsonAsync(stream, 403, "{\"error\":\"Forbidden\"}").ConfigureAwait(false);
                        return;
                    }

                    // Unauthenticated 6-digit pairing endpoint (rate-limited + time-limited + single-use)
                    if (request.Method == "POST" && string.Equals(request.Path, "/api/v1/pair", StringComparison.OrdinalIgnoreCase))
                    {
                        await HandlePairRequestAsync(stream, request.Body, settings).ConfigureAwait(false);
                        return;
                    }

                    if (!IsAuthorized(request.Headers, settings.SharedLanToken))
                    {
                        await WriteJsonAsync(stream, 401, "{\"error\":\"Unauthorized\"}").ConfigureAwait(false);
                        return;
                    }

                    await RouteRequestAsync(stream, request.Method, request.Path, request.Body, settings).ConfigureAwait(false);
                }
            }
            catch (Exception ex)
            {
                Logger.Error(ex, "Unhandled error serving HTTP request");
            }
            finally
            {
                connectionSlots.Release();
            }
        }

        private static async Task<ParsedHttpRequest> ReadHttpRequestAsync(NetworkStream stream)
        {
            var headerBuffer = new MemoryStream();
            var chunk = new byte[1024];
            var headerEndIndex = -1;

            while (headerEndIndex < 0)
            {
                var read = await stream.ReadAsync(chunk, 0, chunk.Length).ConfigureAwait(false);
                if (read <= 0)
                {
                    return headerBuffer.Length == 0 ? null : new ParsedHttpRequest { IsBadRequest = true };
                }

                headerBuffer.Write(chunk, 0, read);
                var raw = headerBuffer.GetBuffer();
                var len = (int)headerBuffer.Length;
                headerEndIndex = FindHeaderTerminator(raw, len);
                if (headerEndIndex < 0 && len > MaxHeaderBytes)
                {
                    return new ParsedHttpRequest { IsBadRequest = true };
                }
            }

            var allBytes = headerBuffer.GetBuffer();
            var totalBuffered = (int)headerBuffer.Length;
            var headerText = Encoding.ASCII.GetString(allBytes, 0, headerEndIndex);
            var lines = headerText.Split(new[] { "\r\n" }, StringSplitOptions.None);
            if (lines.Length == 0 || string.IsNullOrWhiteSpace(lines[0]))
            {
                return new ParsedHttpRequest { IsBadRequest = true };
            }

            var parts = lines[0].Split(' ');
            if (parts.Length < 2)
            {
                return new ParsedHttpRequest { IsBadRequest = true };
            }

            var method = parts[0].ToUpperInvariant();
            var path = parts[1].Split('?')[0];
            var headers = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);

            for (var i = 1; i < lines.Length; i++)
            {
                var line = lines[i];
                if (string.IsNullOrEmpty(line))
                {
                    continue;
                }
                var colon = line.IndexOf(':');
                if (colon > 0)
                {
                    headers[line.Substring(0, colon).Trim()] = line.Substring(colon + 1).Trim();
                }
            }

            var bodyStart = headerEndIndex + 4;
            var leftoverLen = totalBuffered - bodyStart;
            var body = string.Empty;

            if (headers.TryGetValue("Content-Length", out var lengthStr) &&
                int.TryParse(lengthStr, out var contentLength) &&
                contentLength > 0)
            {
                var toRead = Math.Min(contentLength, MaxBodyBytes);
                var bodyBytes = new byte[toRead];
                var totalBodyBytes = 0;

                if (leftoverLen > 0)
                {
                    var copyLen = Math.Min(leftoverLen, toRead);
                    Buffer.BlockCopy(allBytes, bodyStart, bodyBytes, 0, copyLen);
                    totalBodyBytes = copyLen;
                }

                while (totalBodyBytes < toRead)
                {
                    var read = await stream.ReadAsync(bodyBytes, totalBodyBytes, toRead - totalBodyBytes).ConfigureAwait(false);
                    if (read <= 0)
                    {
                        break;
                    }
                    totalBodyBytes += read;
                }

                body = Encoding.UTF8.GetString(bodyBytes, 0, totalBodyBytes);
            }

            return new ParsedHttpRequest
            {
                Method = method,
                Path = path,
                Headers = headers,
                Body = body,
            };
        }

        private static int FindHeaderTerminator(byte[] buffer, int length)
        {
            for (var i = 0; i <= length - 4; i++)
            {
                if (buffer[i] == (byte)'\r' &&
                    buffer[i + 1] == (byte)'\n' &&
                    buffer[i + 2] == (byte)'\r' &&
                    buffer[i + 3] == (byte)'\n')
                {
                    return i;
                }
            }
            return -1;
        }

        private async Task HandlePairRequestAsync(NetworkStream stream, string body, BridgeSettings settings)
        {
            PairRequestPayload payload = null;
            if (!string.IsNullOrWhiteSpace(body))
            {
                try
                {
                    payload = Serialization.FromJson<PairRequestPayload>(body);
                }
                catch (Exception ex)
                {
                    Logger.Warn(ex, "Malformed JSON in POST /api/v1/pair");
                }
            }

            var validation = pairCodeValidator(payload?.code ?? string.Empty);
            if (!validation.Ok)
            {
                var errJson = Serialization.ToJson(new { ok = false, error = validation.Message });
                await WriteJsonAsync(stream, 401, errJson).ConfigureAwait(false);
                return;
            }

            var net = networkInfoProvider();
            var responseJson = Serialization.ToJson(new
            {
                ok = true,
                token = settings.SharedLanToken ?? string.Empty,
                port = settings.Port,
                lanIp = net.LanIp ?? string.Empty,
                tailscaleIp = net.TailscaleIp ?? string.Empty,
                macAddress = net.MacAddress ?? string.Empty,
                hostName = net.HostName ?? string.Empty,
                steamBigPictureAppUuid = settings.SteamBigPictureAppUuid ?? string.Empty,
            });
            await WriteJsonAsync(stream, 200, responseJson).ConfigureAwait(false);
        }

        private async Task RouteRequestAsync(NetworkStream stream, string method, string path, string body, BridgeSettings settings)
        {
            if (method == "GET" && path == "/api/v1/health")
            {
                var payload = Serialization.ToJson(new
                {
                    status = "ok",
                    playniteVersion,
                    gameCount = gameCountProvider(),
                    steamBigPictureAppUuid = settings.SteamBigPictureAppUuid ?? string.Empty,
                });
                await WriteJsonAsync(stream, 200, payload).ConfigureAwait(false);
                return;
            }

            if (method == "GET" && path == "/api/v1/games")
            {
                await WriteJsonAsync(stream, 200, cachedGamesJsonProvider()).ConfigureAwait(false);
                return;
            }

            if (method == "GET" && path.StartsWith("/api/v1/covers/", StringComparison.OrdinalIgnoreCase))
            {
                var idStr = path.Substring("/api/v1/covers/".Length).Trim('/');
                if (Guid.TryParse(idStr, out var gameId))
                {
                    var bytes = coverBytesProvider(gameId);
                    if (bytes != null && bytes.Length > 0)
                    {
                        await WriteBytesAsync(stream, 200, "image/jpeg", bytes).ConfigureAwait(false);
                        return;
                    }
                }
                await WriteJsonAsync(stream, 404, "{\"error\":\"Cover not found\"}").ConfigureAwait(false);
                return;
            }

            if (method == "POST" && path.StartsWith("/api/v1/games/", StringComparison.OrdinalIgnoreCase))
            {
                var segments = path.Trim('/').Split('/');
                if (segments.Length == 5 && Guid.TryParse(segments[3], out var gameId))
                {
                    var action = segments[4].ToLowerInvariant();
                    if (action == "install")
                    {
                        if (!settings.AllowRemoteInstall)
                        {
                            await WriteJsonAsync(stream, 403, "{\"ok\":false,\"message\":\"Remote install disabled\"}").ConfigureAwait(false);
                            return;
                        }
                        var result = installHandler(gameId);
                        await WriteJsonAsync(stream, result.Ok ? 200 : 404, Serialization.ToJson(new { ok = result.Ok, message = result.Message })).ConfigureAwait(false);
                        return;
                    }
                    if (action == "launch")
                    {
                        if (!settings.AllowRemoteLaunch)
                        {
                            await WriteJsonAsync(stream, 403, "{\"ok\":false,\"message\":\"Remote launch disabled\"}").ConfigureAwait(false);
                            return;
                        }
                        var result = launchHandler(gameId);
                        await WriteJsonAsync(stream, result.Ok ? 200 : 404, Serialization.ToJson(new { ok = result.Ok, message = result.Message })).ConfigureAwait(false);
                        return;
                    }
                }
            }

            if (method == "POST" && string.Equals(path, "/api/v1/input/mouse/move", StringComparison.OrdinalIgnoreCase))
            {
                if (!settings.AllowRemoteInput)
                {
                    await WriteJsonAsync(stream, 403, "{\"ok\":false,\"message\":\"Remote input disabled\"}").ConfigureAwait(false);
                    return;
                }
                MouseMovePayload payload = null;
                try
                {
                    if (!string.IsNullOrWhiteSpace(body))
                    {
                        payload = Serialization.FromJson<MouseMovePayload>(body);
                    }
                }
                catch (Exception ex)
                {
                    Logger.Warn(ex, "Malformed JSON in POST /api/v1/input/mouse/move");
                }
                if (payload == null)
                {
                    await WriteJsonAsync(stream, 400, "{\"ok\":false,\"message\":\"Invalid mouse move payload\"}").ConfigureAwait(false);
                    return;
                }
                var result = NativeInputInjector.MoveMouseRelative(payload.dx, payload.dy);
                await WriteJsonAsync(stream, result.Ok ? 200 : 400, Serialization.ToJson(new { ok = result.Ok, message = result.Message })).ConfigureAwait(false);
                return;
            }

            if (method == "POST" && string.Equals(path, "/api/v1/input/mouse/click", StringComparison.OrdinalIgnoreCase))
            {
                if (!settings.AllowRemoteInput)
                {
                    await WriteJsonAsync(stream, 403, "{\"ok\":false,\"message\":\"Remote input disabled\"}").ConfigureAwait(false);
                    return;
                }
                MouseClickPayload payload = null;
                try
                {
                    if (!string.IsNullOrWhiteSpace(body))
                    {
                        payload = Serialization.FromJson<MouseClickPayload>(body);
                    }
                }
                catch (Exception ex)
                {
                    Logger.Warn(ex, "Malformed JSON in POST /api/v1/input/mouse/click");
                }
                var result = NativeInputInjector.ClickMouse(payload?.button ?? "left");
                await WriteJsonAsync(stream, result.Ok ? 200 : 400, Serialization.ToJson(new { ok = result.Ok, message = result.Message })).ConfigureAwait(false);
                return;
            }

            if (method == "POST" && string.Equals(path, "/api/v1/input/hotkey", StringComparison.OrdinalIgnoreCase))
            {
                if (!settings.AllowRemoteInput)
                {
                    await WriteJsonAsync(stream, 403, "{\"ok\":false,\"message\":\"Remote input disabled\"}").ConfigureAwait(false);
                    return;
                }
                HotkeyPayload payload = null;
                try
                {
                    if (!string.IsNullOrWhiteSpace(body))
                    {
                        payload = Serialization.FromJson<HotkeyPayload>(body);
                    }
                }
                catch (Exception ex)
                {
                    Logger.Warn(ex, "Malformed JSON in POST /api/v1/input/hotkey");
                }
                var result = NativeInputInjector.SendHotkey(payload?.hotkey);
                await WriteJsonAsync(stream, result.Ok ? 200 : 400, Serialization.ToJson(new { ok = result.Ok, message = result.Message })).ConfigureAwait(false);
                return;
            }

            await WriteJsonAsync(stream, 404, "{\"error\":\"Not Found\"}").ConfigureAwait(false);
        }

        internal static bool IsAllowedClientIp(IPAddress address)
        {
            if (address == null)
            {
                return false;
            }
            if (address.IsIPv4MappedToIPv6)
            {
                address = address.MapToIPv4();
            }
            if (IPAddress.IsLoopback(address))
            {
                return true;
            }

            if (address.AddressFamily == AddressFamily.InterNetwork)
            {
                var b = address.GetAddressBytes();
                if (b.Length != 4)
                {
                    return false;
                }
                if (b[0] == 10)
                {
                    return true;
                }
                if (b[0] == 172 && b[1] >= 16 && b[1] <= 31)
                {
                    return true;
                }
                if (b[0] == 192 && b[1] == 168)
                {
                    return true;
                }
                if (b[0] == 169 && b[1] == 254)
                {
                    return true;
                }
                if (b[0] == 100 && b[1] >= 64 && b[1] <= 127)
                {
                    return true;
                }
                return false;
            }

            if (address.AddressFamily == AddressFamily.InterNetworkV6)
            {
                var b = address.GetAddressBytes();
                return b.Length == 16 &&
                       b[0] == 0xfd &&
                       b[1] == 0x7a &&
                       b[2] == 0x11 &&
                       b[3] == 0x5c &&
                       b[4] == 0xa1 &&
                       b[5] == 0xe0;
            }

            return false;
        }

        internal static bool IsBrowserCsrfOrRebindingRequest(IDictionary<string, string> headers, int expectedPort)
        {
            if (headers == null)
            {
                return true;
            }
            if (headers.ContainsKey("Origin"))
            {
                return true;
            }
            if (!headers.TryGetValue("Host", out var rawHost) || string.IsNullOrWhiteSpace(rawHost))
            {
                return true;
            }

            var hostValue = rawHost.Trim();
            string hostPart;
            int? portPart = null;

            if (hostValue.StartsWith("[", StringComparison.Ordinal))
            {
                var closeBracket = hostValue.IndexOf(']');
                if (closeBracket <= 1)
                {
                    return true;
                }
                hostPart = hostValue.Substring(1, closeBracket - 1);
                if (closeBracket + 1 < hostValue.Length)
                {
                    if (hostValue[closeBracket + 1] != ':' ||
                        !int.TryParse(hostValue.Substring(closeBracket + 2), out var parsedPort))
                    {
                        return true;
                    }
                    portPart = parsedPort;
                }
            }
            else
            {
                var colonIndex = hostValue.IndexOf(':');
                if (colonIndex >= 0)
                {
                    hostPart = hostValue.Substring(0, colonIndex);
                    if (!int.TryParse(hostValue.Substring(colonIndex + 1), out var parsedPort))
                    {
                        return true;
                    }
                    portPart = parsedPort;
                }
                else
                {
                    hostPart = hostValue;
                }
            }

            if (portPart.HasValue && expectedPort > 0 && portPart.Value != expectedPort)
            {
                return true;
            }

            if (string.Equals(hostPart, "localhost", StringComparison.OrdinalIgnoreCase))
            {
                return false;
            }

            if (!hostPart.Contains(".") && !hostPart.Contains(":"))
            {
                return true;
            }

            return !IPAddress.TryParse(hostPart, out _);
        }

        private static bool IsAuthorized(IDictionary<string, string> headers, string expectedToken)
        {
            if (string.IsNullOrWhiteSpace(expectedToken))
            {
                return false;
            }
            if (!headers.TryGetValue("Authorization", out var authHeader))
            {
                return false;
            }
            const string prefix = "Bearer ";
            if (!authHeader.StartsWith(prefix, StringComparison.OrdinalIgnoreCase))
            {
                return false;
            }
            var provided = authHeader.Substring(prefix.Length).Trim();
            return string.Equals(provided, expectedToken.Trim(), StringComparison.Ordinal);
        }

        private static Task WriteJsonAsync(NetworkStream stream, int statusCode, string json)
        {
            var bodyBytes = Encoding.UTF8.GetBytes(json ?? "{}");
            return WriteBytesAsync(stream, statusCode, "application/json; charset=utf-8", bodyBytes);
        }

        private static async Task WriteBytesAsync(NetworkStream stream, int statusCode, string contentType, byte[] bodyBytes)
        {
            var reason = statusCode switch
            {
                200 => "OK",
                400 => "Bad Request",
                401 => "Unauthorized",
                403 => "Forbidden",
                404 => "Not Found",
                503 => "Service Unavailable",
                _ => "Error",
            };
            var header = $"HTTP/1.1 {statusCode} {reason}\r\n" +
                         $"Content-Type: {contentType}\r\n" +
                         $"Content-Length: {bodyBytes.Length}\r\n" +
                         "Connection: close\r\n\r\n";
            var headerBytes = Encoding.ASCII.GetBytes(header);
            await stream.WriteAsync(headerBytes, 0, headerBytes.Length).ConfigureAwait(false);
            await stream.WriteAsync(bodyBytes, 0, bodyBytes.Length).ConfigureAwait(false);
            await stream.FlushAsync().ConfigureAwait(false);
        }

        public void Dispose()
        {
            Stop();
        }
    }
}
