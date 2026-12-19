'use strict';

const $ = id => document.getElementById(id);
const invoke = (command, args) => window.__TAURI__.core.invoke(command, args);
const svgIcon = id => `<svg class="icon"><use href="#${id}"/></svg>`;

const PRESETS = ['#8cc8ff', '#9de3c5', '#e8b268', '#ef8f7c', '#b9a6f2', '#a9cc8f'];
const DEFAULT_THEME = { accent: '#8cc8ff', side: 'left', css: '' };
const THEME_KEY = 'sv-theme';
const LOADER_NAMES = { fabric: 'Fabric', forge: 'Forge', neoforge: 'NeoForge', quilt: 'Quilt' };
const LOADER_NOTES = {
  '': 'Чистый клиент Mojang без модов.',
  fabric: 'Лёгкий загрузчик модов — тот же, что в Some Visuals.',
  forge: 'Классический загрузчик модов для большинства версий.',
  neoforge: 'Современный форк Forge для Minecraft 1.20.2 и новее.',
  quilt: 'Открытый форк Fabric со своими библиотеками.',
};

const state = {
  accounts: [],
  active: '',
  settings: { ram_mb: 4096, java_path: '', profile: 'visuals', version: '1.21.11', loader: '' },
  releases: [],
  view: 'play',
  busy: false,
  kind: 'mod',
  page: 0,
  request: 0,
  msSession: null,
  loaders: null,
  loadersReq: 0,
  update: {
    phase: 'idle',
    current: '',
    version: '',
    notes: '',
    error: '',
    percent: 0,
    installing: false,
    offline: false,
    installError: '',
  },
  license: {
    state: 'loading',
    valid: false,
    offline: false,
    hasToken: false,
    perpetual: false,
    message: '',
    keyMasked: '',
    durationDays: null,
    activatedAt: null,
    expiresAt: null,
    daysLeft: null,
    tokenExpiresAt: null,
    hwidShort: '',
    tokenTtlNote: '',
  },
  licenseBusy: false,
  licenseActivating: false,
};

let theme = { ...DEFAULT_THEME };

/* ---------------- helpers ---------------- */
function toast(text, kind = 'info', ms = 4200) {
  const box = $('toasts');
  const el = document.createElement('div');
  el.className = `toast ${kind}`;
  el.innerHTML = svgIcon(kind === 'err' || kind === 'warn' ? 'i-warn' : 'i-check');
  const span = document.createElement('span');
  span.textContent = text;
  el.append(span);
  box.append(el);
  setTimeout(() => {
    el.classList.add('out');
    setTimeout(() => el.remove(), 260);
  }, ms);
  while (box.children.length > 4) box.firstElementChild.remove();
}

function hashHue(value) {
  let h = 0;
  const s = String(value || '');
  for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) % 360;
  return h;
}

function setAvatar(el, account) {
  if (!el) return;
  if (!account) {
    el.textContent = '?';
    el.classList.add('empty');
    el.style.removeProperty('--h');
    return;
  }
  el.classList.remove('empty');
  el.textContent = (account.name || '?').slice(0, 1).toUpperCase();
  el.style.setProperty('--h', hashHue(account.uuid || account.name));
}

function formatUuid(uuid) {
  const s = String(uuid || '');
  if (s.length === 32) return `${s.slice(0, 8)}-${s.slice(8, 12)}-${s.slice(12, 16)}-${s.slice(16, 20)}-${s.slice(20)}`;
  return s;
}

function formatNumber(n) {
  const num = Number(n) || 0;
  if (num >= 1e6) return `${(num / 1e6).toFixed(1).replace('.', ',')} млн`;
  if (num >= 1e3) return `${(num / 1e3).toFixed(1).replace('.', ',')} тыс.`;
  return num.toLocaleString('ru');
}

function swapText(el, text) {
  if (!el || el.textContent === text) return;
  el.textContent = text;
  el.classList.remove('swap');
  void el.offsetWidth;
  el.classList.add('swap');
}

function placeSegThumb(container, animate = true) {
  if (!container) return;
  const thumb = container.querySelector('.seg-thumb');
  const active = container.querySelector('button.active');
  if (!thumb || !active) return;
  const c = container.getBoundingClientRect();
  const b = active.getBoundingClientRect();
  if (!c.width || !b.width) return;
  const cs = getComputedStyle(container);
  const x = b.left - c.left - parseFloat(cs.borderLeftWidth || '0');
  const y = b.top - c.top - parseFloat(cs.borderTopWidth || '0');
  if (!animate) thumb.style.transition = 'none';
  thumb.style.width = `${b.width}px`;
  thumb.style.height = `${b.height}px`;
  thumb.style.transform = `translate(${x}px, ${y}px)`;
  if (!animate) {
    void thumb.offsetWidth;
    thumb.style.transition = '';
  }
}

function placeVisibleThumbs(animate = true) {
  placeSegThumb($('loader-tabs'), animate);
  placeSegThumb($('kind-tabs'), animate);
  placeSegThumb($('side-tabs'), animate);
}

function updateNavThumb(animate = true) {
  const thumb = $('nav-thumb');
  const nav = document.querySelector('.nav');
  const active = nav && nav.querySelector('.nav-item.active');
  if (!thumb || !nav || !active) return;
  const navRect = nav.getBoundingClientRect();
  const b = active.getBoundingClientRect();
  if (!navRect.width) return;
  const y = b.top - navRect.top;
  if (!animate) thumb.style.transition = 'none';
  thumb.style.height = `${b.height}px`;
  thumb.style.transform = `translateY(${y}px)`;
  if (!animate) {
    void thumb.offsetWidth;
    thumb.style.transition = '';
  }
}

function setBuildIcon(el, visuals) {
  if (!el) return;
  el.classList.toggle('has-logo', Boolean(visuals));
  el.innerHTML = visuals
    ? '<img class="logo-img" src="assets/logo.png" alt="">'
    : svgIcon('i-cube');
}

function loaderName(id) {
  return LOADER_NAMES[id] || '';
}

function loaderText(loader, ver) {
  const name = loaderName(loader);
  if (!name) return '';
  return ver ? `${name} ${ver}` : name;
}

function currentProfile() {
  return state.settings.profile === 'vanilla' ? 'vanilla' : 'visuals';
}
function isVisuals() {
  return currentProfile() === 'visuals';
}
function currentVersion() {
  return isVisuals() ? '1.21.11' : (state.settings.version || '1.21.11');
}
function currentLoader() {
  if (isVisuals()) return 'fabric';
  const loader = state.settings.loader || '';
  if (!loader) return '';
  if (state.loaders && !(loader in state.loaders)) return '';
  return loader;
}
function activeAccount() {
  return state.accounts.find(a => a.id === state.active) || null;
}

/* ---------------- state ---------------- */
async function refreshState() {
  const s = await invoke('state');
  state.accounts = s.accounts || [];
  state.active = s.active || '';
  state.settings = Object.assign(
    { ram_mb: 4096, java_path: '', profile: 'visuals', version: '1.21.11', loader: '' },
    s.settings || {}
  );
  if (!['visuals', 'vanilla'].includes(state.settings.profile)) state.settings.profile = 'visuals';
  if (!['', 'fabric', 'forge', 'neoforge', 'quilt'].includes(state.settings.loader)) state.settings.loader = '';
  syncSettingsUI();
  renderAll();
}

function renderAll() {
  renderPlay();
  renderAccountUI();
  renderAccounts();
  syncModKind();
}

