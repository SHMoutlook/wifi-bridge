using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Text;

namespace WiFiBridge
{
    /// <summary>所有 REST 接口的实现，协议与 Node 版完全一致</summary>
    public static class Api
    {
        public const string Version = "0.3.0";

        // ------------------------------------------------------------ 基础

        public static void Info(HttpRequest req, Stream s, AppConfig cfg)
        {
            StringBuilder sb = new StringBuilder(512);
            sb.Append("{\"ok\":true,\"app\":\"wifibridge\"");
            sb.Append(",\"version\":").Append(Json.Escape(Version));
            sb.Append(",\"deviceName\":").Append(Json.Escape(cfg.DeviceName));
            sb.Append(",\"platform\":\"win32\"");
            sb.Append(",\"readOnly\":").Append(cfg.ReadOnly ? "true" : "false");
            sb.Append(",\"roots\":");
            if (cfg.Roots.Count == 0) sb.Append("null");
            else
            {
                sb.Append('[');
                for (int i = 0; i < cfg.Roots.Count; i++)
                {
                    if (i > 0) sb.Append(',');
                    sb.Append(Json.Escape(cfg.Roots[i]));
                }
                sb.Append(']');
            }
            sb.Append(",\"chunkSize\":").Append(cfg.ChunkSize);
            sb.Append(",\"drives\":[");
            List<string> drives = PathSafety.Drives();
            for (int i = 0; i < drives.Count; i++)
            {
                if (i > 0) sb.Append(',');
                string letter = drives[i].TrimEnd('\\');
                sb.Append("{\"name\":").Append(Json.Escape(letter));
                sb.Append(",\"path\":").Append(Json.Escape(drives[i])).Append('}');
            }
            sb.Append(']');
            AppendKnownFolders(sb);
            sb.Append('}');
            Response.Json(s, 200, sb.ToString());
        }

        /// <summary>电脑侧常用目录，供手机端「快速定位」使用</summary>
        private static void AppendKnownFolders(StringBuilder sb)
        {
            string profile = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);

