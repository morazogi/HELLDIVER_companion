using System;
using System.Linq;
using System.Net;
using System.Net.Sockets;
using System.Windows;
using System.Windows.Media;
using System.Threading.Tasks;
using HDWristPadCompanion.Services;

namespace HDWristPadCompanion
{
    public partial class MainWindow : Window
    {
        private readonly WebSocketServerService _server;

        public MainWindow()
        {
            InitializeComponent();

            var inputSimulator = new InputSimulator();
            _server = new WebSocketServerService(inputSimulator);

            _server.OnClientCountChanged += UpdateClientCount;
            _server.OnCommandReceived += HandleCommandReceived;

            DisplayLocalIPs();
            
            // Automatically start the server in the background
            _ = _server.StartAsync();
        }

        private void DisplayLocalIPs()
        {
            try
            {
                var host = Dns.GetHostEntry(Dns.GetHostName());
                var ips = host.AddressList
                    .Where(ip => ip.AddressFamily == AddressFamily.InterNetwork)
                    .Select(ip => ip.ToString())
                    .ToList();
                
                if (ips.Count > 0)
                {
                    LocalIpText.Text = string.Join("\n", ips);
                }
                else
                {
                    LocalIpText.Text = "No Network";
                }
            }
            catch (Exception)
            {
                LocalIpText.Text = "Unknown IP";
            }
        }

        private void UpdateClientCount(int count)
        {
            Dispatcher.Invoke(() =>
            {
                if (count > 0)
                {
                    StatusText.Text = "App Connected!";
                    StatusText.Foreground = new SolidColorBrush(Colors.White);
                    StatusBorder.Background = new SolidColorBrush(Color.FromRgb(76, 175, 80)); // Green
                }
                else
                {
                    StatusText.Text = "Waiting for connection...";
                    StatusText.Foreground = new SolidColorBrush(Color.FromRgb(170, 170, 170)); // #AAAAAA
                    StatusBorder.Background = new SolidColorBrush(Color.FromRgb(51, 51, 51)); // #333333
                }
            });
        }

        private async void HandleCommandReceived(string command)
        {
            await Dispatcher.InvokeAsync(async () =>
            {
                LastCommandText.Text = command;
                LastCommandText.Foreground = new SolidColorBrush(Colors.White);
                
                // Briefly flash the text color
                await Task.Delay(200);
                LastCommandText.Foreground = new SolidColorBrush(Color.FromRgb(255, 152, 0)); // Orange
            });
        }

        protected override async void OnClosed(EventArgs e)
        {
            base.OnClosed(e);
            await _server.StopAsync();
        }
    }
}
