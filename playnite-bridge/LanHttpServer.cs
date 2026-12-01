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

    /// <summary>
    /// Lightweight pure TcpListener HTTP/1.1 LAN server.
    /// Avoids Windows HTTP.sys / admin netsh urlacl requirements; only requires a standard Windows Firewall rule.
    /// </summary>
    public class LanHttpServer : IDisposable
    {
        private static readonly ILogger Logger = LogManager.GetLogger();

        private readonly Func<BridgeSettings> settingsProvider;
        private readonly Func<string> cachedGamesJsonProvider;
        private readonly Func<int> gameCountProvider;
        private readonly Func<Guid, byte[]> coverBytesProvider;
        private readonly Func<Guid, BridgeActionResult> installHandler;
        private readonly Func<Guid, BridgeActionResult> launchHandler;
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
            string playniteVersion)
        {
            this.settingsProvider = settingsProvider;
            this.cachedGamesJsonProvider = cachedGamesJsonProvider;
            this.gameCountProvider = gameCountProvider;
            this.coverBytesProvider = coverBytesProvider;
            this.installHandler = installHandler;
            this.launchHandler = launchHandler;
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
                    _ = Task.Run(() => HandleClientAsync(client), token);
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
            using (client)
            using (var stream = client.GetStream())
            using (var reader = new StreamReader(stream, Encoding.UTF8, false, 4096, leaveOpen: true))
            {
                try
                {
                    var requestLine = await reader.ReadLineAsync().ConfigureAwait(false);
                    if (string.IsNullOrWhiteSpace(requestLine))
                    {
                        return;
                    }

                    var parts = requestLine.Split(' ');
                    if (parts.Length < 2)
                    {
                        await WriteJsonAsync(stream, 400, "{\"error\":\"Bad Request\"}").ConfigureAwait(false);
                        return;
                    }

                    var method = parts[0].ToUpperInvariant();
                    var path = parts[1].Split('?')[0];
                    var headers = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);

                    string line;
                    while (!string.IsNullOrEmpty(line = await reader.ReadLineAsync().ConfigureAwait(false)))
                    {
                        var colon = line.IndexOf(':');
                        if (colon > 0)
                        {
                            headers[line.Substring(0, colon).Trim()] = line.Substring(colon + 1).Trim();
                        }
                    }

                    var settings = settingsProvider();
                    if (!IsAuthorized(headers, settings.SharedLanToken))
                    {
                        await WriteJsonAsync(stream, 401, "{\"error\":\"Unauthorized\"}").ConfigureAwait(false);
                        return;
                    }

                    await RouteRequestAsync(stream, method, path, settings).ConfigureAwait(false);
                }
                catch (Exception ex)
                {
                    Logger.Error(ex, "Unhandled error serving HTTP request");
                }
            }
        }

        private async Task RouteRequestAsync(NetworkStream stream, string method, string path, BridgeSettings settings)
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

            await WriteJsonAsync(stream, 404, "{\"error\":\"Not Found\"}").ConfigureAwait(false);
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