            sb.Append(",\"knownFolders\":[");
            bool first = true;
            AddFolder(sb, ref first, "桌面", Environment.GetFolderPath(Environment.SpecialFolder.Desktop));
            AddFolder(sb, ref first, "文档", Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments));
            AddFolder(sb, ref first, "下载", string.IsNullOrEmpty(profile) ? "" : Path.Combine(profile, "Downloads"));
            AddFolder(sb, ref first, "图片", Environment.GetFolderPath(Environment.SpecialFolder.MyPictures));
            AddFolder(sb, ref first, "音乐", Environment.GetFolderPath(Environment.SpecialFolder.MyMusic));
            AddFolder(sb, ref first, "视频", Environment.GetFolderPath(Environment.SpecialFolder.MyVideos));
            AddFolder(sb, ref first, "用户目录", profile);
            sb.Append(']');
        }

        private static void AddFolder(StringBuilder sb, ref bool first, string label, string path)
        {
            if (string.IsNullOrEmpty(path)) return;
            if (!Directory.Exists(path)) return;
            if (!first) sb.Append(',');
            first = false;
            sb.Append("{\"name\":").Append(Json.Escape(label));
            sb.Append(",\"path\":").Append(Json.Escape(path)).Append('}');
        }

        public static void List(HttpRequest req, Stream s, AppConfig cfg)
        {
            string raw = req.Q("path");
            if (raw == null) raw = "";

            if (raw.Trim().Length == 0)
            {
                StringBuilder sb = new StringBuilder(256);
                sb.Append("{\"ok\":true,\"path\":\"\",\"parent\":null,\"isDrives\":true,\"entries\":[");
                List<string> drives = PathSafety.Drives();
                for (int i = 0; i < drives.Count; i++)
                {
                    if (i > 0) sb.Append(',');
                    string letter = drives[i].TrimEnd('\\');
                    sb.Append("{\"name\":").Append(Json.Escape(letter));
                    sb.Append(",\"path\":").Append(Json.Escape(drives[i]));
                    sb.Append(",\"type\":\"dir\",\"size\":0,\"mtime\":0,\"hidden\":false}");
                }
                sb.Append("]}");
                Response.Json(s, 200, sb.ToString());
                return;
            }

            string err;
            string dir = PathSafety.ResolveSafe(raw, cfg.Roots, out err);
            if (dir == null) { Response.Error(s, 400, err); return; }
            if (!Directory.Exists(dir)) { Response.Error(s, 404, "目录不存在: " + dir); return; }

            List<EntryInfo> entries = new List<EntryInfo>();
            try
            {
                DirectoryInfo di = new DirectoryInfo(dir);
                foreach (FileSystemInfo fsi in di.GetFileSystemInfos())
                {
                    try
                    {
                        EntryInfo e = new EntryInfo();
                        e.Name = fsi.Name;
                        e.Path = fsi.FullName;
                        e.IsDir = (fsi.Attributes & FileAttributes.Directory) == FileAttributes.Directory;
                        if (e.IsDir) e.Size = 0;
                        else e.Size = ((FileInfo)fsi).Length;
                        e.MTime = (long)(fsi.LastWriteTime.ToUniversalTime() - new DateTime(1970, 1, 1, 0, 0, 0, DateTimeKind.Utc)).TotalMilliseconds;
                        entries.Add(e);
                    }
                    catch (Exception) { }
                }
            }
            catch (Exception ex)
            {
                Response.Error(s, 500, ex.Message);
                return;
            }

            entries.Sort(delegate(EntryInfo a, EntryInfo b)
            {
                if (a.IsDir != b.IsDir) return a.IsDir ? -1 : 1;
                return string.Compare(a.Name, b.Name, StringComparison.CurrentCultureIgnoreCase);
            });

            StringBuilder outSb = new StringBuilder(4096);
            outSb.Append("{\"ok\":true,\"path\":").Append(Json.Escape(dir));
            string parent = Path.GetDirectoryName(dir.TrimEnd('\\'));
            if (parent == null || parent == dir) outSb.Append(",\"parent\":null");
            else outSb.Append(",\"parent\":").Append(Json.Escape(parent));
            outSb.Append(",\"isDrives\":false,\"entries\":[");
            for (int i = 0; i < entries.Count; i++)
            {
                if (i > 0) outSb.Append(',');
                EntryInfo e = entries[i];
                outSb.Append("{\"name\":").Append(Json.Escape(e.Name));
                outSb.Append(",\"path\":").Append(Json.Escape(e.Path));
                outSb.Append(",\"type\":\"").Append(e.IsDir ? "dir" : "file").Append('"');
                outSb.Append(",\"size\":").Append(e.Size);
                outSb.Append(",\"mtime\":").Append(e.MTime);
                outSb.Append(",\"hidden\":").Append(e.Name.StartsWith(".") ? "true" : "false").Append('}');
            }
            outSb.Append("]}");
            Response.Json(s, 200, outSb.ToString());
        }

        // ------------------------------------------------------------ 下载

        public static void Download(HttpRequest req, Stream s, AppConfig cfg)
        {
            string err;
            string path = PathSafety.ResolveSafe(req.Q("path"), cfg.Roots, out err);
            if (path == null) { Response.Error(s, 400, err); return; }
            if (!File.Exists(path)) { Response.Error(s, 404, "文件不存在"); return; }

            FileInfo fi = new FileInfo(path);
            long total = fi.Length;

            StringBuilder extra = new StringBuilder(256);
            extra.Append("Accept-Ranges: bytes\r\n");
            extra.Append("Cache-Control: no-store\r\n");
            extra.Append("Content-Disposition: attachment; filename*=UTF-8''")
                 .Append(Uri.EscapeDataString(fi.Name)).Append("\r\n");
            extra.Append("X-Total-Size: ").Append(total).Append("\r\n");
            extra.Append("X-Chunk-Size: ").Append(cfg.ChunkSize).Append("\r\n");

            if (total == 0)
            {
                Response.Head(s, 200, "application/octet-stream", 0, extra.ToString());
                return;
            }

            long start = 0;
            long end = total - 1;
            bool partial = false;

            string range = req.H("range");
            if (!string.IsNullOrEmpty(range) && range.StartsWith("bytes=", StringComparison.OrdinalIgnoreCase))
            {
                string spec = range.Substring(6).Trim();
                int dash = spec.IndexOf('-');
                if (dash >= 0)
                {
                    string a = spec.Substring(0, dash).Trim();
                    string b = spec.Substring(dash + 1).Trim();
                    if (a.Length == 0)
                    {
                        long suffix;
                        if (long.TryParse(b, out suffix))
                        {
                            start = Math.Max(0, total - suffix);
                            end = total - 1;
                        }
                    }
                    else
                    {
                        long.TryParse(a, out start);
                        if (b.Length == 0) end = total - 1;
                        else long.TryParse(b, out end);
                    }
                    partial = true;
                }
            }

            if (start < 0) start = 0;
            if (end >= total) end = total - 1;
            if (start > end || start >= total)
            {
                Response.Head(s, 416, null, 0, "Content-Range: bytes */" + total + "\r\n");
                return;
            }

            long len = end - start + 1;
            if (partial)
            {
                extra.Append("Content-Range: bytes ").Append(start).Append('-').Append(end)
                     .Append('/').Append(total).Append("\r\n");
            }
            Response.Head(s, partial ? 206 : 200, "application/octet-stream", len, extra.ToString());
            if (req.Method == "HEAD") return;

            using (FileStream fs = new FileStream(path, FileMode.Open, FileAccess.Read,
                FileShare.ReadWrite | FileShare.Delete, 262144))
            {
                fs.Seek(start, SeekOrigin.Begin);
                byte[] buf = new byte[262144];
                long remain = len;
                while (remain > 0)
                {
                    int want = (int)Math.Min((long)buf.Length, remain);
                    int n = fs.Read(buf, 0, want);
                    if (n <= 0) break;
                    s.Write(buf, 0, n);
                    remain -= n;
                }
            }
        }

        // ------------------------------------------------------------ 文件操作

        public static void Mkdir(HttpRequest req, Stream s, AppConfig cfg)
        {
            if (cfg.ReadOnly) { Response.Error(s, 403, "服务处于只读模式"); return; }
            Dictionary<string, object> body = ReadJson(req, s);
            if (body == null) return;

            string err;
            string path = PathSafety.ResolveSafe(Json.GetString(body, "path", ""), cfg.Roots, out err);
            if (path == null) { Response.Error(s, 400, err); return; }

            Directory.CreateDirectory(path);
            Response.Json(s, 200, "{\"ok\":true,\"path\":" + Json.Escape(path) + "}");
        }

        public static void Rename(HttpRequest req, Stream s, AppConfig cfg)
        {
            if (cfg.ReadOnly) { Response.Error(s, 403, "服务处于只读模式"); return; }
            Dictionary<string, object> body = ReadJson(req, s);
            if (body == null) return;

            string err;
            string path = PathSafety.ResolveSafe(Json.GetString(body, "path", ""), cfg.Roots, out err);
            if (path == null) { Response.Error(s, 400, err); return; }

            string name = Json.GetString(body, "name", "");
            if (name.Trim().Length == 0) { Response.Error(s, 400, "目标名称非法"); return; }
            if (name.IndexOfAny(new char[] { '\\', '/', ':', '*', '?', '"', '<', '>', '|' }) >= 0)
            {
                Response.Error(s, 400, "目标名称非法");
                return;
            }

            string dir = Path.GetDirectoryName(path);
            string target = Path.Combine(dir, name);
            if (File.Exists(target) || Directory.Exists(target)) { Response.Error(s, 409, "同名文件已存在"); return; }

            if (Directory.Exists(path)) Directory.Move(path, target);
            else File.Move(path, target);

            Response.Json(s, 200, "{\"ok\":true,\"path\":" + Json.Escape(target) + "}");
        }

        public static void MoveOrCopy(HttpRequest req, Stream s, AppConfig cfg, bool isCopy)
        {
            if (cfg.ReadOnly) { Response.Error(s, 403, "服务处于只读模式"); return; }
            Dictionary<string, object> body = ReadJson(req, s);
            if (body == null) return;

            List<string> targets = Json.GetStringArray(body, "targets");
            if (targets.Count == 0) { Response.Error(s, 400, "缺少 targets"); return; }

            string err;
            string dest = PathSafety.ResolveSafe(Json.GetString(body, "dest", ""), cfg.Roots, out err);
            if (dest == null) { Response.Error(s, 400, err); return; }
            if (!Directory.Exists(dest)) { Response.Error(s, 400, "目标目录不存在"); return; }

            StringBuilder done = new StringBuilder();
            StringBuilder errors = new StringBuilder();
            int doneCount = 0;
            int errCount = 0;

            foreach (string item in targets)
            {
                string srcErr;
                string src = PathSafety.ResolveSafe(item, cfg.Roots, out srcErr);
                if (src == null) { AppendError(errors, ref errCount, item, srcErr); continue; }

                try
                {
                    string target = Path.Combine(dest, Path.GetFileName(src.TrimEnd('\\')));
                    if (string.Equals(target, src, StringComparison.OrdinalIgnoreCase))
                    {
                        AppendError(errors, ref errCount, item, "源与目标相同");
                        continue;
                    }
                    if (File.Exists(target) || Directory.Exists(target))
                    {
                        target = PathSafety.UniqueTarget(dest, Path.GetFileName(src.TrimEnd('\\')));
                    }

                    if (isCopy)
                    {
                        PathSafety.CopyRecursive(src, target);
                    }
                    else
                    {
                        if (Directory.Exists(src)) Directory.Move(src, target);
                        else File.Move(src, target);
                    }
                    if (doneCount++ > 0) done.Append(',');
                    done.Append(Json.Escape(target));
                }
                catch (Exception ex)
                {
                    AppendError(errors, ref errCount, item, ex.Message);
                }
            }

            Response.Json(s, 200, "{\"ok\":" + (errCount == 0 ? "true" : "false") +
                ",\"done\":[" + done + "],\"errors\":[" + errors + "]}");
        }

        public static void Delete(HttpRequest req, Stream s, AppConfig cfg)
        {
            if (cfg.ReadOnly) { Response.Error(s, 403, "服务处于只读模式"); return; }
            Dictionary<string, object> body = ReadJson(req, s);
            if (body == null) return;

            List<string> targets = Json.GetStringArray(body, "targets");
            if (targets.Count == 0) { Response.Error(s, 400, "缺少 targets"); return; }

            StringBuilder done = new StringBuilder();
            StringBuilder errors = new StringBuilder();
            int doneCount = 0;
            int errCount = 0;

            foreach (string item in targets)
            {
                string err;
                string path = PathSafety.ResolveSafe(item, cfg.Roots, out err);
                if (path == null) { AppendError(errors, ref errCount, item, err); continue; }
                try
                {
                    if (Directory.Exists(path)) Directory.Delete(path, true);
                    else if (File.Exists(path)) File.Delete(path);
                    if (doneCount++ > 0) done.Append(',');
                    done.Append(Json.Escape(path));
                }
                catch (Exception ex)
                {
                    AppendError(errors, ref errCount, item, ex.Message);
                }
            }

            Response.Json(s, 200, "{\"ok\":" + (errCount == 0 ? "true" : "false") +
                ",\"done\":[" + done + "],\"errors\":[" + errors + "]}");
        }

        // ------------------------------------------------------------ 上传

        public static void UploadInit(HttpRequest req, Stream s, AppConfig cfg)
        {
            if (cfg.ReadOnly) { Response.Error(s, 403, "服务处于只读模式"); return; }
            Dictionary<string, object> body = ReadJson(req, s);
            if (body == null) return;

            string err;
            string path = PathSafety.ResolveSafe(Json.GetString(body, "path", ""), cfg.Roots, out err);
            if (path == null) { Response.Error(s, 400, err); return; }

            long size = Json.GetLong(body, "size", -1);
            if (size < 0) { Response.Error(s, 400, "size 非法"); return; }
            long mtime = Json.GetLong(body, "mtime", 0);

            string uploadId = UploadIdFor(path, size, mtime);
            string dir = ChunkDir(uploadId);
            Directory.CreateDirectory(dir);

            List<int> received = FilterChunks(dir, ReceivedChunks(dir), size, (int)cfg.ChunkSize);
            int totalChunks = (int)Math.Max(1, (size + cfg.ChunkSize - 1) / cfg.ChunkSize);

            StringBuilder sb = new StringBuilder(512);
            sb.Append("{\"ok\":true,\"uploadId\":").Append(Json.Escape(uploadId));
            sb.Append(",\"chunkSize\":").Append(cfg.ChunkSize);
            sb.Append(",\"totalChunks\":").Append(totalChunks);
            sb.Append(",\"totalSize\":").Append(size);
            sb.Append(",\"received\":[");
            for (int i = 0; i < received.Count; i++)
            {
                if (i > 0) sb.Append(',');
                sb.Append(received[i]);
            }
            sb.Append("]}");
            Response.Json(s, 200, sb.ToString());
        }

        public static void UploadChunk(HttpRequest req, Stream s, AppConfig cfg)
        {
            if (cfg.ReadOnly) { Response.Error(s, 403, "服务处于只读模式"); return; }

            string uploadId = req.Q("uploadId");
            int index;
            if (uploadId == null || !int.TryParse(req.Q("index"), out index) || index < 0)
            {
                Response.Error(s, 400, "参数非法");
                return;
            }

            string dir = ChunkDir(uploadId);
            Directory.CreateDirectory(dir);
            string tmp = Path.Combine(dir, index.ToString(CultureInfo.InvariantCulture) + ".part.tmp");
            string final = Path.Combine(dir, index.ToString(CultureInfo.InvariantCulture) + ".part");

            long len = req.ContentLength;
            try
            {
                using (FileStream fs = new FileStream(tmp, FileMode.Create, FileAccess.Write, FileShare.None, 262144))
                {
                    byte[] buf = new byte[262144];
                    long remain = len;
                    while (remain > 0)
                    {
                        int want = (int)Math.Min((long)buf.Length, remain);
                        int n = s.Read(buf, 0, want);
                        if (n <= 0) break;
                        fs.Write(buf, 0, n);
                        remain -= n;
                    }
                }
                if (File.Exists(final)) File.Delete(final);
                File.Move(tmp, final);
            }
            catch (Exception ex)
            {
                Response.Error(s, 500, "分片写入失败: " + ex.Message);
                return;
            }

            long written = new FileInfo(final).Length;
            Response.Json(s, 200, "{\"ok\":true,\"index\":" + index + ",\"size\":" + written + "}");
        }

        public static void UploadStatus(HttpRequest req, Stream s, AppConfig cfg)
        {
            string uploadId = req.Q("uploadId");
            if (uploadId == null) { Response.Error(s, 400, "缺少 uploadId"); return; }
            List<int> received = ReceivedChunks(ChunkDir(uploadId));
            StringBuilder sb = new StringBuilder(128);
            sb.Append("{\"ok\":true,\"uploadId\":").Append(Json.Escape(uploadId)).Append(",\"received\":[");
            for (int i = 0; i < received.Count; i++)
            {
                if (i > 0) sb.Append(',');
                sb.Append(received[i]);
            }
            sb.Append("]}");
            Response.Json(s, 200, sb.ToString());
        }

        public static void UploadComplete(HttpRequest req, Stream s, AppConfig cfg)
        {
            if (cfg.ReadOnly) { Response.Error(s, 403, "服务处于只读模式"); return; }
            Dictionary<string, object> body = ReadJson(req, s);
            if (body == null) return;

            string err;
            string path = PathSafety.ResolveSafe(Json.GetString(body, "path", ""), cfg.Roots, out err);
            if (path == null) { Response.Error(s, 400, err); return; }

            string uploadId = Json.GetString(body, "uploadId", "");
            if (uploadId.Trim().Length == 0) { Response.Error(s, 400, "缺少 uploadId"); return; }
            long size = Json.GetLong(body, "size", 0);

            string dir = ChunkDir(uploadId);
            int totalChunks = (int)Math.Max(1, (size + cfg.ChunkSize - 1) / cfg.ChunkSize);
            List<int> received = FilterChunks(dir, ReceivedChunks(dir), size, (int)cfg.ChunkSize);

            List<int> missing = new List<int>();
            for (int i = 0; i < totalChunks; i++)
            {
                if (!received.Contains(i)) missing.Add(i);
            }
            if (missing.Count > 0)
            {
                StringBuilder mb = new StringBuilder();
                for (int i = 0; i < missing.Count; i++)
                {
                    if (i > 0) mb.Append(',');
                    mb.Append(missing[i]);
                }
                Response.Json(s, 409, "{\"ok\":false,\"error\":\"分片不完整\",\"missing\":[" + mb + "]}");
                return;
            }

            string parent = Path.GetDirectoryName(path);
            if (!string.IsNullOrEmpty(parent)) Directory.CreateDirectory(parent);
            string tmpTarget = path + ".wbtmp";

            try
            {
                using (FileStream outFs = new FileStream(tmpTarget, FileMode.Create, FileAccess.Write, FileShare.None, 262144))
                {
                    for (int i = 0; i < totalChunks; i++)
                    {
                        string chunk = Path.Combine(dir, i.ToString(CultureInfo.InvariantCulture) + ".part");
                        if (!File.Exists(chunk)) continue;
                        using (FileStream inFs = new FileStream(chunk, FileMode.Open, FileAccess.Read, FileShare.ReadWrite, 262144))
                        {
                            byte[] buf = new byte[262144];
                            int n;
                            while ((n = inFs.Read(buf, 0, buf.Length)) > 0) outFs.Write(buf, 0, n);
                        }
                    }
                }

                long actual = new FileInfo(tmpTarget).Length;
                if (size > 0 && actual != size)
                {
                    File.Delete(tmpTarget);
                    // 分片残留本身有问题（客户端会重传完整文件），一并清掉避免下次继续失败
                    try { Directory.Delete(dir, true); } catch (Exception) { }
                    Response.Error(s, 500, "合并后大小不符: 期望 " + size + " 实际 " + actual);
                    return;
                }

                if (File.Exists(path)) File.Delete(path);
                File.Move(tmpTarget, path);
                try { Directory.Delete(dir, true); } catch (Exception) { }

                Response.Json(s, 200, "{\"ok\":true,\"path\":" + Json.Escape(path) + ",\"size\":" + actual + "}");
            }
            catch (Exception ex)
            {
                try { if (File.Exists(tmpTarget)) File.Delete(tmpTarget); } catch (Exception) { }
                Response.Error(s, 500, ex.Message);
            }
        }

        // ------------------------------------------------------------ 助手

        private class EntryInfo
        {
            public string Name;
            public string Path;
            public bool IsDir;
            public long Size;
            public long MTime;
        }

        private static Dictionary<string, object> ReadJson(HttpRequest req, Stream s)
        {
            if (req.ContentLength <= 0) return new Dictionary<string, object>();
            if (req.ContentLength > 4 * 1024 * 1024) return new Dictionary<string, object>();

            byte[] buf = new byte[req.ContentLength];
            int offset = 0;
            while (offset < buf.Length)
            {
                int n = s.Read(buf, offset, buf.Length - offset);
                if (n <= 0) break;
                offset += n;
            }
            string text = Encoding.UTF8.GetString(buf, 0, offset);
            if (text.Trim().Length == 0) return new Dictionary<string, object>();
            try
            {
                Dictionary<string, object> map = Json.AsObject(Json.Parse(text));
                return map != null ? map : new Dictionary<string, object>();
            }
            catch (Exception ex)
            {
                Response.Error(s, 400, "JSON 解析失败: " + ex.Message);
                return null;
            }
        }

        private static void AppendError(StringBuilder sb, ref int count, string path, string message)
        {
            if (count++ > 0) sb.Append(',');
            sb.Append("{\"path\":").Append(Json.Escape(path));
            sb.Append(",\"error\":").Append(Json.Escape(message)).Append('}');
        }

        private static string UploadRoot()
        {
            return Path.Combine(Path.GetTempPath(), "wifibridge-uploads");
        }

        private static string ChunkDir(string uploadId)
        {
            return Path.Combine(UploadRoot(), uploadId);
        }

        private static string UploadIdFor(string absPath, long size, long mtime)
        {
            string key = absPath + "|" + size.ToString(CultureInfo.InvariantCulture) + "|" + mtime.ToString(CultureInfo.InvariantCulture);
            using (System.Security.Cryptography.SHA1 sha = System.Security.Cryptography.SHA1.Create())
            {
                byte[] hash = sha.ComputeHash(Encoding.UTF8.GetBytes(key));
                StringBuilder sb = new StringBuilder(32);
                foreach (byte b in hash) sb.Append(b.ToString("x2", CultureInfo.InvariantCulture));
                return sb.ToString().Substring(0, 16);
            }
        }

        /// <summary>只保留大小正确的分片：中断留下的残片会被删除并视为未收到</summary>
        private static List<int> FilterChunks(string dir, List<int> list, long size, int chunkSize)
        {
            if (size <= 0 || chunkSize <= 0) return list;
            int total = (int)Math.Max(1, (size + chunkSize - 1) / chunkSize);
            List<int> ok = new List<int>();
            foreach (int i in list)
            {
                string p = Path.Combine(dir, i.ToString(CultureInfo.InvariantCulture) + ".part");
                long expect = (i == total - 1) ? size - (long)chunkSize * (total - 1) : chunkSize;
                try
                {
                    if (File.Exists(p) && new FileInfo(p).Length == expect) ok.Add(i);
                    else if (File.Exists(p)) File.Delete(p);
                }
                catch (Exception) { }
            }
            return ok;
        }

        private static List<int> ReceivedChunks(string dir)
        {
            List<int> list = new List<int>();
            try
            {
                if (!Directory.Exists(dir)) return list;
                foreach (string f in Directory.GetFiles(dir, "*.part"))
                {
                    int idx;
                    if (int.TryParse(Path.GetFileNameWithoutExtension(f), out idx) && idx >= 0) list.Add(idx);
                }
                list.Sort();
            }
            catch (Exception) { }
            return list;
        }
    }
}