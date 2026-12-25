using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Reflection;
using System.Text;
using System.Threading;

namespace WiFiBridge
{
    public class HttpRequest
    {
        public string Method = "GET";
        public string Path = "/";
        public Dictionary<string, string> Query = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        public Dictionary<string, string> Headers = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        public long ContentLength = 0;

        public string Q(string key)
        {
            string v;
            return Query.TryGetValue(key, out v) ? v : null;
        }

        public string H(string key)
        {
            string v;
            return Headers.TryGetValue(key, out v) ? v : null;
        }

        public static HttpRequest Read(Stream s)
        {
            string requestLine = ReadLine(s);
            if (requestLine == null || requestLine.Trim().Length == 0) return null;

            string[] parts = requestLine.Split(' ');
            if (parts.Length < 2) return null;

            HttpRequest req = new HttpRequest();
            req.Method = parts[0].ToUpperInvariant();
            string target = parts[1];

            string line;
            while ((line = ReadLine(s)) != null && line.Length > 0)
            {
                int idx = line.IndexOf(':');
                if (idx <= 0) continue;
                string name = line.Substring(0, idx).Trim().ToLowerInvariant();
                string value = line.Substring(idx + 1).Trim();
                req.Headers[name] = value;
            }

            int q = target.IndexOf('?');
            string rawPath = q >= 0 ? target.Substring(0, q) : target;
            string rawQuery = q >= 0 ? target.Substring(q + 1) : "";
            req.Path = Decode(rawPath);
            if (req.Path.Length == 0) req.Path = "/";

            if (rawQuery.Length > 0)
            {
                foreach (string pair in rawQuery.Split('&'))
                {
                    if (pair.Length == 0) continue;
                    int eq = pair.IndexOf('=');
                    if (eq < 0) continue;
                    string k = Decode(pair.Substring(0, eq));
                    string v = Decode(pair.Substring(eq + 1));
                    req.Query[k] = v;
                }
            }

            long len;
            if (long.TryParse(req.H("content-length"), out len)) req.ContentLength = len;
            return req;
        }

        private static string Decode(string s)
        {
            try
            {
                return Uri.UnescapeDataString(s.Replace("+", " "));
            }
            catch (Exception)
            {
                return s;
            }
        }

        private static string ReadLine(Stream s)
        {
            StringBuilder sb = new StringBuilder(64);
            while (true)
            {
                int b = s.ReadByte();
                if (b < 0) return sb.Length > 0 ? sb.ToString() : null;
                if (b == '\n')
                {
                    if (sb.Length > 0 && sb[sb.Length - 1] == '\r') sb.Length--;
                    return sb.ToString();
                }
                sb.Append((char)b);
                if (sb.Length > 8192) return sb.ToString();
            }
        }
    }

    public class HttpFileServer
    {
        private readonly AppConfig _cfg;
        private readonly string _baseDir;
        private TcpListener _listener;
        private volatile bool _running;

        public HttpFileServer(AppConfig cfg, string baseDir)
        {
            _cfg = cfg;
            _baseDir = baseDir;
        }

        public void Start()
        {
            _listener = new TcpListener(IPAddress.Any, _cfg.Port);
            _listener.Start();
            _running = true;
            Thread t = new Thread(AcceptLoop);
            t.IsBackground = true;
            t.Start();
        }

        public void Stop()
        {
            _running = false;
            try { if (_listener != null) _listener.Stop(); }
            catch (Exception) { }
        }

        private void AcceptLoop()
        {
            while (_running)
            {
                try
                {
                    TcpClient client = _listener.AcceptTcpClient();
                    ThreadPool.QueueUserWorkItem(delegate(object state)
                    {
                        TcpClient c = (TcpClient)state;
                        try { Handle(c); }
                        catch (Exception) { }
                        finally { try { c.Close(); } catch (Exception) { } }
                    }, client);
                }
                catch (Exception)
                {
                    if (!_running) break;
                }
            }
        }

        private void Handle(TcpClient client)
        {
            client.ReceiveTimeout = 120000;
            client.SendTimeout = 120000;
            NetworkStream raw = client.GetStream();
            BufferedStream stream = new BufferedStream(raw, 65536);

            HttpRequest req = HttpRequest.Read(stream);
            if (req == null) return;

            try
            {
                Route(req, stream);
            }
            catch (Exception ex)
            {
                try
                {
                    Response.Json(stream, 500, "{\"ok\":false,\"error\":" + Json.Escape(ex.Message) + "}");
                }
                catch (Exception) { }
            }
            try { stream.Flush(); } catch (Exception) { }
        }