async function persistSettings(silent = true) {
  try {
    const s = await invoke('save_settings', {
      ramMb: state.settings.ram_mb,
      javaPath: state.settings.java_path,
      profile: state.settings.profile,
      version: state.settings.version,
      loader: state.settings.loader || '',
    });
    state.settings = Object.assign({}, state.settings, s.settings || {});
    return true;
  } catch (err) {
    if (!silent) toast(String(err), 'err');
    return false;
  }
}

async function refreshLoaders(version, notify = false) {
  const token = ++state.loadersReq;
  state.loaders = null;
  renderPlay();
  let loaded = null;
  try {
    const res = await invoke('loaders', { version });
    if (token !== state.loadersReq) return;
    state.loaders = res && typeof res === 'object' ? res : {};
    loaded = state.loaders;
  } catch (err) {
    if (token !== state.loadersReq) return;
    state.loaders = null;
    renderPlay();
    return;
  }
  if (state.settings.profile === 'vanilla' && state.settings.version === version) {
    const chosen = state.settings.loader || '';
    if (chosen && loaded && !(chosen in loaded)) {
      state.settings.loader = '';
      await persistSettings(true);
      if (notify) {
        toast(`${loaderName(chosen)} недоступен для Minecraft ${version} — выбран чистый Vanilla`, 'warn', 4200);
      }
    }
  }
  renderPlay();
  if (state.view === 'mods') searchMods();
}

/* ---------------- play view ---------------- */
function populateVersions() {
  const sel = $('version');
  const list = state.releases.length ? state.releases : ['1.21.11'];
  const sig = list.join(',');
  if (sel.dataset.sig !== sig) {
    sel.replaceChildren(...list.map(v => new Option(v, v)));
    sel.dataset.sig = sig;
  }
  const want = currentVersion();
  sel.value = list.includes(want) ? want : list[0];
}

function renderPlay() {
  const visuals = isVisuals();
  document.querySelectorAll('.profile-card').forEach(btn => {
    const on = btn.dataset.profile === (visuals ? 'visuals' : 'vanilla');
    btn.classList.toggle('selected', on);
    btn.setAttribute('aria-pressed', String(on));
  });

  const sel = $('version');
  if (visuals) {
    sel.replaceChildren(new Option('1.21.11 · Fabric 0.20.1', '1.21.11'));
    sel.dataset.sig = '';
    sel.value = '1.21.11';
    sel.disabled = true;
  } else {
    sel.disabled = false;
    populateVersions();
  }

  const loader = currentLoader();
  const loaderVer = loader && state.loaders ? (state.loaders[loader] || '') : '';
  const loaderFact = loaderText(loader, loaderVer);
  const version = currentVersion();
  const title = visuals ? 'Some Visuals' : `Vanilla ${version}`;
  const meta = visuals
    ? '1.21.11 · Fabric 0.20.1'
    : loader
      ? `${version} · ${loaderFact}`
      : `${version} · без модов`;

  $('build-note').textContent = visuals
    ? 'Fabric 0.20.1'
    : loader
      ? loaderFact
      : 'Без загрузчика';
  swapText(
    $('play-sub'),
    visuals
      ? 'Прямой запуск Minecraft 1.21.11 с Some Visuals: свой ClickGUI, HUD-виджеты, профили конфигов, Fast Exp и автокликер. Игра и Java скачиваются сами.'
      : loader
        ? `Прямой запуск Minecraft ${version} с ${loaderName(loader)}: игра и Java скачиваются сами, моды — из каталога Modrinth.`
        : 'Прямой запуск чистого Minecraft любой релизной версии. Игра и Java скачиваются сами, официальный лаунчер не нужен.'
  );
  $('gui-hint').hidden = !visuals;
  $('visuals-showcase').hidden = !visuals;
  $('vanilla-card-meta').textContent = visuals
    ? 'Любая версия · Fabric, Forge, NeoForge, Quilt'
    : `${version} · ${loaderFact || 'без загрузчика'}`;

  swapText($('top-build-name'), title);
  swapText($('top-build-meta'), meta);
  setBuildIcon($('top-build-icon'), visuals);
  swapText($('dock-build-name'), title);
  swapText($('dock-build-meta'), meta);
  setBuildIcon($('dock-build-icon'), visuals);

  $('loader-field').hidden = visuals;
  document.querySelectorAll('#loader-tabs button').forEach(btn => {
    const id = btn.dataset.loader;
    const on = id === loader;
    const unavailable = Boolean(id) && Boolean(state.loaders) && !(id in state.loaders);
    btn.classList.toggle('active', on);
    btn.setAttribute('aria-checked', String(on));
    btn.disabled = unavailable;
    btn.title = unavailable ? `${loaderName(id)} недоступен для Minecraft ${version}` : '';
  });
  const rawLoader = state.settings.loader || '';
  $('loader-hint').textContent =
    rawLoader && state.loaders && !(rawLoader in state.loaders)
      ? `${loaderName(rawLoader)} недоступен для Minecraft ${version}.`
      : LOADER_NOTES[loader] || LOADER_NOTES[''];
  placeSegThumb($('loader-tabs'));

  const facts = visuals
    ? [
        ['Minecraft', '1.21.11'],
        ['Загрузчик', 'Fabric 0.20.1'],
        ['Мод', 'Some Visuals (встроен)'],
        ['Зависимости', 'Fabric API, Sodium'],
        ['Лицензия', licenseSummary()],
      ]
    : loader
      ? [
          ['Minecraft', version],
          ['Загрузчик', loaderText(loader, loaderVer)],
          ['Моды', 'доступны из каталога'],
          ['Папка', `vanilla-${version}-${loader}`],
        ]
      : [
          ['Minecraft', version],
          ['Загрузчик', 'нет'],
          ['Моды', 'не поддерживаются'],
          ['Папка', `vanilla-${version}`],
        ];
  const factsEl = $('build-facts');
  const factsSig = JSON.stringify(facts);
  if (factsEl.dataset.sig !== factsSig) {
    factsEl.replaceChildren(...facts.map(([label, value]) => {
      const row = document.createElement('div');
      row.className = 'fact-row';
      const dt = document.createElement('dt');
      dt.textContent = label;
      const dd = document.createElement('dd');
      dd.textContent = value;
      row.append(dt, dd);
      return row;
    }));
    factsEl.dataset.sig = factsSig;
    factsEl.classList.remove('swap');
    void factsEl.offsetWidth;
    factsEl.classList.add('swap');
  }
  $('build-hint').textContent = visuals || loader
    ? 'Моды, ресурспаки и шейдеры — в разделе «Моды и дополнения».'
    : 'Чистый Minecraft без модов. Ресурспаки и шейдеры — в «Модах и дополнениях», а для модов выбери загрузчик.';

  $('mod-target-text').textContent = visuals
    ? 'Some Visuals · 1.21.11 · Fabric'
    : loader
      ? `Vanilla ${version} · ${loaderFact}`
      : `Vanilla · ${version}`;
  const modsLabel = $('open-mods-label');
  if (modsLabel) modsLabel.textContent = visuals || loader ? 'Папка модов' : 'Папка ресурспаков';
  syncModKind();
}

async function setProfile(profile) {
  if (state.busy || state.settings.profile === profile) return;
  state.settings.profile = profile;
  if (profile === 'visuals') state.settings.version = '1.21.11';
  setHeadStatus('', 'Готово к запуску');
  renderPlay();
  await persistSettings(true);
  renderPlay();
  if (profile === 'vanilla') await refreshLoaders(state.settings.version || '1.21.11');
  if (state.view === 'mods') searchMods();
}

