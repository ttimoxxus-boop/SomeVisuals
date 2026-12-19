using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace SomeVisualsLauncher {
    internal sealed class Launcher : Form {
        private static readonly Color Canvas = Color.FromArgb(14, 17, 18), Surface = Color.FromArgb(23, 28, 29);
        private static readonly Color Ink = Color.FromArgb(238, 246, 245), Muted = Color.FromArgb(160, 181, 178);
        private static readonly Color Accent = Color.FromArgb(110, 228, 198);
        private readonly Panel content = new Panel();
        private readonly Label status = new Label();
        private readonly ComboBox versions = new ComboBox();
        private readonly Dictionary<string, object>[] noMods = new Dictionary<string, object>[0];
        private Dictionary<string, object>[] mods;
        private bool visuals = true, busy;

        [STAThread] private static void Main(string[] args) {
            if (args.Length == 1 && args[0] == "--check") {
                try { Environment.ExitCode = Library.Releases().Length > 20 && Library.Search("fabric api").Length > 0 ? 0 : 1; }
                catch (Exception e) { Console.Error.WriteLine(e); Environment.ExitCode = 2; }
                return;
            }
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.Run(new Launcher());
        }

        private Launcher() {
            Text = "Some Visuals Launcher";
            StartPosition = FormStartPosition.CenterScreen;
            ClientSize = new Size(1080, 660);
            MinimumSize = new Size(850, 530);
            BackColor = Canvas;
            ForeColor = Ink;
            Font = new Font("Segoe UI", 10);
            mods = noMods;

            var rail = new FlowLayoutPanel { Dock = DockStyle.Fill, BackColor = Surface, FlowDirection = FlowDirection.TopDown, Padding = new Padding(14), WrapContents = false };
            using (var logo = typeof(Launcher).Assembly.GetManifestResourceStream("Logo.png")) {
                if (logo != null) using (var image = Image.FromStream(logo)) {
                    var bitmap = new Bitmap(image);
                    var picture = new PictureBox { Image = bitmap, Width = 48, Height = 48, SizeMode = PictureBoxSizeMode.Zoom, AccessibleName = "Some Visuals" };
                    picture.Disposed += (sender, e) => bitmap.Dispose();
                    rail.Controls.Add(picture);
                }
            }
            rail.Controls.Add(Caption("SOME VISUALS", 14, Accent, 150, 43));
            rail.Controls.Add(Caption("JAVA EDITION", 9, Muted, 150, 35));
            rail.Controls.Add(Button("Играть", ShowPlay, 145));
            rail.Controls.Add(Button("Моды · Modrinth", ShowMods, 145));
            rail.Controls.Add(Button("Папка сборки", () => OpenFolder(Library.Game), 145));
            rail.Controls.Add(Button("Minecraft Launcher", OpenLauncher, 145));

            var page = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 1, RowCount = 2, Padding = new Padding(24, 18, 24, 18) };
            page.RowStyles.Add(new RowStyle(SizeType.Percent, 100));
            page.RowStyles.Add(new RowStyle(SizeType.Absolute, 59));
            content.Dock = DockStyle.Fill;
            page.Controls.Add(content, 0, 0);
            var footer = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 2, BackColor = Surface, Padding = new Padding(10) };
            footer.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            footer.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 187));
            status.Dock = DockStyle.Fill;
            status.ForeColor = Muted;
            status.TextAlign = ContentAlignment.MiddleLeft;
            footer.Controls.Add(status, 0, 0);
            var play = Button("Подготовить и открыть", Prepare, 178);
            play.Dock = DockStyle.Fill;
            play.BackColor = Accent;
            play.ForeColor = Canvas;
            footer.Controls.Add(play, 1, 0);
            page.Controls.Add(footer, 0, 1);
            var root = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 2, RowCount = 1 };
            root.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, 183));
            root.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            root.Controls.Add(rail, 0, 0);
            root.Controls.Add(page, 1, 0);
            Controls.Add(root);
            versions.DropDownStyle = ComboBoxStyle.DropDownList;
            versions.Items.AddRange(new object[] { "1.21.11", "1.21.10", "1.21.8", "1.20.1", "1.16.5", "1.8.9" });
            versions.SelectedIndex = 0;
            ShowPlay();
            Shown += async (sender, e) => {
                try {
                    var all = await Task.Run((Func<string[]>) Library.Releases);
                    string selected = (string) versions.SelectedItem;
                    versions.Items.Clear();
                    versions.Items.AddRange(all);
                    versions.SelectedItem = selected;
                    if (versions.SelectedIndex < 0 && versions.Items.Count > 0) versions.SelectedIndex = 0;
                } catch { status.Text = "Каталог Mojang недоступен. Доступны встроенные варианты версий."; }
            };
        }

        private static Label Caption(string text, int size, Color color, int width, int height) {
            return new Label { Text = text, AutoEllipsis = true, ForeColor = color, Width = width, Height = height,
                Font = new Font("Segoe UI", size, size >= 14 ? FontStyle.Bold : FontStyle.Regular), TextAlign = ContentAlignment.MiddleLeft };
        }
        private static Button Button(string text, Action action, int width) {
            var button = new Button { Text = text, Width = width, Height = 37, FlatStyle = FlatStyle.Flat, BackColor = Color.FromArgb(33, 42, 42), ForeColor = Ink, Cursor = Cursors.Hand };
            button.FlatAppearance.BorderColor = Color.FromArgb(62, 80, 77);
            button.FlatAppearance.MouseOverBackColor = Color.FromArgb(45, 59, 57);
            button.Click += (sender, e) => action();
            return button;
        }
        private void ClearPage() {
            if (versions.Parent != null) versions.Parent.Controls.Remove(versions);
            while (content.Controls.Count > 0) content.Controls[0].Dispose();
        }
        private TableLayoutPanel Page(string title, string description) {
            ClearPage();
            var page = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 1, RowCount = 4 };
            page.RowStyles.Add(new RowStyle(SizeType.Absolute, 46));
            page.RowStyles.Add(new RowStyle(SizeType.Absolute, 34));
            page.RowStyles.Add(new RowStyle(SizeType.Absolute, 100));
            page.RowStyles.Add(new RowStyle(SizeType.Percent, 100));
            var heading = Caption(title, 24, Ink, 600, 46); heading.Dock = DockStyle.Fill;
            var subtitle = Caption(description, 10, Muted, 600, 34); subtitle.Dock = DockStyle.Fill;
            page.Controls.Add(heading, 0, 0);
            page.Controls.Add(subtitle, 0, 1);
            content.Controls.Add(page);
            return page;
        }

        private void ShowPlay() {
            if (busy) return;
            var page = Page("Твои сборки", "Minecraft Java Edition · отдельные папки для каждой сборки");
            var cards = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 2 };
            cards.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
            cards.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
            var original = Button("VANILLA\nОбычная версия Minecraft", () => { visuals = false; ShowPlay(); }, 230);
            var custom = Button("SOME VISUALS\n1.21.11 · Fabric · Sodium", () => { visuals = true; ShowPlay(); }, 230);
            original.Dock = custom.Dock = DockStyle.Fill;
            (visuals ? custom : original).BackColor = Color.FromArgb(24, 72, 64);
            cards.Controls.Add(original, 0, 0); cards.Controls.Add(custom, 1, 0);
            page.Controls.Add(cards, 0, 2);
            var details = new FlowLayoutPanel { Dock = DockStyle.Fill, FlowDirection = FlowDirection.TopDown, Padding = new Padding(0, 15, 0, 0) };
            details.Controls.Add(Caption(visuals ? "Some Visuals · готовая сборка" : "Выбери обычную версию", 16, Ink, 450, 36));
            if (visuals) details.Controls.Add(Button("Открыть каталог Modrinth", ShowMods, 220));
            else { versions.Width = 220; details.Controls.Add(versions); }
            details.Controls.Add(Caption("Для запуска используется официальный Minecraft Launcher.", 10, Muted, 525, 35));
            page.Controls.Add(details, 0, 3);
            status.Text = visuals ? "Выбрано: Some Visuals 1.21.11" : "Выбрано: Vanilla";
        }

        private void ShowMods() {
            if (busy) return;
            var page = Page("Каталог Modrinth", "Моды для клиентской сборки Fabric " + Library.GameVersion);
            page.RowStyles[2].Height = 46;
            var tools = new FlowLayoutPanel { Dock = DockStyle.Fill, WrapContents = false };
            var query = new TextBox { Width = 235, BackColor = Surface, ForeColor = Ink, AccessibleName = "Поиск модов", Margin = new Padding(3, 10, 4, 0) };
            var results = new ListBox { Dock = DockStyle.Fill, BackColor = Surface, ForeColor = Ink, BorderStyle = BorderStyle.FixedSingle, ItemHeight = 24, IntegralHeight = false, AccessibleName = "Результаты Modrinth" };
            Action showResults = () => {
                results.Items.Clear();
                foreach (var mod in mods) results.Items.Add(Library.Text(mod, "title") + "  ·  " + Library.Text(mod, "author"));
            };
            Action search = async () => {
                string text = query.Text.Trim();
                await Work("Поиск на Modrinth…", () => Library.Search(text), found => {
                    mods = found; showResults(); status.Text = found.Length == 0 ? "Ничего не найдено." : "Результатов: " + found.Length;
                });
            };
            tools.Controls.Add(query);
            tools.Controls.Add(Button("Найти", search, 78));
            tools.Controls.Add(Button("Установить", async () => {
                int index = results.SelectedIndex;
                if (index < 0) { status.Text = "Выбери мод в списке."; return; }
                string id = Library.Text(mods[index], "project_id");
                await Work("Загрузка мода и зависимостей…", () => Library.Install(id), count => status.Text = "Проверено файлов: " + count + ". Моды установлены в Some Visuals.");
            }, 105));
            tools.Controls.Add(Button("Страница ↗", () => {
                if (results.SelectedIndex >= 0) Open("https://modrinth.com/mod/" + Uri.EscapeDataString(Library.Text(mods[results.SelectedIndex], "slug")));
            }, 100));
            query.KeyDown += (sender, e) => { if (e.KeyCode == Keys.Enter) { e.SuppressKeyPress = true; search(); } };
            page.Controls.Add(tools, 0, 2);
            page.Controls.Add(results, 0, 3);
            showResults();
            if (mods.Length == 0) search();
        }

        private async void Prepare() {
            bool custom = visuals;
            string version = custom ? Library.GameVersion : (string) versions.SelectedItem;
            if (version == null) return;
            await Work("Подготовка профиля…", () => { Library.Prepare(custom, version); return custom ? "Some Visuals • 1.21.11" : "Vanilla • " + version; }, profile => {
                status.Text = "Профиль готов: " + profile;
                OpenLauncher();
            });
        }

        private async Task Work<T>(string message, Func<T> operation, Action<T> finished) {
            if (busy) return;
            busy = true;
            content.Enabled = false;
            status.Text = message;
            try { var result = await Task.Run(operation); if (!IsDisposed) finished(result); }
            catch (Exception e) { if (!IsDisposed) status.Text = e.Message; }
            finally { busy = false; if (!IsDisposed) content.Enabled = true; }
        }

        private void OpenFolder(string folder) {
            try { Directory.CreateDirectory(folder); Open(folder); }
            catch (Exception e) { status.Text = e.Message; }
        }
        private void OpenLauncher() {
            string direct = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86), "Minecraft Launcher", "MinecraftLauncher.exe");
            if (File.Exists(direct)) { Open(direct); return; }
            try { Process.Start(new ProcessStartInfo("minecraft://") { UseShellExecute = true }); }
            catch { Open("shell:AppsFolder\\Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft",
                "Не удалось открыть Minecraft Launcher. Установи или открой официальный лаунчер вручную."); }
        }
        private void Open(string target, string error = null) {
            try { Process.Start(new ProcessStartInfo(target) { UseShellExecute = true }); }
            catch (Exception e) { status.Text = error ?? e.Message; }
        }
    }
}