        private void Route(HttpRequest req, Stream s)
        {
            if (req.Method == "OPTIONS")
            {
                Response.Head(s, 204, null, -1, null);
                return;
            }

            if (req.Path == "/" || req.Path.Equals("/index.html", StringComparison.OrdinalIgnoreCase))
            {
                ServeIndex(s);
                return;
            }

            if (!req.Path.StartsWith("/api/", StringComparison.OrdinalIgnoreCase))
            {
                Response.Json(s, 404, "{\"ok\":false,\"error\":\"未找到\"}");
                return;
            }

            if (!TokenOk(req))
            {
                Response.Json(s, 401, "{\"ok\":false,\"error\":\"令牌无效，请检查连接设置\"}");
                return;
            }

            switch (req.Path.ToLowerInvariant())
            {
                case "/api/info":
                    Api.Info(req, s, _cfg);
                    return;
                case "/api/list":
                    Api.List(req, s, _cfg);
                    return;
                case "/api/download":
                    Api.Download(req, s, _cfg);
                    return;
                case "/api/mkdir":
                    Api.Mkdir(req, s, _cfg);
                    return;
                case "/api/rename":
                    Api.Rename(req, s, _cfg);
                    return;
                case "/api/move":
                    Api.MoveOrCopy(req, s, _cfg, false);
                    return;
                case "/api/copy":
                    Api.MoveOrCopy(req, s, _cfg, true);
                    return;
                case "/api/delete":
                    Api.Delete(req, s, _cfg);
                    return;
                case "/api/upload/init":
                    Api.UploadInit(req, s, _cfg);
                    return;
                case "/api/upload/chunk":
                    Api.UploadChunk(req, s, _cfg);
                    return;
                case "/api/upload/status":
                    Api.UploadStatus(req, s, _cfg);
                    return;
                case "/api/upload/complete":
                    Api.UploadComplete(req, s, _cfg);
                    return;
                default:
                    Response.Json(s, 404, "{\"ok\":false,\"error\":\"未知接口\"}");
                    return;
            }
        }

        private bool TokenOk(HttpRequest req)
        {
            string header = req.H("x-token");
            if (header != null && header == _cfg.Token) return true;
            string fromQuery = req.Q("token");
            return fromQuery != null && fromQuery == _cfg.Token;
        }

        private void ServeIndex(Stream s)
        {
            try
            {
                Assembly asm = Assembly.GetExecutingAssembly();
                using (Stream res = asm.GetManifestResourceStream("WiFiBridge.index.html"))
                {
                    if (res == null)
                    {
                        Response.Text(s, 500, "页面资源缺失");
                        return;
                    }
                    MemoryStream ms = new MemoryStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = res.Read(buf, 0, buf.Length)) > 0) ms.Write(buf, 0, n);
                    Response.Head(s, 200, "text/html; charset=utf-8", ms.Length, null);
                    byte[] data = ms.ToArray();
                    s.Write(data, 0, data.Length);
                }
            }
            catch (Exception ex)
            {
                Response.Text(s, 500, ex.Message);
            }
        }
    }

    /// <summary>HTTP 响应输出助手</summary>
    public static class Response
    {
        private static string Reason(int code)
        {
            switch (code)
            {
                case 200: return "OK";
                case 204: return "No Content";
                case 206: return "Partial Content";
                case 400: return "Bad Request";
                case 401: return "Unauthorized";
                case 403: return "Forbidden";
                case 404: return "Not Found";
                case 405: return "Method Not Allowed";
                case 409: return "Conflict";
                case 416: return "Range Not Satisfiable";
                default: return "Error";
            }
        }

        public static void Head(Stream s, int code, string contentType, long contentLength, string extra)
        {
            StringBuilder sb = new StringBuilder(256);
            sb.Append("HTTP/1.1 ").Append(code).Append(' ').Append(Reason(code)).Append("\r\n");
            sb.Append("Server: WiFiBridge\r\n");
            sb.Append("Access-Control-Allow-Origin: *\r\n");
            sb.Append("Access-Control-Allow-Headers: Content-Type, X-Token, Range\r\n");
            sb.Append("Access-Control-Allow-Methods: GET, POST, PUT, OPTIONS, HEAD\r\n");
            if (contentType != null) sb.Append("Content-Type: ").Append(contentType).Append("\r\n");
            if (contentLength >= 0) sb.Append("Content-Length: ").Append(contentLength).Append("\r\n");
            if (extra != null) sb.Append(extra);
            sb.Append("Connection: close\r\n\r\n");
            byte[] b = Encoding.UTF8.GetBytes(sb.ToString());
            s.Write(b, 0, b.Length);
        }

        public static void Json(Stream s, int code, string json)
        {
            byte[] body = Encoding.UTF8.GetBytes(json);
            Head(s, code, "application/json; charset=utf-8", body.Length, "Cache-Control: no-store\r\n");
            s.Write(body, 0, body.Length);
        }

        public static void Text(Stream s, int code, string text)
        {
            byte[] body = Encoding.UTF8.GetBytes(text);
            Head(s, code, "text/plain; charset=utf-8", body.Length, null);
            s.Write(body, 0, body.Length);
        }

        public static void Error(Stream s, int code, string message)
        {
            Json(s, code, "{\"ok\":false,\"error\":" + WiFiBridge.Json.Escape(message) + "}");
        }

        public static void Ok(Stream s)
        {
            Json(s, 200, "{\"ok\":true}");
        }
    }
}