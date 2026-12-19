# Some Visuals

Клиент и лаунчер для Minecraft 1.21.11 (Fabric): свой ClickGUI, HUD-виджеты,
атмосфера, эффекты, Media Player, профили конфигов, Fast Exp и Tape Mouse.

## Скачать

Последняя версия лаунчера: [GitHub Releases](https://github.com/ttimoxxus-boop/SomeVisuals/releases/latest)

- `SomeVisualsLauncher-Setup-<версия>.exe` — установщик для Windows 10/11 x64
  (ярлык на рабочем столе и в меню «Пуск»).
- `SomeVisualsLauncher-Tauri.exe` — портативный запуск без установки.
- `some-visuals-1.21.11.jar` — мод отдельно, для Fabric 1.21.11.

Инструкция по установке лежит в `INSTALL.txt` в релизе. Лаунчер сам проверяет
новые версии на GitHub Releases и обновляется по кнопке «Обновить».

## Что внутри

- `src/` — мод Some Visuals (Fabric, Yarn mappings).
- `launcher/` — лаунчер на Tauri v2 + Rust + HTML/CSS/JS: аккаунты Microsoft и
  офлайн, установка Minecraft и загрузчиков Fabric / Forge / NeoForge / Quilt,
  моды, ресурспаки и шейдеры с Modrinth, автообновление.
- `scripts/release.ps1` — сборка мода и лаунчера, подпись обновления и
  публикация GitHub Release с манифестом `latest.json`.

## Сборка

```powershell
.\gradlew.bat build
cd launcher\src-tauri
npx --yes @tauri-apps/cli@2 build
```

Для публикации релиза:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\release.ps1
```

Для подписи обновлений нужен приватный ключ `.keys/updater.key` и пароль из
`.keys/updater.password` (в репозиторий не входят). Публичная часть ключа
указана в `launcher/src-tauri/tauri.conf.json`.
