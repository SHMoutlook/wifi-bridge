using System;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;

namespace WiFiBridge
{
    /// <summary>UDP 自动发现：手机广播探测包，本机回一条 JSON</summary>
    public class UdpDiscovery
    {
        private const string Probe = "WIFIBRIDGE_PROBE";
        private readonly AppConfig _cfg;
        private UdpClient _udp;
        private Thread _thread;
        private volatile bool _running;

        public UdpDiscovery(AppConfig cfg)
        {
            _cfg = cfg;
        }

        public bool Running
        {
            get { return _running; }
        }

        public void Start(int port)
        {
            _udp = new UdpClient(port);
            _udp.EnableBroadcast = true;
            _running = true;
            _thread = new Thread(Loop);
            _thread.IsBackground = true;
            _thread.Start();
        }

        public void Stop()
        {
            _running = false;
            try { if (_udp != null) _udp.Close(); }
            catch (Exception) { }
        }

        private void Loop()
        {
            IPEndPoint remote = new IPEndPoint(IPAddress.Any, 0);
            while (_running)
            {
                try
                {
                    byte[] data = _udp.Receive(ref remote);
                    string text = Encoding.UTF8.GetString(data).Trim();
                    if (text != Probe) continue;

                    byte[] reply = Encoding.UTF8.GetBytes(BuildReply());
                    _udp.Send(reply, reply.Length, remote);
                }
                catch (Exception)
                {
                    if (!_running) break;
                    Thread.Sleep(200);
                }
            }
        }

        private string BuildReply()
        {
            StringBuilder sb = new StringBuilder(256);
            sb.Append("{\"app\":\"wifibridge\"");
            sb.Append(",\"name\":").Append(Json.Escape(_cfg.DeviceName));
            sb.Append(",\"port\":").Append(_cfg.Port);
            sb.Append(",\"token\":").Append(Json.Escape(_cfg.Token));
            sb.Append(",\"version\":").Append(Json.Escape(Api.Version));
            sb.Append(",\"platform\":\"win32\"}");
            return sb.ToString();
        }
    }
}