function renderAccountUI() {
  const acc = activeAccount();
  $('nav-acc-count').textContent = state.accounts.length;

  setAvatar($('side-avatar'), acc);
  $('side-name').textContent = acc ? acc.name : 'Нет аккаунта';
  $('side-type').textContent = acc ? (acc.kind === 'microsoft' ? 'Microsoft' : 'Офлайн-аккаунт') : 'Нажми, чтобы войти';

  setAvatar($('play-avatar'), acc);
  $('play-account-name').textContent = acc ? acc.name : 'Добавить аккаунт';
  $('play-account-type').textContent = acc
    ? (acc.kind === 'microsoft' ? 'Microsoft' : 'Офлайн-аккаунт')
    : 'Не выбран';
}

function setHeadStatus(kind, text) {
  const box = $('top-status');
  box.classList.remove('busy', 'ok', 'err');
  if (kind) box.classList.add(kind);
  $('head-status').textContent = text;
}

function launchBlockedReason() {
  switch (state.update.phase) {
    case 'none': return '';
    case 'available':
    case 'downloading':
    case 'installing': return 'Нужно обновление';
    case 'error': return 'Проверка обновлений';
    case 'idle':
    case 'checking':
    default: return 'Проверка обновлений…';
  }
}

function refreshLaunchButton() {
  const btn = $('launch');
  if (!btn) return;
  const reason = launchBlockedReason();
  btn.disabled = state.busy || Boolean(reason);
  $('launch-spinner').hidden = !state.busy;
  $('launch-title').textContent = state.busy ? 'Запуск…' : (reason || 'Играть');
}

function setBusy(busy) {
  state.busy = busy;
  refreshLaunchButton();
}

function showProgress() {
  const p = $('progress');
  p.hidden = false;
  p.classList.remove('error', 'done');
  p.classList.add('running');
  $('progress-log').replaceChildren();
  $('progress-fill').style.width = '0%';
  $('progress-percent').textContent = '0%';
  $('progress-stage').textContent = 'Подготовка';
  $('progress-message').textContent = 'Запуск…';
}

const STAGE_NAMES = { java: 'Java', download: 'Загрузка', loader: 'Загрузчик', build: 'Сборка', launch: 'Запуск', done: 'Готово', prepare: 'Подготовка' };

function updateProgress(p) {
  const pct = Math.max(0, Math.min(100, Number(p.percent) || 0));
  $('progress-percent').textContent = `${Math.round(pct)}%`;
  $('progress-fill').style.width = `${pct}%`;
  $('progress-stage').textContent = STAGE_NAMES[p.stage] || 'Подготовка';
  $('progress-message').textContent = p.message || '';
  const log = $('progress-log');
  const last = log.lastElementChild;
  if (!last || last.textContent !== p.message) {
    const line = document.createElement('div');
    line.textContent = p.message || '';
    log.append(line);
    while (log.children.length > 40) log.firstElementChild.remove();
    log.scrollTop = log.scrollHeight;
  }
}

function appendLog(text) {
  const log = $('progress-log');
  const line = document.createElement('div');
  line.textContent = text;
  log.append(line);
  log.scrollTop = log.scrollHeight;
}

function listenProgress() {
  try {
    window.__TAURI__.event.listen('launch-progress', event => {
      if (state.busy && event && event.payload) updateProgress(event.payload);
    });
  } catch (e) { /* ignore */ }
}

async function launchGame() {
  if (state.busy) return;
  if (state.update.phase !== 'none') {
    renderUpdates();
    const message = state.update.phase === 'available'
      ? `Сначала обнови лаунчер${state.update.version ? ` до ${state.update.version}` : ''}. Обновление обязательно.`
      : state.update.phase === 'error'
        ? 'Проверка обновлений не пройдена. Подключись к интернету и повтори.'
        : 'Дождись окончания проверки обновлений.';
    toast(message, 'warn', 4800);
    return;
  }
  if (!activeAccount()) {
    switchView('accounts');
    toast('Сначала добавь аккаунт: Microsoft или офлайн', 'warn');
    return;
  }
  if (isVisuals()) {
    setBusy(true);
    setHeadStatus('busy', 'Проверка лицензии…');
    let lic = null;
    try {
      lic = await invoke('license_refresh');
    } catch (e) {
      lic = state.license;
    }
    setBusy(false);
    if (lic) applyLicense(lic);
    if (!lic || !lic.valid) {
      setHeadStatus('err', 'Лицензия не активна');
      switchView('license');
      toast((lic && lic.message) || 'Лицензия не активна. Введи ключ в разделе «Лицензия».', kindForLicense(lic), 6500);
      return;
    }
  }
  if (state.view !== 'play') switchView('play');
  setBusy(true);
  setHeadStatus('busy', 'Запуск…');
  showProgress();
  updateProgress({ stage: 'prepare', message: 'Подготовка к запуску…', percent: 0 });
  try {
    const res = await invoke('launch_game', {
      visuals: isVisuals(),
      loader: currentLoader(),
      version: currentVersion(),
    });
    const p = $('progress');
    p.classList.remove('error');
    p.classList.remove('running');
    p.classList.add('done');
    $('progress-percent').textContent = '100%';
    $('progress-fill').style.width = '100%';
    $('progress-stage').textContent = 'Готово';
    $('progress-message').textContent = res.message || 'Minecraft запущен';
    appendLog('Игра запущена. Лаунчер можно свернуть.');
    setHeadStatus('ok', 'Игра запущена');
    toast('Minecraft запущен', 'ok');
  } catch (err) {
    const msg = String(err);
    const p = $('progress');
    p.classList.remove('done', 'running');
    p.classList.add('error');
    $('progress-stage').textContent = 'Ошибка';
    $('progress-message').textContent = msg;
    appendLog(msg);
    setHeadStatus('err', 'Ошибка запуска');
    toast(msg, 'err', 6500);
    if (isVisuals()) {
      try {
        const lic = await invoke('license_refresh');
        if (lic) applyLicense(lic);
        if (!lic || !lic.valid) {
          setHeadStatus('err', 'Лицензия не активна');
          switchView('license');
        }
      } catch (e) { /* ignore */ }
    }
  } finally {
    setBusy(false);
  }
}

