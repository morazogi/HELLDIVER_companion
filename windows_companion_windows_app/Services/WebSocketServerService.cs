using System;
using System.Net.WebSockets;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Hosting;
using Microsoft.Extensions.Hosting;
using HDWristPadCompanion.Models;
using Microsoft.Extensions.Logging;

namespace HDWristPadCompanion.Services
{
    public class WebSocketServerService
    {
        private WebApplication? _app;
        private readonly InputSimulator _inputSimulator;
        private int _clientCount = 0;

        public event Action<string>? OnLog;
        public event Action<int>? OnClientCountChanged;
        public event Action<bool>? OnServerStateChanged;
        public event Action<string>? OnCommandReceived;

        public WebSocketServerService(InputSimulator inputSimulator)
        {
            _inputSimulator = inputSimulator;
        }

        public async Task StartAsync(int port = 8765)
        {
            if (_app != null) return;

            var builder = WebApplication.CreateBuilder();
            
            // Disable default logging to keep our console/UI clean
            builder.Logging.ClearProviders();
            
            builder.WebHost.UseUrls($"http://0.0.0.0:{port}");

            _app = builder.Build();
            _app.UseWebSockets();

            _app.Map("/", async context =>
            {
                if (context.WebSockets.IsWebSocketRequest)
                {
                    using var webSocket = await context.WebSockets.AcceptWebSocketAsync();
                    await HandleWebSocketAsync(webSocket);
                }
                else
                {
                    context.Response.StatusCode = 400;
                }
            });

            Log($"Starting server on port {port}...");
            await _app.StartAsync();
            OnServerStateChanged?.Invoke(true);
            Log("Server started successfully.");
        }

        public async Task StopAsync()
        {
            if (_app != null)
            {
                Log("Stopping server...");
                await _app.StopAsync();
                await _app.DisposeAsync();
                _app = null;
                OnServerStateChanged?.Invoke(false);
                Log("Server stopped.");
            }
        }

        private async Task HandleWebSocketAsync(WebSocket webSocket)
        {
            Interlocked.Increment(ref _clientCount);
            UpdateClientCount();
            Log("Client connected.");

            var buffer = new byte[1024 * 4];

            try
            {
                while (webSocket.State == WebSocketState.Open)
                {
                    var result = await webSocket.ReceiveAsync(new ArraySegment<byte>(buffer), CancellationToken.None);

                    if (result.MessageType == WebSocketMessageType.Close)
                    {
                        await webSocket.CloseAsync(WebSocketCloseStatus.NormalClosure, "Closing", CancellationToken.None);
                        break;
                    }
                    else if (result.MessageType == WebSocketMessageType.Text)
                    {
                        var messageText = Encoding.UTF8.GetString(buffer, 0, result.Count);
                        await ProcessMessageAsync(messageText, webSocket);
                    }
                }
            }
            catch (Exception ex)
            {
                Log($"Client connection error: {ex.Message}");
            }
            finally
            {
                Interlocked.Decrement(ref _clientCount);
                UpdateClientCount();
                Log("Client disconnected.");
            }
        }

        private async Task ProcessMessageAsync(string json, WebSocket webSocket)
        {
            try
            {
                // Parse base to get type and id
                var baseMsg = JsonSerializer.Deserialize<BaseMessage>(json);
                if (baseMsg == null || string.IsNullOrEmpty(baseMsg.Type))
                {
                    Log("Received unknown or malformed message.");
                    return;
                }

                switch (baseMsg.Type)
                {
                    case "mode_enter":
                        Log("Received: mode_enter. Holding Left Control.");
                        OnCommandReceived?.Invoke("MODE ENTER (Hold Ctrl)");
                        _inputSimulator.ModeEnter();
                        break;
                    case "mode_exit":
                        Log("Received: mode_exit. Releasing Left Control.");
                        OnCommandReceived?.Invoke("MODE EXIT (Release Ctrl)");
                        _inputSimulator.ModeExit();
                        break;
                    case "input":
                        var inputMsg = JsonSerializer.Deserialize<InputMessage>(json);
                        if (inputMsg != null && !string.IsNullOrEmpty(inputMsg.Direction))
                        {
                            Log($"Received input: {inputMsg.Direction}. Tapping arrow key.");
                            OnCommandReceived?.Invoke($"DIRECTION: {inputMsg.Direction}");
                            _inputSimulator.TapDirection(inputMsg.Direction);
                        }
                        break;
                    case "ping":
                        // Just ack if id is present
                        break;
                    default:
                        Log($"Unknown message type: {baseMsg.Type}");
                        break;
                }

                if (!string.IsNullOrEmpty(baseMsg.Id))
                {
                    var ack = new AckMessage(baseMsg.Id);
                    var ackJson = JsonSerializer.Serialize(ack);
                    var bytes = Encoding.UTF8.GetBytes(ackJson);
                    await webSocket.SendAsync(new ArraySegment<byte>(bytes), WebSocketMessageType.Text, true, CancellationToken.None);
                }
            }
            catch (JsonException ex)
            {
                Log($"JSON Parse Error: {ex.Message} - Payload: {json}");
            }
            catch (Exception ex)
            {
                Log($"Error processing message: {ex.Message}");
            }
        }

        private void Log(string message)
        {
            OnLog?.Invoke($"[{DateTime.Now:HH:mm:ss}] {message}");
        }

        private void UpdateClientCount()
        {
            OnClientCountChanged?.Invoke(_clientCount);
        }
    }
}
