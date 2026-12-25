using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Text;

namespace WiFiBridge
{
    /// <summary>应用配置，落盘为 EXE 同目录下的 config.json</summary>
    public class AppConfig
    {
        public string DeviceName = Environment.MachineName;
        public int Port = 8787;
        public int DiscoveryPort = 8788;
        public string Token = "";
        public List<string> Roots = new List<string>();
        public bool ReadOnly = false;
        public int ChunkSize = 4 * 1024 * 1024;

        public static AppConfig Load(string path)
        {
            AppConfig cfg = new AppConfig();

            if (File.Exists(path))
            {
                try
                {
                    string text = File.ReadAllText(path, Encoding.UTF8);
                    Dictionary<string, object> map = Json.AsObject(Json.Parse(text));
                    if (map != null)
                    {
                        cfg.DeviceName = Json.GetString(map, "deviceName", cfg.DeviceName);
                        cfg.Port = Json.GetInt(map, "port", cfg.Port);
                        cfg.DiscoveryPort = Json.GetInt(map, "discoveryPort", cfg.DiscoveryPort);
                        cfg.Token = Json.GetString(map, "token", cfg.Token);
                        cfg.ReadOnly = Json.GetBool(map, "readOnly", cfg.ReadOnly);
                        cfg.ChunkSize = Json.GetInt(map, "chunkSize", cfg.ChunkSize);
                        cfg.Roots = Json.GetStringArray(map, "roots");
                    }
                }
                catch (Exception)
                {
                    // 配置损坏时按默认值继续，不阻断启动
                }
            }

            if (cfg.Token == null || cfg.Token.Trim().Length == 0) cfg.Token = NewToken();
            if (cfg.ChunkSize < 64 * 1024) cfg.ChunkSize = 4 * 1024 * 1024;

            cfg.Save(path);
            return cfg;
        }

        public void Save(string path)
        {
            StringBuilder sb = new StringBuilder();
            sb.Append("{\r\n");
            sb.Append("  \"deviceName\": ").Append(Json.Escape(DeviceName)).Append(",\r\n");
            sb.Append("  \"port\": ").Append(Port).Append(",\r\n");
            sb.Append("  \"discoveryPort\": ").Append(DiscoveryPort).Append(",\r\n");
            sb.Append("  \"token\": ").Append(Json.Escape(Token)).Append(",\r\n");
            sb.Append("  \"roots\": [");
            for (int i = 0; i < Roots.Count; i++)
            {
                if (i > 0) sb.Append(", ");
                sb.Append(Json.Escape(Roots[i]));
            }
            sb.Append("],\r\n");
            sb.Append("  \"readOnly\": ").Append(ReadOnly ? "true" : "false").Append(",\r\n");
            sb.Append("  \"chunkSize\": ").Append(ChunkSize).Append("\r\n");
            sb.Append("}\r\n");
            File.WriteAllText(path, sb.ToString(), new UTF8Encoding(false));
        }

        private static string NewToken()
        {
            byte[] buf = new byte[12];
            using (System.Security.Cryptography.RandomNumberGenerator rng = System.Security.Cryptography.RandomNumberGenerator.Create())
            {
                rng.GetBytes(buf);
            }
            StringBuilder sb = new StringBuilder();
            foreach (byte b in buf) sb.Append(b.ToString("x2", CultureInfo.InvariantCulture));
            return sb.ToString();
        }
    }
}