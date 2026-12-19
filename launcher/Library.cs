using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Net;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Web.Script.Serialization;

namespace SomeVisualsLauncher {
    internal static class Library {
        internal const string GameVersion = "1.21.11";
        private const string Api = "https://api.modrinth.com/v2/";
        internal static readonly string Home = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "SomeVisualsLauncher");
        internal static readonly string Minecraft = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".minecraft");
        internal static readonly string Game = Path.Combine(Home, "instances", "some-visuals");
        internal static readonly string Mods = Path.Combine(Game, "mods");

        private static JavaScriptSerializer Json() { return new JavaScriptSerializer { MaxJsonLength = 16 * 1024 * 1024 }; }
        private static Dictionary<string, object> Obj(object value) { return (Dictionary<string, object>)value; }
        private static object Val(Dictionary<string, object> obj, string key) { object value; return obj.TryGetValue(key, out value) ? value : null; }
        internal static string Text(Dictionary<string, object> obj, string key) { return Convert.ToString(Val(obj, key), CultureInfo.InvariantCulture); }
        private static IEnumerable<Dictionary<string, object>> Rows(object data) {
            return (data as object[] ?? new object[0]).OfType<Dictionary<string, object>>();
        }
        private static WebClient Client() {
            ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12;
            var client = new WebClient { Encoding = Encoding.UTF8 };
            client.Headers[HttpRequestHeader.UserAgent] = "SomeVisualsLauncher/1.0 (desktop Minecraft launcher)";
            return client;
        }
        private static string Get(string url) { using (var client = Client()) return client.DownloadString(url); }
        private static string Encode(string value) { return Uri.EscapeDataString(value); }

        internal static string[] Releases() {
            var root = Obj(Json().DeserializeObject(Get("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")));
            return Rows(Val(root, "versions")).Where(v => Text(v, "type") == "release").Select(v => Text(v, "id")).ToArray();
        }

        internal static Dictionary<string, object>[] Search(string query) {
            string facets = "[[\"project_type:mod\"],[\"categories:fabric\"],[\"versions:" + GameVersion + "\"],[\"client_side:required\",\"client_side:optional\"]]";
            var root = Obj(Json().DeserializeObject(Get(Api + "search?limit=30&query=" + Encode(query) + "&facets=" + Encode(facets))));
            return Rows(Val(root, "hits")).ToArray();
        }

        internal static int Install(string project) {
            var resolved = new Dictionary<string, string>(StringComparer.Ordinal);
            var files = new List<Dictionary<string, object>>();
            Resolve(project, null, resolved, files);
            Directory.CreateDirectory(Mods);
            string staging = Path.Combine(Game, "download-" + Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(staging);
            try {
                foreach (var file in files) {
                    string filename = Text(file, "filename");
                    if (filename != Path.GetFileName(filename) || filename.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0 || !filename.EndsWith(".jar", StringComparison.OrdinalIgnoreCase))
                        throw new IOException("Некорректное имя файла Modrinth.");
                    var uri = new Uri(Text(file, "url"));
                    if (uri.Scheme != "https" || uri.Host != "cdn.modrinth.com") throw new IOException("Неизвестный адрес загрузки мода.");
                    string expected = Text(Obj(Val(file, "hashes")), "sha512");
                    string target = Path.Combine(Mods, filename);
                    if (File.Exists(target)) {
                        if (!Hash(target).Equals(expected, StringComparison.OrdinalIgnoreCase)) throw new IOException("Файл уже существует и отличается: " + filename);
                        continue;
                    }
                    string temp = Path.Combine(staging, filename);
                    if (File.Exists(temp)) throw new IOException("Конфликт имён файлов модов: " + filename);
                    using (var client = Client()) client.DownloadFile(uri, temp);
                    if (!Hash(temp).Equals(expected, StringComparison.OrdinalIgnoreCase)) throw new IOException("Контрольная сумма не совпала: " + filename);
                }
                foreach (string temp in Directory.GetFiles(staging)) File.Move(temp, Path.Combine(Mods, Path.GetFileName(temp)));
            } finally { Directory.Delete(staging, true); }
            return files.Count;
        }

        private static void Resolve(string project, string version, Dictionary<string, string> resolved, List<Dictionary<string, object>> files) {
            if (resolved.Count >= 64) throw new IOException("Слишком много зависимостей мода.");
            string existing;
            if (!string.IsNullOrEmpty(project) && resolved.TryGetValue(project, out existing)) {
                if (!string.IsNullOrEmpty(version) && version != existing) throw new IOException("Несовместимые зависимости Modrinth.");
                return;
            }
            Dictionary<string, object> selected;
            if (string.IsNullOrEmpty(version)) {
                var compatible = Rows(Json().DeserializeObject(Get(Api + "project/" + Encode(project) + "/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%22" + GameVersion + "%22%5D"))).ToArray();
                selected = compatible.FirstOrDefault(v => Text(v, "version_type") == "release") ?? compatible.FirstOrDefault();
            } else selected = Obj(Json().DeserializeObject(Get(Api + "version/" + Encode(version))));
            if (selected == null || !Contains(selected, "game_versions", GameVersion) || !Contains(selected, "loaders", "fabric"))
                throw new IOException("Нет совместимой версии для " + (project ?? version) + ".");
            string id = Text(selected, "project_id"), chosen = Text(selected, "id");
            if (resolved.TryGetValue(id, out existing)) {
                if (existing != chosen) throw new IOException("Несовместимые зависимости Modrinth.");
                return;
            }
            if (id == "AANobbMI") return; // Sodium is already embedded in Some Visuals.
            resolved.Add(id, chosen);
            foreach (var dep in Rows(Val(selected, "dependencies")).Where(d => Text(d, "dependency_type") == "required")) {
                string dependency = Text(dep, "project_id"), pinned = Text(dep, "version_id");
                if (dependency.Length == 0 && pinned.Length == 0) throw new IOException("Не удалось определить обязательную зависимость.");
                Resolve(dependency, pinned, resolved, files);
            }
            var jars = Rows(Val(selected, "files")).Where(f => Text(f, "filename").EndsWith(".jar", StringComparison.OrdinalIgnoreCase)).ToArray();
            var file = jars.FirstOrDefault(f => Equals(Val(f, "primary"), true)) ?? jars.FirstOrDefault();
            if (file == null) throw new IOException("Версия Modrinth не содержит JAR.");
            files.Add(file);
        }

        private static bool Contains(Dictionary<string, object> version, string field, string value) {
            return (Val(version, field) as object[] ?? new object[0]).Contains(value);
        }

        private static string Hash(string path) {
            using (var sha = SHA512.Create()) using (var stream = File.OpenRead(path))
                return BitConverter.ToString(sha.ComputeHash(stream)).Replace("-", "");
        }

        internal static void Prepare(bool visuals, string version) {
            if (Process.GetProcessesByName("MinecraftLauncher").Length != 0)
                throw new IOException("Закрой официальный Minecraft Launcher, чтобы он перечитал профиль.");
            string[] profileFiles = { "launcher_profiles.json", "launcher_profiles_microsoft_store.json" };
            var existing = profileFiles.Select(n => Path.Combine(Minecraft, n)).Where(File.Exists).ToArray();
            if (existing.Length == 0) throw new IOException("Открой официальный Minecraft Launcher один раз и войди в аккаунт, затем закрой его.");
            string gameDir = visuals ? Game : Path.Combine(Home, "instances", "vanilla-" + version);
            string versionId = version;
            if (visuals) {
                const string loader = "0.19.5";
                string json = Get("https://meta.fabricmc.net/v2/versions/loader/" + GameVersion + "/" + loader + "/profile/json");
                versionId = Text(Obj(Json().DeserializeObject(json)), "id");
                if (versionId != "fabric-loader-" + loader + "-" + GameVersion) throw new IOException("Некорректный профиль Fabric.");
                Install("fabric-api");
                string payload = Path.Combine(Mods, "some-visuals-1.21.11.jar");
                using (var source = Assembly.GetExecutingAssembly().GetManifestResourceStream("SomeVisuals.jar")) {
                    if (source == null) throw new IOException("В EXE отсутствует JAR Some Visuals.");
                    using (var data = new MemoryStream()) { source.CopyTo(data); Write(payload, data.ToArray()); }
                }
                Write(Path.Combine(Minecraft, "versions", versionId, versionId + ".json"), Encoding.UTF8.GetBytes(json));
            }
            Directory.CreateDirectory(gameDir);
            string profileId = visuals ? "somevisuals-launcher" : "somevisuals-vanilla-" + version;
            foreach (string file in existing) {
                var root = Obj(Json().DeserializeObject(File.ReadAllText(file)));
                var profiles = Val(root, "profiles") as Dictionary<string, object> ?? new Dictionary<string, object>();
                var profile = Val(profiles, profileId) as Dictionary<string, object> ?? new Dictionary<string, object>();
                profile["name"] = visuals ? "Some Visuals • 1.21.11" : "Vanilla • " + version;
                profile["type"] = "custom";
                profile["lastVersionId"] = versionId;
                profile["gameDir"] = gameDir;
                profile["lastUsed"] = DateTime.UtcNow.ToString("o", CultureInfo.InvariantCulture);
                profiles[profileId] = profile;
                root["profiles"] = profiles;
                root["selectedProfile"] = profileId;
                Write(file, Encoding.UTF8.GetBytes(Json().Serialize(root)));
            }
        }

        internal static void Write(string file, byte[] data) {
            Directory.CreateDirectory(Path.GetDirectoryName(file));
            string temp = file + "." + Guid.NewGuid().ToString("N") + ".tmp";
            try {
                File.WriteAllBytes(temp, data);
                if (File.Exists(file)) File.Replace(temp, file, null);
                else File.Move(temp, file);
            } finally { if (File.Exists(temp)) File.Delete(temp); }
        }
    }
}
