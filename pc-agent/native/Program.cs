using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Threading;
using System.Windows.Forms;

namespace WiFiBridge
{
    /// <summary>托盘程序入口：无控制台窗口，常驻系统托盘</summary>
    internal static class Program
    {
        private static Mutex _mutex;
        private static NotifyIcon _tray;
        private static HttpFileServer _server;
        private static UdpDiscovery _discovery;
        private static AppConfig _cfg;
        private static string _exeDir;

        [STAThread]
        private static void Main(string[] args)
        {
            bool createdNew;
            _mutex = new Mutex(true, "Global\\WiFiBridge.SingleInstance", out createdNew);
            if (!createdNew)
            {
                // 已有实例在跑，直接退出
                return;
            }

            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.SetUnhandledExceptionMode(UnhandledExceptionMode.CatchException);
            Application.ThreadException += delegate(object sender, ThreadExceptionEventArgs e)
            {
                MessageBox.Show("发生未处理的错误：\n" + e.Exception.Message, "局域网文件桥",
                    MessageBoxButtons.OK, MessageBoxIcon.Error);
            };

            _exeDir = Path.GetDirectoryName(Application.ExecutablePath);

            try
            {
                _cfg = AppConfig.Load(Path.Combine(_exeDir, "config.json"));
            }
            catch (Exception ex)
            {
                MessageBox.Show("配置文件读取失败：\n" + ex.Message, "局域网文件桥",
                    MessageBoxButtons.OK, MessageBoxIcon.Error);
                return;
            }

            _server = new HttpFileServer(_cfg, _exeDir);
            try
            {
                _server.Start();
            }
            catch (Exception ex)
            {
                MessageBox.Show(
                    "端口 " + _cfg.Port + " 启动失败：\n" + ex.Message +
                    "\n\n可能是端口被占用。请编辑 config.json 的 \"port\" 换一个数字后重启。",
                    "局域网文件桥", MessageBoxButtons.OK, MessageBoxIcon.Error);
                return;
            }

            _discovery = new UdpDiscovery(_cfg);
            try { _discovery.Start(_cfg.DiscoveryPort); }
            catch (Exception) { }

            BuildTray();
            Application.Run();
        }

        // ------------------------------------------------------------ 托盘

        private static void BuildTray()
        {
            _tray = new NotifyIcon();
            _tray.Icon = MakeIcon();
            _tray.Text = "局域网文件桥";
            _tray.Visible = true;

            ContextMenuStrip menu = new ContextMenuStrip();

            ToolStripMenuItem header = new ToolStripMenuItem(Url());
            header.Enabled = false;
            header.Font = new Font(header.Font, FontStyle.Bold);
            menu.Items.Add(header);

            ToolStripMenuItem tokenItem = new ToolStripMenuItem("令牌  " + _cfg.Token);
            tokenItem.Enabled = false;
            menu.Items.Add(tokenItem);

            List<NetInfo.Addr> addrs = NetInfo.LanAddresses();
            if (addrs.Count > 1)
            {
                ToolStripMenuItem all = new ToolStripMenuItem("全部网卡地址");
                foreach (NetInfo.Addr a in addrs)
                {
                    ToolStripMenuItem sub = new ToolStripMenuItem(a.Ip + "   (" + a.Iface + ")");
                    string ip = a.Ip;
                    sub.Click += delegate
                    {
                        try { Clipboard.SetText("http://" + ip + ":" + _cfg.Port + "/?token=" + _cfg.Token); }
                        catch (Exception) { }
                    };
                    all.DropDownItems.Add(sub);
                }
                menu.Items.Add(all);
            }

            menu.Items.Add(new ToolStripSeparator());

            ToolStripMenuItem openItem = new ToolStripMenuItem("打开管理页面");
            openItem.Click += delegate { OpenBrowser(); };
            menu.Items.Add(openItem);

            ToolStripMenuItem copyItem = new ToolStripMenuItem("复制访问地址");
            copyItem.Click += delegate
            {
                try { Clipboard.SetText(Url()); }
                catch (Exception) { }
            };
            menu.Items.Add(copyItem);

            menu.Items.Add(new ToolStripSeparator());

            ToolStripMenuItem autoItem = new ToolStripMenuItem("开机自动启动");
            autoItem.Checked = Autostart.IsEnabled();
            autoItem.Click += delegate
            {
                bool target = !autoItem.Checked;
                if (Autostart.SetEnabled(target, Application.ExecutablePath)) autoItem.Checked = target;
            };
            menu.Items.Add(autoItem);

            menu.Items.Add(new ToolStripSeparator());

            ToolStripMenuItem quitItem = new ToolStripMenuItem("退出");
            quitItem.Click += delegate { ExitApp(); };
            menu.Items.Add(quitItem);

            _tray.ContextMenuStrip = menu;
            _tray.DoubleClick += delegate { OpenBrowser(); };
            _tray.ShowBalloonTip(
                3000, "局域网文件桥已启动",
                Url() + "\n令牌 " + _cfg.Token,
                ToolTipIcon.Info);
        }

        private static string Url()
        {
            string ip = NetInfo.BestAddress();
            if (ip.Length == 0) ip = "127.0.0.1";
            return "http://" + ip + ":" + _cfg.Port + "/";
        }

        private static void OpenBrowser()
        {
            try
            {
                string ip = NetInfo.BestAddress();
                if (ip.Length == 0) ip = "127.0.0.1";
                Process.Start("http://" + ip + ":" + _cfg.Port + "/?token=" + _cfg.Token);
            }
            catch (Exception ex)
            {
                MessageBox.Show("无法打开浏览器：\n" + ex.Message, "局域网文件桥",
                    MessageBoxButtons.OK, MessageBoxIcon.Warning);
            }
        }

        private static void ExitApp()
        {
            try { if (_tray != null) { _tray.Visible = false; _tray.Dispose(); } }
            catch (Exception) { }
            try { if (_server != null) _server.Stop(); }
            catch (Exception) { }
            try { if (_discovery != null) _discovery.Stop(); }
            catch (Exception) { }
            Application.Exit();
        }

        /// <summary>运行时画一个灰白配色的托盘图标，免去外部 ico 依赖</summary>
        private static Icon MakeIcon()
        {
            Bitmap bmp = new Bitmap(32, 32);
            using (Graphics g = Graphics.FromImage(bmp))
            {
                g.SmoothingMode = SmoothingMode.AntiAlias;
                g.Clear(Color.White);
                using (SolidBrush dark = new SolidBrush(Color.FromArgb(24, 24, 24)))
                using (SolidBrush mid = new SolidBrush(Color.FromArgb(150, 150, 150)))
                {
                    g.FillRectangle(dark, 6, 10, 8, 15);
                    g.FillRectangle(mid, 7, 12, 6, 11);
                    g.FillRectangle(dark, 18, 6, 10, 13);
                    g.FillRectangle(mid, 19, 8, 8, 9);
                    g.FillRectangle(dark, 16, 21, 14, 2);
                }
            }
            IntPtr handle = bmp.GetHicon();
            Icon icon = Icon.FromHandle(handle);
            bmp.Dispose();
            return icon;
        }
    }
}