/* ---------------- license ---------------- */
const LICENSE_DATE = new Intl.DateTimeFormat('ru-RU', { day: 'numeric', month: 'long', year: 'numeric' });
const LICENSE_DATETIME = new Intl.DateTimeFormat('ru-RU', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
const LICENSE_TITLES = {
  active: 'Лицензия активна',
  none: 'Ключ не активирован',
  expired: 'Срок действия истёк',
  revoked: 'Ключ отозван',
  offline_expired: 'Нужна проверка онлайн',
  invalid: 'Ключ не подходит этому ПК',
};

function plural(n, one, few, many) {
  const m10 = Math.abs(n) % 10;
  const m100 = Math.abs(n) % 100;
  if (m10 === 1 && m100 !== 11) return one;
  if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return few;
  return many;
}

function daysText(n) {
  return `${n} ${plural(n, 'день', 'дня', 'дней')}`;
}

function parseDate(value) {
  if (!value) return null;
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? null : d;
}

function formatLicenseDate(value) {
  const d = parseDate(value);
  return d ? LICENSE_DATE.format(d) : '—';
}

function formatLicenseDateTime(value) {
  const d = parseDate(value);
  return d ? LICENSE_DATETIME.format(d) : '—';
}

function licenseTone(lic) {
  if (!lic || lic.state === 'loading') return 'idle';
  if (lic.valid) return lic.offline ? 'warn' : 'ok';
  if (lic.state === 'none') return 'idle';
  if (lic.state === 'offline_expired') return 'warn';
  return 'err';
}

function kindForLicense(lic) {
  return licenseTone(lic) === 'err' ? 'err' : 'warn';
}

function licenseSummary() {
  const lic = state.license;
  if (!lic || lic.state === 'loading') return 'Проверяется…';
  if (lic.valid) {
    if (lic.offline) return 'Активна · офлайн-проверка';
    if (lic.perpetual) return 'Активна · бессрочно';
    const d = Number(lic.daysLeft) || 0;
    return `Активна · ${daysText(d)}`;
  }
  if (lic.state === 'none') return 'Не активирована';
  if (lic.state === 'expired') return 'Срок истёк';
  if (lic.state === 'revoked') return 'Отозвана';
  if (lic.state === 'offline_expired') return 'Нужна проверка онлайн';
  return 'Не активна';
}

function licenseBody(raw) {
  let s = String(raw || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (s.length > 20 && s.startsWith('SV')) s = s.slice(2);
  s = s.slice(0, 20);
  let out = '';
  for (let i = 0; i < s.length; i += 5) {
    if (i) out += '-';
    out += s.slice(i, i + 5);
  }
  return out;
}

function applyLicense(status) {
  if (!status || typeof status !== 'object') return;
  state.license = Object.assign({}, state.license, status);
  renderLicense();
  if (isVisuals()) renderPlay();
}

function setFacts(el, rows) {
  el.replaceChildren(...rows.map(([label, value, mono]) => {
    const row = document.createElement('div');
    row.className = 'fact-row';
    const dt = document.createElement('dt');
    dt.textContent = label;
    const dd = document.createElement('dd');
    dd.textContent = value;
    if (mono) dd.className = 'mono';
    row.append(dt, dd);
    return row;
  }));
}

function renderLicense() {
  const lic = state.license;
  const tone = licenseTone(lic);
  const loading = lic.state === 'loading';
  const card = $('license-status-card');
  if (!card) return;
  card.dataset.tone = tone;

  let title = LICENSE_TITLES[lic.state] || 'Лицензия не активна';
  if (lic.state === 'active' && lic.offline) title = 'Лицензия активна · офлайн-проверка';
  $('license-title').textContent = title;

  let message = lic.message || '';
  if (!message) {
    if (lic.state === 'active') message = 'Ключ привязан к этому компьютеру. Можно запускать Some Visuals.';
    else if (lic.state === 'none') message = 'Введи ключ лицензии справа — он активируется на этом ПК и запомнит его.';
  }
  $('license-message').textContent = message;

  const factsEl = $('license-facts');
  if (lic.hasToken) {
    const rows = [];
    if (lic.keyMasked) rows.push(['Ключ', lic.keyMasked, true]);
    rows.push(['Срок', lic.perpetual ? 'Бессрочно' : `до ${formatLicenseDate(lic.expiresAt)}`]);
    rows.push(['Осталось', lic.perpetual ? 'Не истекает' : (lic.daysLeft ? daysText(lic.daysLeft) : '—')]);
    if (lic.hwidShort) rows.push(['Привязан к ПК', `${lic.hwidShort}…`, true]);
    if (lic.tokenExpiresAt) rows.push(['Офлайн-проверка', `до ${formatLicenseDateTime(lic.tokenExpiresAt)}`]);
    setFacts(factsEl, rows);
    factsEl.hidden = false;
  } else {
    factsEl.hidden = true;
    factsEl.replaceChildren();
  }

  const actions = $('license-actions');
  actions.hidden = !lic.hasToken;
  $('license-refresh').disabled = state.licenseBusy;
  $('license-refresh-label').textContent = state.licenseBusy ? 'Проверяем…' : 'Проверить сейчас';
  $('license-forget').disabled = state.licenseBusy;

  const note = $('license-note');
  if (lic.hasToken && lic.tokenTtlNote) {
    note.textContent = lic.tokenTtlNote;
    note.hidden = false;
  } else {
    note.hidden = true;
  }

  const dot = $('nav-license-dot');
  if (dot) {
    dot.hidden = loading || lic.valid;
    dot.classList.toggle('err', tone === 'err');
  }

  const activating = state.licenseActivating;
  $('license-form-title').textContent = lic.valid ? 'Сменить ключ' : 'Активировать ключ';
  $('license-form-hint').textContent = lic.valid
    ? 'Новый ключ заменит текущий на этом компьютере.'
    : 'Формат: SV-XXXXX-XXXXX-XXXXX-XXXXX. Ключ можно вставить целиком.';
  $('license-submit').disabled = activating;
  $('license-key').disabled = activating;
}

async function refreshLicense(manual = false) {
  if (state.licenseBusy) return state.license;
  state.licenseBusy = true;
  renderLicense();
  try {
    const res = await invoke('license_refresh');
    applyLicense(res);
    if (manual) {
      if (res && res.valid) toast(res.offline ? 'Сервер недоступен — действует сохранённая проверка' : 'Лицензия проверена', res.offline ? 'warn' : 'ok', 3600);
      else toast((res && res.message) || 'Лицензия не активна', kindForLicense(res), 5200);
    }
  } catch (err) {
    if (manual) toast(`Не удалось проверить лицензию: ${err}`, 'err');
  } finally {
    state.licenseBusy = false;
    renderLicense();
  }
  return state.license;
}

async function initLicense() {
  try {
    applyLicense(await invoke('license_status'));
  } catch (err) { /* keep loading state */ }
  refreshLicense(false);
}

async function submitLicense(event) {
  event.preventDefault();
  if (state.licenseActivating) return;
  const input = $('license-key');
  const body = licenseBody(input.value);
  input.value = body;
  const errorEl = $('license-error');
  errorEl.hidden = true;
  if (!/^[0-9A-Z]{5}(-[0-9A-Z]{5}){3}$/.test(body)) {
    errorEl.textContent = 'Ключ должен состоять из 20 символов после SV, по 5 в четырёх группах. Пример: SV-XXXXX-XXXXX-XXXXX-XXXXX.';
    errorEl.hidden = false;
    input.focus();
    return;
  }
  const btn = $('license-submit');
  state.licenseActivating = true;
  btn.disabled = true;
  btn.textContent = 'Активируем…';
  input.disabled = true;
  try {
    const res = await invoke('license_activate', { key: `SV-${body}` });
    input.value = '';
    applyLicense(res);
    toast('Ключ активирован на этом компьютере', 'ok');
  } catch (err) {
    errorEl.textContent = String(err);
    errorEl.hidden = false;
    toast(String(err), 'err', 6000);
  } finally {
    state.licenseActivating = false;
    btn.disabled = false;
    btn.textContent = 'Активировать';
    input.disabled = false;
    renderLicense();
  }
}

async function forgetLicense() {
  if (state.licenseBusy) return;
  try {
    const res = await invoke('license_forget');
    applyLicense(res);
    toast('Ключ удалён с этого компьютера', 'info', 3400);
  } catch (err) {
    toast(String(err), 'err');
  }
}

/* ---------------- accounts ---------------- */
function renderAccounts() {
  const list = $('accounts-list');
  list.replaceChildren();
  $('accounts-count').textContent = state.accounts.length;
  if (!state.accounts.length) {
    const empty = document.createElement('div');
    empty.className = 'empty-state';
    const strong = document.createElement('strong');
    strong.textContent = 'Пока нет аккаунтов';
    empty.append(strong, document.createTextNode('Войди через Microsoft или добавь офлайн-ник.'));
    list.append(empty);
    return;
  }
  state.accounts.forEach((acc, i) => list.append(accountCard(acc, i)));
}

function accountCard(acc, index) {
  const card = document.createElement('article');
  card.className = 'account-card' + (acc.id === state.active ? ' active' : '');
  card.style.setProperty('--i', Math.min(index, 6));

  const av = document.createElement('span');
  av.className = 'avatar avatar-lg';
  setAvatar(av, acc);

  const info = document.createElement('div');
  info.className = 'acc-info';
  const nameRow = document.createElement('div');
  nameRow.className = 'acc-name';
  const nameEl = document.createElement('span');
  nameEl.textContent = acc.name;
  nameRow.append(nameEl);
  if (acc.id === state.active) {
    const crown = document.createElement('span');
    crown.className = 'crown';
    crown.textContent = 'Активный';
    nameRow.append(crown);
  }
  const meta = document.createElement('div');
  meta.className = 'acc-meta';
  const badge = document.createElement('span');
  badge.className = `type-badge ${acc.kind === 'microsoft' ? 'ms' : 'offline'}`;
  badge.innerHTML = acc.kind === 'microsoft' ? `${svgIcon('i-ms')}Microsoft` : `${svgIcon('i-user')}Офлайн`;
  const uuid = document.createElement('span');
  uuid.className = 'uuid';
  uuid.textContent = formatUuid(acc.uuid);
  meta.append(badge, uuid);
  info.append(nameRow, meta);

  const actions = document.createElement('div');
  actions.className = 'acc-actions';
  if (acc.id !== state.active) {
    const pick = document.createElement('button');
    pick.type = 'button';
    pick.className = 'btn small ghost';
    pick.textContent = 'Выбрать';
    pick.onclick = () => selectAccount(acc.id);
    actions.append(pick);
  }
  const del = document.createElement('button');
  del.type = 'button';
  del.className = 'icon-btn danger';
  del.title = 'Удалить аккаунт';
  del.setAttribute('aria-label', `Удалить аккаунт ${acc.name}`);
  del.innerHTML = svgIcon('i-trash');
  del.onclick = () => removeAccount(acc);
  actions.append(del);

  card.append(av, info, actions);
  return card;
}

async function selectAccount(id) {
  if (state.busy) return;
  try {
    await invoke('select_account', { id });
    await refreshState();
    toast('Аккаунт выбран', 'ok', 2200);
  } catch (err) {
    toast(String(err), 'err');
  }
}

async function removeAccount(acc) {
  if (state.busy) return;
  if (!confirm(`Удалить аккаунт «${acc.name}»?`)) return;
  try {
    await invoke('remove_account', { id: acc.id });
    await refreshState();
    toast('Аккаунт удалён', 'ok', 2200);
  } catch (err) {
    toast(String(err), 'err');
  }
}

async function submitOffline(event) {
  event.preventDefault();
  const input = $('offline-name');
  const name = input.value.trim();
  if (!name) return;
  const btn = $('offline-form').querySelector('button[type="submit"]');
  btn.disabled = true;
  try {
    await invoke('offline_login', { name });
    input.value = '';
    await refreshState();
    toast(`Офлайн-аккаунт «${name}» добавлен`, 'ok');
  } catch (err) {
    toast(String(err), 'err');
  } finally {
    btn.disabled = false;
  }
}

/* ---------------- microsoft modal ---------------- */
function openMsModal() {
  const modal = $('modal');
  modal.hidden = false;
  $('ms-error').hidden = true;
  $('ms-code').textContent = '········';
  $('ms-status-text').textContent = 'Получаем код…';
  $('ms-open').disabled = true;
  document.querySelector('.ms-status .spinner').hidden = false;
  document.querySelector('.ms-status').hidden = false;
}

function closeMsModal() {
  if (state.msSession) {
    state.msSession.stopped = true;
    clearTimeout(state.msSession.timer);
    state.msSession = null;
  }
  $('modal').hidden = true;
}

function showMsError(message) {
  $('ms-error').textContent = message;
  $('ms-error').hidden = false;
  $('ms-status-text').textContent = 'Вход не завершён';
  document.querySelector('.ms-status .spinner').hidden = true;
}

async function startMicrosoft() {
  if (state.msSession) return;
  openMsModal();
  const session = { stopped: false, timer: null, data: null };
  state.msSession = session;
  try {
    const data = await invoke('ms_start');
    if (session.stopped) return;
    session.data = data;
    $('ms-code').textContent = data.userCode || '········';
    $('ms-open').disabled = false;
    const minutes = Math.max(1, Math.round((data.expiresIn || 900) / 60));
    $('ms-status-text').textContent = `Ожидаем подтверждение… Код действует ${minutes} мин.`;
    schedulePoll(session, Math.max(3, data.interval || 5));
  } catch (err) {
    if (!session.stopped) showMsError(String(err));
  }
}

function schedulePoll(session, seconds) {
  if (session.stopped) return;
  session.timer = setTimeout(async () => {
    if (session.stopped) return;
    try {
      const result = await invoke('ms_poll', { deviceCode: session.data.deviceCode });
      if (session.stopped) return;
      if (result && result.pending) {
        schedulePoll(session, Math.max(3, session.data.interval || 5));
        return;
      }
      session.stopped = true;
      state.msSession = null;
      $('modal').hidden = true;
      await refreshState();
      toast(`Вход выполнен: ${result.account ? result.account.name : 'аккаунт добавлен'}`, 'ok', 5000);
    } catch (err) {
      if (!session.stopped) showMsError(String(err));
    }
  }, seconds * 1000);
}

async function openMsLink() {
  if (!state.msSession || !state.msSession.data) return;
  try {
    await invoke('open_url', { url: state.msSession.data.verificationUri });
  } catch (err) {
    toast(String(err), 'err');
  }
}

async function copyMsCode() {
  if (!state.msSession || !state.msSession.data) return;
  const code = state.msSession.data.userCode || '';
  try {
    await navigator.clipboard.writeText(code);
    toast('Код скопирован', 'ok', 2000);
  } catch (e) {
    toast(`Код: ${code}`, 'info', 6000);
  }
}

/* ---------------- mods ---------------- */
function syncModKind() {
  const visuals = isVisuals();
  const modsEnabled = visuals || Boolean(currentLoader());
  const modTab = document.querySelector('#kind-tabs button[data-kind="mod"]');
  if (modTab) modTab.disabled = !modsEnabled;
  const note = $('mod-note');
  if (!modsEnabled) {
    note.hidden = false;
    note.innerHTML = svgIcon('i-warn');
    note.append(document.createTextNode(
      'Моды доступны только в сборках с загрузчиком. Выбери Fabric, Forge, NeoForge или Quilt на вкладке «Играть» — или запусти Some Visuals. Здесь можно ставить ресурспаки и шейдеры.'
    ));
    if (state.kind === 'mod') state.kind = 'resourcepack';
  } else {
    note.hidden = true;
  }
  document.querySelectorAll('#kind-tabs button').forEach(b => {
    const on = b.dataset.kind === state.kind;
    b.classList.toggle('active', on);
    b.setAttribute('aria-selected', String(on));
  });
  placeSegThumb($('kind-tabs'));
}

function skeletonGrid() {
  const box = $('results');
  box.replaceChildren();
  for (let i = 0; i < 6; i++) {
    const el = document.createElement('div');
    el.className = 'skeleton-card';
    box.append(el);
  }
}

async function searchMods() {
  if (state.view !== 'mods') return;
  syncModKind();
  const current = ++state.request;
  const visuals = isVisuals();
  const version = currentVersion();
  const loader = currentLoader();
  const kind = state.kind;
  $('previous').disabled = $('next').disabled = true;
  skeletonGrid();
  try {
    const result = await invoke('catalog', {
      query: $('query').value,
      kind,
      page: state.page,
      visuals,
      loader,
      version,
    });
    if (current !== state.request) return;
    renderResults(result, kind);
  } catch (err) {
    if (current !== state.request) return;
    const box = document.createElement('div');
    box.className = 'results-message';
    box.textContent = `Каталог недоступен: ${err}`;
    $('results').replaceChildren(box);
    $('page').textContent = '';
  }
}

function renderResults(result, kind) {
  const hits = (result && result.hits) || [];
  const box = $('results');
  box.replaceChildren();
  if (!hits.length) {
    const empty = document.createElement('div');
    empty.className = 'results-message';
    empty.textContent = 'Совместимых проектов не найдено. Попробуй другой запрос или тип.';
    box.append(empty);
    $('page').textContent = '';
    return;
  }
  hits.forEach((hit, i) => box.append(resultCard(hit, kind, i)));
  const total = Number(result.total_hits) || 0;
  const pages = Math.max(1, Math.ceil(total / 20));
  $('page').textContent = `Страница ${state.page + 1} из ${pages} · ${total.toLocaleString('ru')} проектов`;
  $('previous').disabled = state.page === 0;
  $('next').disabled = (state.page + 1) * 20 >= total || state.page >= 1000;
}

function resultCard(hit, kind, index) {
  const card = document.createElement('article');
  card.className = 'result-card';
  card.style.setProperty('--i', Math.min(index, 10));

  const iconUrl = String(hit.icon_url || '');
  let icon;
  if (iconUrl.startsWith('https://cdn.modrinth.com/')) {
    icon = document.createElement('img');
    icon.className = 'result-icon';
    icon.src = iconUrl;
    icon.alt = '';
    icon.loading = 'lazy';
  } else {
    icon = document.createElement('div');
    icon.className = 'result-icon';
    icon.innerHTML = svgIcon('i-box');
  }

  const body = document.createElement('div');
  body.className = 'result-body';
  const titleRow = document.createElement('div');
  titleRow.className = 'result-title';
  const title = document.createElement('strong');
  title.textContent = hit.title || 'Без названия';
  titleRow.append(title);
  if (hit.installed) {
    const pill = document.createElement('span');
    pill.className = 'installed-pill';
    pill.innerHTML = `${svgIcon('i-check')}Установлено`;
    titleRow.append(pill);
  }
  const desc = document.createElement('p');
  desc.className = 'result-desc';
  desc.textContent = hit.description || 'Без описания';
  const meta = document.createElement('div');
  meta.className = 'result-meta';
  const stats = document.createElement('small');
  stats.textContent = `${hit.author || 'неизвестно'} · ${formatNumber(hit.downloads)} загрузок`;
  const actions = document.createElement('div');
  actions.className = 'result-actions';
  if (!hit.installed) {
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'btn small';
    btn.textContent = 'Установить';
    btn.onclick = () => installMod(hit, kind, btn, titleRow);
    actions.append(btn);
  }
  meta.append(stats, actions);
  body.append(titleRow, desc, meta);
  card.append(icon, body);
  return card;
}

async function installMod(hit, kind, btn, titleRow) {
  const visuals = isVisuals();
  const loader = currentLoader();
  const version = currentVersion();
  btn.disabled = true;
  btn.innerHTML = '<span class="spinner spinner-sm"></span>Установка…';
  try {
    const count = await invoke('install', {
      project: hit.project_id,
      kind,
      visuals,
      loader,
      version,
    });
    if (titleRow && !titleRow.querySelector('.installed-pill')) {
      const pill = document.createElement('span');
      pill.className = 'installed-pill';
      pill.innerHTML = `${svgIcon('i-check')}Установлено`;
      titleRow.append(pill);
    }
    btn.remove();
    toast(`${hit.title}: установлено, проверено файлов — ${count}`, 'ok');
  } catch (err) {
    btn.disabled = false;
    btn.textContent = 'Повторить';
    toast(String(err), 'err', 6000);
  }
}

/* ---------------- settings ---------------- */
function syncSettingsUI() {
  const ram = Number(state.settings.ram_mb) || 4096;
  $('ram').value = String(Math.min(16384, Math.max(1024, ram)));
  updateRamUI();
  $('java-path').value = state.settings.java_path || '';
}

function updateRamUI() {
  const ram = Number($('ram').value) || 4096;
  const gb = ram / 1024;
  $('ram-out').textContent = `${Number.isInteger(gb) ? gb : gb.toFixed(1)} ГБ`;
  const pct = ((ram - 1024) / (16384 - 1024)) * 100;
  $('ram').style.setProperty('--fill', `${pct}%`);
}

function setJavaSummary(res) {
  const el = $('play-java');
  if (!el) return;
  el.textContent = res && res.found ? `Java ${res.major}` : 'подберётся автоматически';
  el.title = res && res.found ? res.path : '';
}

async function refreshJavaInfo() {
  const custom = (state.settings.java_path || '').trim();
  if (!custom) { setJavaSummary(null); return; }
  try {
    setJavaSummary(await invoke('check_java', { javaPath: custom }));
  } catch (e) {
    setJavaSummary(null);
  }
}

async function checkJava() {
  const btn = $('java-check');
  btn.disabled = true;
  $('java-hint').textContent = 'Проверяем Java…';
  try {
    const res = await invoke('check_java', { javaPath: $('java-path').value });
    setJavaSummary(res);
    if (res.found) {
      $('java-hint').textContent = `Найдена Java ${res.major}: ${res.path}. Для других версий лаунчер сам подберёт или скачает нужный JRE.`;
      toast(`Java ${res.major} найдена`, 'ok', 2600);
    } else {
      $('java-hint').textContent = 'Java не найдена. При запуске лаунчер автоматически скачает нужный JRE.';
      toast('Java не найдена — скачаем нужный JRE при запуске', 'warn', 4200);
    }
  } catch (err) {
    $('java-hint').textContent = String(err);
    toast(String(err), 'err');
  } finally {
    btn.disabled = false;
  }
}

async function saveSettings() {
  const btn = $('save-settings');
  btn.disabled = true;
  try {
    const s = await invoke('save_settings', {
      ramMb: Number($('ram').value) || 4096,
      javaPath: $('java-path').value.trim(),
      profile: currentProfile(),
      version: currentVersion(),
      loader: currentLoader(),
    });
    state.settings = Object.assign({}, state.settings, s.settings || {});
    syncSettingsUI();
    renderAll();
    refreshJavaInfo();
    toast('Настройки сохранены', 'ok', 2600);
  } catch (err) {
    toast(String(err), 'err');
  } finally {
    btn.disabled = false;
  }
}

async function openFolder(kind) {
  try {
    const args = { visuals: isVisuals(), loader: currentLoader(), version: currentVersion() };
    if (kind === 'mods') {
      await invoke('open_mods_folder', args);
    } else {
      await invoke('open_folder', args);
    }
  } catch (err) {
    toast(String(err), 'err');
  }
}

/* ---------------- theme ---------------- */
function buildSwatches() {
  const box = $('swatches');
  box.replaceChildren();
  PRESETS.forEach(color => {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'swatch';
    b.title = color;
    b.style.background = color;
    b.setAttribute('aria-label', `Акцент ${color}`);
    b.onclick = () => {
      theme.accent = color;
      applyTheme();
    };
    box.append(b);
  });
}

function applyTheme(save = true) {
  document.documentElement.style.setProperty('--accent', theme.accent);
  document.body.classList.toggle('right', theme.side === 'right');
  $('custom').textContent = theme.css || '';
  $('accent').value = theme.accent;
  document.querySelectorAll('.swatch').forEach(s => {
    s.classList.toggle('active', s.title.toLowerCase() === theme.accent.toLowerCase());
  });
  document.querySelectorAll('#side-tabs button').forEach(b => {
    b.classList.toggle('active', b.dataset.side === theme.side);
  });
  if (save) {
    try { localStorage.setItem(THEME_KEY, JSON.stringify(theme)); } catch (e) { /* ignore */ }
  }
  placeSegThumb($('side-tabs'));
}

function loadTheme() {
  try {
    const raw = JSON.parse(localStorage.getItem(THEME_KEY) || 'null');
    if (raw && typeof raw === 'object') {
      theme = {
        accent: /^#[0-9a-f]{6}$/i.test(raw.accent || '') ? raw.accent : DEFAULT_THEME.accent,
        side: raw.side === 'right' ? 'right' : 'left',
        css: typeof raw.css === 'string' ? raw.css.slice(0, 16000) : '',
      };
    } else {
      theme = { ...DEFAULT_THEME };
    }
  } catch (e) {
    theme = { ...DEFAULT_THEME };
  }
  buildSwatches();
  $('css').value = theme.css;
  applyTheme(false);
}

/* ---------------- updates ---------------- */
function renderUpdateGate() {
  const gate = $('update-gate');
  const app = $('app');
  if (!gate) return;
  const u = state.update;
  const errorMode = u.phase === 'error';
  const updateMode = u.phase === 'available' || u.phase === 'downloading' || u.phase === 'installing';
  const show = errorMode || updateMode;
  gate.hidden = !show;
  if (app) app.inert = show;
  const modal = $('modal');
  if (modal) modal.inert = show;
  if (!show) return;

  const kicker = $('update-gate-kicker');
  const title = $('update-gate-title');
  const text = $('update-gate-text');
  const notes = $('update-gate-notes');
  const errorBox = $('update-gate-error');
  const progress = $('update-gate-progress');
  const fill = $('update-gate-fill');
  const percent = $('update-gate-percent');
  const install = $('update-gate-install');
  const installText = $('update-gate-install-text');
  const retry = $('update-gate-retry');
  if (!kicker || !title || !text || !notes || !errorBox || !progress || !fill || !percent || !install || !installText || !retry) return;

  if (errorMode) {
    kicker.textContent = 'Проверка обновлений';
    title.textContent = 'Не удалось проверить обновления';
    text.textContent = 'Запуск Minecraft заблокирован, пока лаунчер не убедится, что установлена актуальная версия. Проверь подключение к интернету и попробуй снова.';
    notes.hidden = true;
    errorBox.hidden = false;
    errorBox.textContent = u.error || 'Нет связи с GitHub или сервером обновлений.';
    progress.hidden = true;
    install.hidden = true;
    retry.hidden = false;
    retry.disabled = false;
    if (!gate.contains(document.activeElement)) retry.focus({ preventScroll: true });
    return;
  }

  kicker.textContent = 'Обязательное обновление';
  if (u.phase === 'available') {
    title.textContent = u.version ? `Обнови лаунчер до ${u.version}` : 'Обнови лаунчер';
    text.textContent = 'Чтобы запустить Minecraft, нужно установить обновление. Лаунчер перезапустится автоматически.';
  } else if (u.phase === 'downloading') {
    title.textContent = u.version ? `Загрузка обновления ${u.version}` : 'Загрузка обновления';
    text.textContent = 'Идёт загрузка. После установки лаунчер перезапустится автоматически.';
  } else {
    title.textContent = u.version ? `Установка обновления ${u.version}` : 'Установка обновления';
    text.textContent = 'Установка завершается. Лаунчер перезапустится автоматически.';
  }

  const noteText = (u.notes || '').trim();
  notes.hidden = !noteText;
  notes.textContent = noteText;

  errorBox.hidden = !u.installError;
  errorBox.textContent = u.installError || '';

  const showProgress = u.phase === 'downloading' || u.phase === 'installing';
  progress.hidden = !showProgress;
  const pct = Math.max(0, Math.min(100, Number(u.percent) || 0));
  fill.style.width = `${pct}%`;
  percent.textContent = `${Math.round(pct)}%`;

  install.hidden = false;
  install.disabled = u.phase !== 'available';
  installText.textContent = u.phase === 'available'
    ? 'Обновить и перезапустить'
    : u.phase === 'downloading'
      ? `Загрузка… ${Math.round(pct)}%`
      : 'Установка…';
  retry.hidden = true;
  if (u.phase === 'available' && !gate.contains(document.activeElement)) install.focus({ preventScroll: true });
}

function renderUpdates() {
  const u = state.update;
  const tag = $('version-tag');
  if (tag && u.current) tag.textContent = `v${u.current} · 4 загрузчика`;
  const title = $('update-title');
  if (title) title.textContent = `Some Visuals Launcher${u.current ? ` ${u.current}` : ''}`;

  const status = $('update-status');
  const check = $('update-check');
  const install = $('update-install');
  const bar = $('update-bar');
  const fill = $('update-fill');
  const notes = $('update-notes');
  const chip = $('update-chip');
  const chipText = $('update-chip-text');
  if (!status || !check || !install || !bar || !fill || !notes || !chip || !chipText) return;

  const busy = u.phase === 'checking' || u.phase === 'downloading' || u.phase === 'installing';
  let text = 'Проверка обновлений…';
  if (u.phase === 'none') text = u.offline
    ? 'Установлена последняя версия (по сохранённой проверке).'
    : 'Установлена последняя версия.';
  else if (u.phase === 'available') text = `Доступно обязательное обновление ${u.version}.`;
  else if (u.phase === 'downloading') text = `Загрузка обновления ${u.version}… ${Math.round(u.percent)}%`;
  else if (u.phase === 'installing') text = `Установка обновления ${u.version}. Лаунчер перезапустится автоматически.`;
  else if (u.phase === 'error') text = `Не удалось проверить обновления: ${u.error}`;

  status.textContent = text;
  status.classList.toggle('error-text', u.phase === 'error');

  check.disabled = busy;
  check.innerHTML = u.phase === 'checking'
    ? '<span class="spinner spinner-sm"></span>Проверка…'
    : `${svgIcon('i-refresh')}Проверить обновления`;
  install.hidden = u.phase !== 'available';
  install.disabled = busy;

  const showBar = u.phase === 'downloading' || u.phase === 'installing';
  bar.hidden = !showBar;
  fill.style.width = `${Math.max(0, Math.min(100, u.percent))}%`;

  const noteText = (u.notes || '').trim();
  notes.hidden = !noteText || !(u.phase === 'available' || u.phase === 'downloading' || u.phase === 'installing');
  notes.textContent = noteText;

  const showChip = u.phase === 'available' || u.phase === 'downloading' || u.phase === 'installing';
  chip.hidden = !showChip;
  chip.disabled = u.phase !== 'available';
  if (u.phase === 'available') chipText.textContent = `Обновить до ${u.version}`;
  else if (u.phase === 'downloading') chipText.textContent = `Загрузка обновления… ${Math.round(u.percent)}%`;
  else if (u.phase === 'installing') chipText.textContent = 'Установка обновления…';

  renderUpdateGate();
  refreshLaunchButton();
}

async function checkForUpdates(manual = false) {
  const u = state.update;
  if (u.phase === 'checking' || u.phase === 'downloading' || u.phase === 'installing') return;
  u.phase = 'checking';
  u.error = '';
  u.installError = '';
  renderUpdates();
  try {
    const res = await invoke('check_update');
    u.current = res.current || u.current;
    u.offline = Boolean(res.offline);
    if (res.available) {
      u.phase = 'available';
      u.version = res.version || '';
      u.notes = res.notes || '';
      u.installError = '';
      if (manual) toast(`Доступно обязательное обновление ${u.version}`, 'ok', 3600);
    } else {
      u.phase = 'none';
      u.version = '';
      u.notes = '';
      if (manual) toast('Установлена последняя версия', 'ok', 2600);
    }
  } catch (err) {
    console.error('update check failed', err);
    u.phase = 'error';
    u.error = 'Нет связи с GitHub или сервером обновлений.';
    if (manual) toast('Не удалось проверить обновления. Проверь подключение.', 'err', 6000);
  }
  renderUpdates();
}

async function startUpdate() {
  const u = state.update;
  if (u.phase !== 'available') return;
  u.phase = 'downloading';
  u.percent = 0;
  u.error = '';
  u.installError = '';
  renderUpdates();
  toast(`Загрузка обновления ${u.version}…`, 'info', 3000);
  try {
    await invoke('install_update');
    u.phase = 'installing';
    u.percent = 100;
    u.installing = true;
    renderUpdates();
  } catch (err) {
    if (u.installing || u.phase === 'installing') return;
    console.error('update install failed', err);
    u.phase = 'available';
    u.percent = 0;
    u.installError = 'Не удалось установить обновление. Проверь подключение к интернету и попробуй ещё раз.';
    renderUpdates();
    toast('Не удалось установить обновление. Проверь подключение и попробуй ещё раз.', 'err', 6500);
  }
}

function listenUpdates() {
  try {
    window.__TAURI__.event.listen('update-progress', event => {
      const p = event && event.payload;
      if (!p) return;
      const u = state.update;
      if (p.stage === 'installing') {
        u.phase = 'installing';
        u.percent = 100;
        u.installing = true;
      } else if (u.phase === 'downloading') {
        if (p.total) u.percent = Math.min(100, (Number(p.downloaded) || 0) / Number(p.total) * 100);
        else u.percent = Math.min(95, u.percent + 1);
      }
      renderUpdates();
    });
  } catch (e) { /* ignore */ }
}

async function initUpdates() {
  try {
    const current = await invoke('app_version');
    if (current) {
      state.update.current = String(current);
      renderUpdates();
    }
  } catch (e) { /* ignore */ }
  checkForUpdates(false);
}

/* ---------------- navigation / bindings ---------------- */
function switchView(view) {
  state.view = view;
  document.querySelectorAll('.nav-item').forEach(n => n.classList.toggle('active', n.dataset.view === view));
  document.querySelectorAll('.view').forEach(v => {
    const on = v.id === `view-${view}`;
    v.hidden = !on;
    if (on) {
      v.classList.remove('view-enter');
      void v.offsetWidth;
      v.classList.add('view-enter');
    }
  });
  const content = document.querySelector('.content');
  if (content) content.scrollTop = 0;
  updateNavThumb();
  requestAnimationFrame(() => placeVisibleThumbs(true));
  if (view === 'mods') {
    state.page = 0;
    searchMods();
  }
}

function bindEvents() {
  document.querySelectorAll('.nav-item').forEach(btn => {
    btn.onclick = () => switchView(btn.dataset.view);
  });
  $('side-account').onclick = () => switchView('accounts');
  $('play-account').onclick = () => switchView('accounts');
  $('dock-mods').onclick = () => switchView('mods');

  document.querySelectorAll('.profile-card').forEach(btn => {
    btn.onclick = () => setProfile(btn.dataset.profile);
  });
  $('version').onchange = async () => {
    if (isVisuals()) return;
    const version = $('version').value;
    state.settings.version = version;
    state.loaders = null;
    renderPlay();
    await persistSettings(true);
    await refreshLoaders(version, true);
  };
  document.querySelectorAll('#loader-tabs button').forEach(btn => {
    btn.onclick = async () => {
      if (btn.disabled || state.busy || isVisuals()) return;
      const loader = btn.dataset.loader || '';
      if ((state.settings.loader || '') === loader) return;
      state.settings.loader = loader;
      renderPlay();
      await persistSettings(true);
      renderPlay();
      if (state.view === 'mods') searchMods();
    };
  });
  $('launch').onclick = launchGame;
  $('play-folder').onclick = () => openFolder('instance');

  $('license-form').onsubmit = submitLicense;
  $('license-key').oninput = () => {
    const el = $('license-key');
    const formatted = licenseBody(el.value);
    if (el.value !== formatted) el.value = formatted;
    $('license-error').hidden = true;
  };
  $('license-refresh').onclick = () => refreshLicense(true);
  $('license-forget').onclick = forgetLicense;

  $('offline-form').onsubmit = submitOffline;
  $('ms-login').onclick = startMicrosoft;
  $('ms-cancel').onclick = closeMsModal;
  $('ms-open').onclick = openMsLink;
  $('ms-copy').onclick = copyMsCode;
  $('modal').onclick = event => { if (event.target === $('modal')) closeMsModal(); };
  document.addEventListener('keydown', event => {
    if (event.key === 'Escape' && !$('modal').hidden) closeMsModal();
  });

  document.querySelectorAll('#kind-tabs button').forEach(btn => {
    btn.onclick = () => {
      if (btn.disabled) return;
      state.kind = btn.dataset.kind;
      state.page = 0;
      syncModKind();
      searchMods();
    };
  });
  $('search').onsubmit = event => {
    event.preventDefault();
    state.page = 0;
    searchMods();
  };
  $('previous').onclick = () => { if (state.page > 0) { state.page--; searchMods(); } };
  $('next').onclick = () => { state.page++; searchMods(); };

  $('ram').oninput = updateRamUI;
  $('java-check').onclick = checkJava;
  $('save-settings').onclick = saveSettings;
  $('open-instance').onclick = () => openFolder('instance');
  $('open-mods').onclick = () => openFolder('mods');

  $('update-check').onclick = () => checkForUpdates(true);
  $('update-install').onclick = startUpdate;
  $('update-github').onclick = async () => {
    try {
      await invoke('open_releases');
    } catch (err) {
      toast(`Не удалось открыть ссылку: ${err}`, 'err');
    }
  };
  $('update-chip').onclick = () => {
    if (state.update.phase === 'available') startUpdate();
    else switchView('settings');
  };
  $('update-gate-install').onclick = startUpdate;
  $('update-gate-retry').onclick = () => checkForUpdates(true);

  $('accent').oninput = () => { theme.accent = $('accent').value; applyTheme(); };
  document.querySelectorAll('#side-tabs button').forEach(btn => {
    btn.onclick = () => { theme.side = btn.dataset.side; applyTheme(); };
  });
  $('apply').onclick = () => {
    theme.accent = $('accent').value;
    theme.css = $('css').value;
    applyTheme();
    toast('Тема применена', 'ok', 2200);
  };
  $('reset-theme').onclick = () => {
    theme = { ...DEFAULT_THEME };
    $('css').value = '';
    applyTheme();
    toast('Тема сброшена', 'ok', 2200);
  };
}

async function loadReleases() {
  try {
    const list = await invoke('releases');
    state.releases = Array.isArray(list) ? list : [];
  } catch (e) {
    state.releases = [];
  }
  if (!state.releases.includes('1.21.11')) state.releases.unshift('1.21.11');
  renderPlay();
}

/* ---------------- init ---------------- */
async function init() {
  loadTheme();
  bindEvents();
  refreshLaunchButton();
  listenProgress();
  listenUpdates();
  try {
    await refreshState();
  } catch (err) {
    toast(`Не удалось загрузить настройки: ${err}`, 'err');
  }
  loadReleases();
  refreshJavaInfo();
  initUpdates();
  initLicense();
  if (!isVisuals()) await refreshLoaders(currentVersion());
  updateNavThumb(false);
  placeVisibleThumbs(false);
  requestAnimationFrame(() => {
    updateNavThumb(false);
    placeVisibleThumbs(false);
  });
  let resizeRaf = 0;
  window.addEventListener('resize', () => {
    if (resizeRaf) cancelAnimationFrame(resizeRaf);
    resizeRaf = requestAnimationFrame(() => {
      resizeRaf = 0;
      updateNavThumb(false);
      placeVisibleThumbs(false);
    });
  });
}

init();
