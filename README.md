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
  моды, ресурспаки и шейдеры с Modrinth, автообновление, раздел лицензии.
- `license-server/` — сервер лицензий (Netlify Functions + Netlify Blobs) и
  веб-панель администратора.
- `scripts/release.ps1` — сборка мода и лаунчера, подпись обновления и
  публикация GitHub Release с манифестом `latest.json`.

## Лицензия

Начиная с версии 1.3.0 лаунчер и мод требуют действующий ключ лицензии для
запуска Some Visuals. Vanilla, другие сборки и установка сторонних модов,
ресурспаков и шейдеров работают без ключа.

- **Активация.** Ключ вводится в лаунчере в разделе «Лицензия». При первой
  активации ключ привязывается к компьютеру (HWID на основе
  `MachineGuid`); на другом ПК активировать его повторно нельзя. Срок ключа
  (1–3650 дней или «Навсегда») начинает идти с момента активации.
- **Проверка.** Лаунчер проверяет ключ онлайн на сервере при запуске и перед
  запуском Some Visuals. Если интернета нет, действует сохранённая
  офлайн-проверка на срок до 3 суток. Мод дополнительно сам проверяет
  подписанный токен (Ed25519), срок, привязку к ПК и при недействительности
  показывает блокирующий экран и отключает функции.
- **Отзыв и сброс.** В админ-панели можно отозвать ключ (игра перестаёт
  запускаться даже с сохранённым токеном), вернуть его, продлить срок,
  сбросить привязку к ПК (ключ можно активировать заново на другом
  компьютере) или удалить ключ.

Админ-панель: https://somevisuals.netlify.app/admin/

Пароль администратора и приватный ключ подписи лицензий генерируются локально
скриптом `node license-server/scripts/gen-keys.mjs` и в репозиторий не
попадают. Для работы сервера в настройках сайта Netlify задаются переменные
окружения `LICENSE_PRIVATE_KEY` (приватный Ed25519-ключ), `ADMIN_PASSWORD` и
`SESSION_SECRET`. Деплой сервера:

```powershell
cd license-server
npx --yes netlify-cli@latest deploy --prod --dir public --functions netlify/functions --no-build
node scripts/smoke.mjs
```

Ограничения: офлайн-токен действует не более 3 суток, привязка к ПК
опирается на `MachineGuid` (переустановка Windows его меняет — понадобится
сброс привязки в админ-панели), а локальная защита в моде не является
абсолютной против целенаправленного патчинга клиента.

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
