using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using Microsoft.Win32;

namespace WiFiBridge
{
    /// <summary>本机局域网地址枚举</summary>
    public static class NetInfo
    {
        public class Addr
        {
            public string Ip;
            public string Iface;
        }

        public static List<Addr> LanAddresses()
        {
            List<Addr> list = new List<Addr>();
            try
            {
                foreach (NetworkInterface ni in NetworkInterface.GetAllNetworkInterfaces())
                {
                    if (ni.OperationalStatus != OperationalStatus.Up) continue;
                    if (ni.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
                    foreach (UnicastIPAddressInformation ua in ni.GetIPProperties().UnicastAddresses)
                    {
                        if (ua.Address.AddressFamily != AddressFamily.InterNetwork) continue;
                        string ip = ua.Address.ToString();
                        if (ip.StartsWith("169.254.")) continue;
                        Addr a = new Addr();
                        a.Ip = ip;
                        a.Iface = ni.Name;
                        list.Add(a);
                    }
                }
            }
            catch (Exception) { }
            return list;
        }

        /// <summary>优先返回 192.168 / 10. / 172.16-31 的真实局域网地址</summary>
        public static string BestAddress()
        {
            List<Addr> all = LanAddresses();
            foreach (Addr a in all) if (a.Ip.StartsWith("192.168.")) return a.Ip;
            foreach (Addr a in all) if (a.Ip.StartsWith("10.")) return a.Ip;
            foreach (Addr a in all)
            {
                if (a.Ip.StartsWith("172."))
                {
                    int second = 0;
                    int.TryParse(a.Ip.Split('.')[1], out second);
                    if (second >= 16 && second <= 31) return a.Ip;
                }
            }
            return all.Count > 0 ? all[0].Ip : "";
        }
    }

    /// <summary>开机自启：写 HKCU 的 Run 键，登录后静默启动，不需要管理员</summary>
    public static class Autostart
    {
        private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
        private const string ValueName = "WiFiBridge";

        public static bool IsEnabled()
        {
            try
            {
                using (RegistryKey k = Registry.CurrentUser.OpenSubKey(RunKey, false))
                {
                    if (k == null) return false;
                    object v = k.GetValue(ValueName);
                    return v != null && v.ToString().Trim().Length > 0;
                }
            }
            catch (Exception) { return false; }
        }

        public static bool SetEnabled(bool on, string exePath)
        {
            try
            {
                using (RegistryKey k = Registry.CurrentUser.CreateSubKey(RunKey))
                {
                    if (k == null) return false;
                    if (on) k.SetValue(ValueName, "\"" + exePath + "\" --minimized");
                    else k.DeleteValue(ValueName, false);
                }
                return true;
            }
            catch (Exception) { return false; }
        }
    }

    /// <summary>路径解析与越权校验</summary>
    public static class PathSafety
    {
        public static List<string> Drives()
        {
            List<string> result = new List<string>();
            try
            {
                foreach (DriveInfo d in DriveInfo.GetDrives())
                {
                    if (!d.IsReady) continue;
                    if (d.DriveType != DriveType.Fixed && d.DriveType != DriveType.Removable) continue;
                    result.Add(d.Name);
                }
            }
            catch (Exception) { }
            return result;
        }

        public static bool IsInside(string child, string parent)
        {
            string c = Path.GetFullPath(child).TrimEnd('\\');
            string p = Path.GetFullPath(parent).TrimEnd('\\');
            if (string.Equals(c, p, StringComparison.OrdinalIgnoreCase)) return true;
            return c.StartsWith(p + "\\", StringComparison.OrdinalIgnoreCase);
        }

        /// <summary>把输入解析成绝对路径；roots 非空时限定在其内</summary>
        public static string ResolveSafe(string input, List<string> roots, out string error)
        {
            error = null;
            if (input == null || input.Trim().Length == 0)
            {
                error = "缺少 path 参数";
                return null;
            }
            string full;
            try
            {
                full = Path.GetFullPath(input);
            }
            catch (Exception ex)
            {
                error = "无效路径: " + ex.Message;
                return null;
            }

            if (roots != null && roots.Count > 0)
            {
                bool allowed = false;
                foreach (string r in roots)
                {
                    if (IsInside(full, r)) { allowed = true; break; }
                }
                if (!allowed)
                {
                    error = "路径不在允许的根目录内: " + full;
                    return null;
                }
            }
            else
            {
                if (Path.GetPathRoot(full) == null || Path.GetPathRoot(full).Trim().Length == 0)
                {
                    error = "无效路径: " + full;
                    return null;
                }
            }
            return full;
        }

        /// <summary>目标同名时自动加序号，避免覆盖</summary>
        public static string UniqueTarget(string dir, string name)
        {
            string target = Path.Combine(dir, name);
            if (!File.Exists(target) && !Directory.Exists(target)) return target;

            string baseName = Path.GetFileNameWithoutExtension(name);
            string ext = Path.GetExtension(name);
            for (int i = 1; i < 10000; i++)
            {
                target = Path.Combine(dir, baseName + " (" + i + ")" + ext);
                if (!File.Exists(target) && !Directory.Exists(target)) return target;
            }
            return Path.Combine(dir, Guid.NewGuid().ToString("N") + ext);
        }

        public static void CopyRecursive(string src, string dest)
        {
            if (Directory.Exists(src))
            {
                Directory.CreateDirectory(dest);
                foreach (string d in Directory.GetDirectories(src))
                {
                    CopyRecursive(d, Path.Combine(dest, Path.GetFileName(d)));
                }
                foreach (string f in Directory.GetFiles(src))
                {
                    Directory.CreateDirectory(dest);
                    File.Copy(f, Path.Combine(dest, Path.GetFileName(f)), true);
                }
            }
            else
            {
                string parent = Path.GetDirectoryName(dest);
                if (!string.IsNullOrEmpty(parent)) Directory.CreateDirectory(parent);
                File.Copy(src, dest, true);
            }
        }
    }
}