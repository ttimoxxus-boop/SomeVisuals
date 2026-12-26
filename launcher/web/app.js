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
  settings: { ram_mb: 4096, java_path: '', profile: 'visuals', version: '1.21.11', loader: '', build: '' },
  builds: [],
  releases: [],
  view: 'play',
  busy: false,
  buildSwitching: false,
  kind: 'mod',
  installedMode: false,
  installed: {
    items: [],
    request: 0,
    loading: false,
    checking: false,
    updatingAll: false,
    updatingProject: '',
    toggling: '',
    deleting: false,
    status: '',
    error: '',
  },
  page: 0,
  request: 0,
  msSession: null,
  buildForm: {
    mode: 'create',
    id: '',
    version: '',
    loader: '',
    loaders: null,
    loadersReq: 0,
    submitting: false,
    returnFocus: null,
  },
  confirm: { kind: 'build', id: '', item: null, busy: false, returnFocus: null },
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
    kind: '',
    email: null,
    name: null,
    picture: null,
    perpetual: false,
    message: '',
    keyMasked: '',
    durationDays: null,
    activatedAt: null,
    expiresAt: null,
    daysLeft: null,
    trialStartedAt: null,
    tokenExpiresAt: null,
    hwidShort: '',
    tokenTtlNote: '',
  },
  licenseBusy: false,
  licenseActivating: false,
  guestBusy: false,
  licenseLogin: { phase: 'idle', deviceCode: '', userCode: '', url: '', error: '' },
  licensePollTimer: 0,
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
  placeSegThumb($('build-loader-tabs'), animate);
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

function currentProfile() {
  return state.settings.profile === 'vanilla' ? 'vanilla' : 'visuals';
}
function isVisuals() {
  return currentProfile() === 'visuals';
}
function currentBuild() {
  if (isVisuals()) return null;
  return state.builds.find(b => b.id === state.settings.build) || null;
}
function currentVersion() {
  if (isVisuals()) return '1.21.11';
  const build = currentBuild();
  return (build && build.version) || state.settings.version || '1.21.11';
}
function currentLoader() {
  if (isVisuals()) return 'fabric';
  const build = currentBuild();
  return (build ? build.loader : state.settings.loader) || '';
}
function currentBuildId() {
  return isVisuals() ? '' : (state.settings.build || '');
}
function buildMeta(build) {
  const loader = loaderName(build.loader);
  return loader ? `${build.version} · ${loader}` : `${build.version} · без загрузчика`;
}
function activeAccount() {
  return state.accounts.find(a => a.id === state.active) || null;
}

/* ---------------- state ---------------- */
function applyState(s) {
  s = s || {};
  state.accounts = Array.isArray(s.accounts) ? s.accounts : [];
  state.active = s.active || '';
  state.settings = Object.assign(
    { ram_mb: 4096, java_path: '', profile: 'visuals', version: '1.21.11', loader: '', build: '' },
    s.settings || {}
  );
  state.builds = Array.isArray(s.builds) ? s.builds : [];
  if (!['visuals', 'vanilla'].includes(state.settings.profile)) state.settings.profile = 'visuals';
  if (!['', 'fabric', 'forge', 'neoforge', 'quilt'].includes(state.settings.loader)) state.settings.loader = '';
  if (typeof state.settings.build !== 'string') state.settings.build = '';
  if (state.settings.profile === 'vanilla' && !state.builds.some(b => b.id === state.settings.build)) {
    state.settings.profile = 'visuals';
    state.settings.build = '';
  }
  syncSettingsUI();
}

async function refreshState() {
  applyState(await invoke('state'));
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
      profile: currentProfile(),
      version: currentVersion(),
      loader: currentLoader() || '',
      build: currentBuildId(),
    });
    applyState(s);
    return true;
  } catch (err) {
    if (!silent) toast(String(err), 'err');
    return false;
  }
}

/* ---------------- play view ---------------- */
function buildCountText(n) {
  return `${n} ${plural(n, 'сборка', 'сборки', 'сборок')}`;
}

function createBuildCard(build) {
  const btn = document.createElement('button');
  btn.type = 'button';
  btn.className = 'profile-card profile-build';
  btn.dataset.buildId = build.id;

  const tile = document.createElement('span');
  tile.className = 'tile tile-40 profile-tile';
  tile.innerHTML = svgIcon('i-cube');

  const text = document.createElement('span');
  text.className = 'profile-text';
  const name = document.createElement('strong');
  name.textContent = build.name;
  const meta = document.createElement('small');
  meta.textContent = buildMeta(build);
  text.append(name, meta);

  const check = document.createElement('span');
  check.className = 'profile-check';
  check.innerHTML = svgIcon('i-check');

  btn.append(tile, text, check);
  btn.addEventListener('click', () => selectBuild(build.id));
  return btn;
}

function renderBuilds() {
  const box = $('profiles');
  swapText($('build-note'), buildCountText(1 + state.builds.length));
  const sig = JSON.stringify(state.builds.map(b => [b.id, b.name, b.version, b.loader]));
  if (box.dataset.buildsSig !== sig) {
    box.querySelectorAll('.profile-build').forEach(el => el.remove());
    const frag = document.createDocumentFragment();
    state.builds.forEach(build => frag.append(createBuildCard(build)));
    box.append(frag);
    box.dataset.buildsSig = sig;
  }
  const visuals = isVisuals();
  const activeId = state.settings.build || '';
  box.querySelectorAll('.profile-card').forEach(card => {
    const visualsCard = card.dataset.build === 'visuals';
    const on = visualsCard ? visuals : (!visuals && card.dataset.buildId === activeId);
    card.classList.toggle('selected', on);
    card.setAttribute('aria-pressed', String(on));
  });
}

function renderPlay() {
  const visuals = isVisuals();
  const build = currentBuild();
  renderBuilds();

  const loader = currentLoader();
  const version = currentVersion();
  const title = visuals ? 'Some Visuals' : (build ? build.name : 'Сборка');
  const loaderLabel = loader ? loaderName(loader) : '';
  const meta = visuals
    ? '1.21.11 · Fabric 0.20.1'
    : loader
      ? `${version} · ${loaderLabel}`
      : `${version} · без модов`;

  swapText(
    $('play-sub'),
    visuals
      ? 'Прямой запуск Minecraft 1.21.11 с Some Visuals: свой ClickGUI, HUD-виджеты, профили конфигов, Fast Exp и автокликер. Игра и Java скачиваются сами.'
      : loader
        ? `Прямой запуск Minecraft ${version} с ${loaderLabel}: игра, Java и загрузчик скачиваются сами, моды — из каталога Modrinth.`
        : `Прямой запуск чистого Minecraft ${version} без модов. Игра и Java скачиваются сами, официальный лаунчер не нужен.`
  );
  $('gui-hint').hidden = !visuals;
  $('visuals-showcase').hidden = !visuals;
  $('build-manage').hidden = !build;
  if (build) {
    $('clone-build').setAttribute('aria-label', `Клонировать сборку «${build.name}»`);
    $('rename-build').setAttribute('aria-label', `Переименовать сборку «${build.name}»`);
    $('delete-build').setAttribute('aria-label', `Удалить сборку «${build.name}»`);
  }

  swapText($('top-build-name'), title);
  swapText($('top-build-meta'), meta);
  setBuildIcon($('top-build-icon'), visuals);
  swapText($('dock-build-name'), title);
  swapText($('dock-build-meta'), meta);
  setBuildIcon($('dock-build-icon'), visuals);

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
          ['Загрузчик', loaderLabel],
          ['Моды', 'доступны из каталога'],
          ['Папка', 'отдельная'],
        ]
      : [
          ['Minecraft', version],
          ['Загрузчик', 'нет'],
          ['Моды', 'не поддерживаются'],
          ['Папка', 'отдельная'],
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
  $('build-hint').textContent = visuals
    ? 'Моды, ресурспаки и шейдеры — в разделе «Моды и дополнения».'
    : loader
      ? 'Моды, ресурспаки и шейдеры — в разделе «Моды и дополнения». У сборки своя папка: сохранения и настройки не пересекаются с другими.'
      : 'Чистый Minecraft без модов. Ресурспаки и шейдеры — в «Модах и дополнениях»; для модов создай сборку с загрузчиком.';

  $('mod-target-text').textContent = visuals
    ? 'Some Visuals · 1.21.11 · Fabric'
    : build
      ? `${build.name} · ${buildMeta(build)}`
      : `Minecraft ${version}`;
  const modsLabel = $('open-mods-label');
  if (modsLabel) modsLabel.textContent = visuals || loader ? 'Папка модов' : 'Папка ресурспаков';
  syncModKind();
}

async function selectVisuals() {
  if (state.busy || state.buildSwitching || isVisuals()) return;
  state.buildSwitching = true;
  state.settings.profile = 'visuals';
  state.settings.build = '';
  state.settings.version = '1.21.11';
  setHeadStatus('', 'Готово к запуску');
  renderPlay();
  try {
    const ok = await persistSettings(true);
    if (!ok) {
      try { applyState(await invoke('state')); } catch (e) { /* keep local */ }
      setHeadStatus('err', 'Не удалось сохранить выбор');
    }
    renderAll();
    if (state.view === 'mods') refreshModsView();
  } finally {
    state.buildSwitching = false;
  }
}

async function selectBuild(id) {
  if (state.busy || state.buildSwitching) return;
  if (!isVisuals() && state.settings.build === id) return;
  state.buildSwitching = true;
  try {
    const s = await invoke('select_build', { id });
    applyState(s);
    setHeadStatus('', 'Готово к запуску');
    renderAll();
    if (state.view === 'mods') refreshModsView();
  } catch (err) {
    toast(String(err), 'err');
  } finally {
    state.buildSwitching = false;
  }
}

/* ---------------- build dialog ---------------- */
function buildVersionList() {
  return state.releases.length ? state.releases : ['1.21.11'];
}

function fillBuildVersions(selected) {
  const sel = $('build-version');
  const list = buildVersionList();
  sel.replaceChildren(...list.map(v => new Option(v, v)));
  sel.value = list.includes(selected) ? selected : list[0];
  return sel.value;
}

function renderBuildFormLoaders() {
  const form = state.buildForm;
  const loading = form.loaders === undefined;
  const map = form.loaders && typeof form.loaders === 'object' ? form.loaders : null;
  const version = form.version || $('build-version').value;
  const chosen = form.loader || '';
  document.querySelectorAll('#build-loader-tabs button').forEach(btn => {
    const id = btn.dataset.loader || '';
    const on = id === chosen;
    const unavailable = Boolean(id) && Boolean(map) && !(id in map);
    btn.classList.toggle('active', on);
    btn.setAttribute('aria-checked', String(on));
    btn.disabled = unavailable || form.submitting;
    btn.title = unavailable ? `${loaderName(id)} недоступен для Minecraft ${version}` : '';
  });
  const hint = $('build-loader-hint');
  if (loading) hint.textContent = 'Проверяем доступные загрузчики…';
  else if (!map) hint.textContent = 'Не удалось проверить загрузчики. Сборку создать можно — совместимость проверится при запуске.';
  else if (chosen && !(chosen in map)) hint.textContent = `${loaderName(chosen)} недоступен для Minecraft ${version}.`;
  else hint.textContent = LOADER_NOTES[chosen] || LOADER_NOTES[''];
  placeSegThumb($('build-loader-tabs'));
}

async function loadBuildLoaders(version) {
  const form = state.buildForm;
  const token = ++form.loadersReq;
  form.version = version;
  form.loaders = undefined;
  renderBuildFormLoaders();
  let next = null;
  try {
    const res = await invoke('loaders', { version });
    next = res && typeof res === 'object' ? res : {};
  } catch (err) {
    next = null;
  }
  if (token !== form.loadersReq || form.mode !== 'create' || $('build-modal').hidden) return;
  form.loaders = next;
  if (form.loader && next && !(form.loader in next)) form.loader = '';
  renderBuildFormLoaders();
}

function cloneDefaultName(name) {
  const suffix = ' (копия)';
  const base = Array.from(name || '').slice(0, 48 - suffix.length).join('').trim();
  return `${base || 'Сборка'}${suffix}`;
}

function openBuildModal(mode = 'create') {
  if (state.busy) return;
  const rename = mode === 'rename';
  const clone = mode === 'clone';
  const build = currentBuild();
  if ((rename || clone) && !build) return;
  const form = state.buildForm;
  form.mode = mode;
  form.id = rename || clone ? build.id : '';
  form.submitting = false;
  form.loadersReq++;
  form.loaders = null;
  form.loader = '';
  form.version = '';
  form.returnFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;

  $('build-modal-title').textContent = clone ? 'Клонировать сборку' : rename ? 'Переименовать сборку' : 'Новая сборка';
  $('build-modal-sub').textContent = clone
    ? 'Копия выбранной сборки: название и содержимое. Версия и загрузчик сохранятся.'
    : rename
      ? 'Новое название для выбранной сборки. Версия и загрузчик не меняются.'
      : 'Своё название, версия Minecraft и загрузчик. У сборки будет отдельная папка.';
  $('build-create-fields').hidden = rename || clone;
  $('build-clone-fields').hidden = !clone;
  $('build-error').hidden = true;
  $('build-error').textContent = '';
  $('build-name').disabled = false;
  $('build-name').value = clone ? cloneDefaultName(build.name) : rename ? build.name : '';
  $('build-copy').checked = true;
  $('build-copy').disabled = false;
  $('build-version').disabled = false;
  $('build-submit').disabled = false;
  $('build-submit').textContent = clone ? 'Клонировать' : rename ? 'Сохранить' : 'Создать сборку';
  $('build-dismiss').disabled = false;
  $('build-cancel').disabled = false;

  if (!rename && !clone) {
    const preferred = build && build.loader ? build.loader : 'fabric';
    const version = fillBuildVersions(currentVersion());
    form.loader = preferred;
    form.version = version;
    loadBuildLoaders(version);
  }

  $('build-modal').hidden = false;
  requestAnimationFrame(() => {
    $('build-name').focus();
    $('build-name').select();
    if (!rename && !clone) placeSegThumb($('build-loader-tabs'), false);
  });
}

function closeBuildModal(force = false) {
  const form = state.buildForm;
  if (form.submitting && !force) return;
  $('build-modal').hidden = true;
  form.loadersReq++;
  form.submitting = false;
  const back = form.returnFocus;
  form.returnFocus = null;
  if (back && back.isConnected && !back.hidden && !back.disabled) back.focus();
}

async function submitBuildForm(event) {
  event.preventDefault();
  const form = state.buildForm;
  if (form.submitting) return;
  const rename = form.mode === 'rename';
  const clone = form.mode === 'clone';
  const creating = !rename && !clone;
  const name = $('build-name').value.trim();
  const errEl = $('build-error');
  if (!name) {
    errEl.textContent = 'Введи название сборки';
    errEl.hidden = false;
    $('build-name').focus();
    return;
  }
  errEl.hidden = true;
  const version = $('build-version').value;
  if (creating && !/^[A-Za-z0-9._-]+$/.test(version || '')) {
    errEl.textContent = 'Выбери версию Minecraft';
    errEl.hidden = false;
    return;
  }
  form.submitting = true;
  const btn = $('build-submit');
  const label = btn.textContent;
  btn.disabled = true;
  btn.textContent = clone ? 'Копируем…' : rename ? 'Сохраняем…' : 'Создаём…';
  $('build-dismiss').disabled = true;
  $('build-cancel').disabled = true;
  $('build-name').disabled = true;
  $('build-version').disabled = true;
  $('build-copy').disabled = true;
  document.querySelectorAll('#build-loader-tabs button').forEach(b => { b.disabled = true; });
  try {
    const s = clone
      ? await invoke('clone_build', { id: form.id, name, copy: $('build-copy').checked })
      : rename
        ? await invoke('rename_build', { id: form.id, name })
        : await invoke('create_build', { name, version, loader: form.loader || '' });
    const clonedWithContent = clone && $('build-copy').checked;
    form.submitting = false;
    $('build-version').disabled = false;
    $('build-name').disabled = false;
    $('build-copy').disabled = false;
    closeBuildModal(true);
    applyState(s);
    setHeadStatus('', 'Готово к запуску');
    renderAll();
    if (state.view === 'mods') refreshModsView();
    toast(
      clone
        ? (clonedWithContent ? `Сборка «${name}» склонирована с модами и настройками` : `Создана пустая копия сборки «${name}»`)
        : rename
          ? 'Сборка переименована'
          : `Сборка «${name}» создана`,
      'ok',
      2800
    );
    if (!rename) {
      const createdId = state.settings.build;
      requestAnimationFrame(() => {
        const card = Array.from($('profiles').querySelectorAll('.profile-build'))
          .find(el => el.dataset.buildId === createdId);
        if (!card) return;
        card.focus({ preventScroll: true });
        card.scrollIntoView({ block: 'nearest' });
      });
    }
  } catch (err) {
    form.submitting = false;
    errEl.textContent = String(err);
    errEl.hidden = false;
    btn.disabled = false;
    btn.textContent = label;
    $('build-dismiss').disabled = false;
    $('build-cancel').disabled = false;
    $('build-name').disabled = false;
    $('build-version').disabled = false;
    $('build-copy').disabled = false;
    renderBuildFormLoaders();
    $('build-name').focus();
  }
}

function openDeleteConfirm() {
  const build = currentBuild();
  if (!build || state.busy) return;
  state.confirm.kind = 'build';
  state.confirm.item = null;
  state.confirm.id = build.id;
  state.confirm.busy = false;
  state.confirm.returnFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  $('confirm-title').textContent = 'Удалить сборку?';
  $('confirm-sub').textContent = 'Файлы сборки будут удалены с компьютера';
  $('confirm-text').textContent = `Сборка «${build.name}» и её папка с модами, ресурспаками, шейдерами и сохранениями будут удалены. Это действие нельзя отменить.`;
  $('confirm-error').hidden = true;
  $('confirm-error').textContent = '';
  $('confirm-ok').disabled = false;
  $('confirm-ok').textContent = 'Удалить сборку';
  $('confirm-cancel').disabled = false;
  $('confirm-modal').hidden = false;
  requestAnimationFrame(() => $('confirm-cancel').focus());
}

function closeConfirm(force = false) {
  if (state.confirm.busy && !force) return;
  $('confirm-modal').hidden = true;
  const back = state.confirm.returnFocus;
  state.confirm = { kind: 'build', id: '', item: null, busy: false, returnFocus: null };
  if (back && back.isConnected && !back.hidden && !back.disabled) back.focus();
}

async function confirmDeleteBuild() {
  if (!state.confirm.id || state.confirm.busy) return;
  const id = state.confirm.id;
  state.confirm.busy = true;
  const ok = $('confirm-ok');
  const cancel = $('confirm-cancel');
  ok.disabled = true;
  cancel.disabled = true;
  ok.textContent = 'Удаляем…';
  $('confirm-error').hidden = true;
  try {
    const s = await invoke('delete_build', { id });
    $('confirm-modal').hidden = true;
    state.confirm = { kind: 'build', id: '', item: null, busy: false, returnFocus: null };
    applyState(s);
    setHeadStatus('', 'Готово к запуску');
    renderAll();
    if (state.view === 'mods') refreshModsView();
    toast('Сборка удалена', 'info', 2600);
    const target = $('profiles').querySelector('.profile-card.selected') || $('create-build');
    if (target && !target.disabled) target.focus();
  } catch (err) {
    state.confirm.busy = false;
    ok.disabled = false;
    cancel.disabled = false;
    ok.textContent = 'Удалить сборку';
    const errEl = $('confirm-error');
    errEl.textContent = String(err);
    errEl.hidden = false;
  }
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
  const create = $('create-build');
  if (create) create.disabled = state.busy;
  const clone = $('clone-build');
  if (clone) clone.disabled = state.busy;
  const rename = $('rename-build');
  if (rename) rename.disabled = state.busy;
  const remove = $('delete-build');
  if (remove) remove.disabled = state.busy;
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
      toast((lic && lic.message) || 'Лицензия не активна. Войди в аккаунт или включи гостевой доступ в разделе «Лицензия».', kindForLicense(lic), 6500);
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
      build: currentBuildId(),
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
  none: 'Лицензия не активирована',
  no_license: 'Лицензия не выдана',
  expired: 'Срок лицензии истёк',
  revoked: 'Ключ отозван',
  offline_expired: 'Нужна проверка онлайн',
  invalid: 'Данные лицензии не подходят этому ПК',
  trial_expired: 'Гостевой доступ истёк',
  blocked: 'Аккаунт заблокирован',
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
  if (lic.state === 'invalid' || lic.state === 'blocked') return 'err';
  return 'warn';
}

function kindForLicense(lic) {
  const tone = licenseTone(lic);
  if (tone === 'err') return 'err';
  if (tone === 'ok') return 'ok';
  if (tone === 'idle') return 'info';
  return 'warn';
}

function licenseSummary() {
  const lic = state.license;
  if (!lic || lic.state === 'loading') return 'Проверяется…';
  if (lic.valid) {
    if (lic.offline) return 'Активна · офлайн-проверка';
    if (lic.kind === 'guest') {
      const d = Number(lic.daysLeft) || 0;
      return `Гость · ${daysText(d)}`;
    }
    if (lic.perpetual) return 'Активна · бессрочно';
    const d = Number(lic.daysLeft) || 0;
    return `Активна · ${daysText(d)}`;
  }
  if (lic.state === 'none') return 'Вход не выполнен';
  if (lic.state === 'no_license') return 'Нет лицензии';
  if (lic.state === 'trial_expired') return 'Гость истёк';
  if (lic.state === 'expired') return 'Срок истёк';
  if (lic.state === 'revoked') return 'Ключ отозван';
  if (lic.state === 'blocked') return 'Аккаунт заблокирован';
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

const LICENSE_EMPTY = {
  state: 'loading',
  valid: false,
  offline: false,
  hasToken: false,
  kind: '',
  email: null,
  name: null,
  picture: null,
  perpetual: false,
  message: '',
  keyMasked: '',
  durationDays: null,
  activatedAt: null,
  expiresAt: null,
  daysLeft: null,
  trialStartedAt: null,
  tokenExpiresAt: null,
  hwidShort: '',
  tokenTtlNote: '',
};

function applyLicense(status) {
  if (!status || typeof status !== 'object') return;
  state.license = Object.assign({}, LICENSE_EMPTY, status);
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

  const kind = lic.kind || '';
  const isAccount = kind === 'account';
  const isGuest = kind === 'guest';

  const kicker = $('license-kicker');
  if (kicker) {
    kicker.textContent = isAccount ? 'Аккаунт Some Visuals' : isGuest ? 'Гостевой доступ' : kind === 'key' ? 'Ключ лицензии' : 'Статус лицензии';
  }
  const markIcon = $('license-mark-icon');
  if (markIcon) markIcon.setAttribute('href', isAccount ? '#i-user' : isGuest ? '#i-spark' : '#i-key');

  let message = lic.message || '';
  if (!message) {
    if (lic.state === 'active') {
      if (isAccount) message = 'Лицензия аккаунта активна на этом ПК. Можно запускать Some Visuals.';
      else if (isGuest) message = 'Гостевой доступ активен на этом ПК. Можно запускать Some Visuals.';
      else message = 'Ключ привязан к этому компьютеру. Можно запускать Some Visuals.';
    } else if (lic.state === 'none') {
      message = 'Войди в аккаунт или включи гостевой доступ на 3 дня — без лицензии Some Visuals не запускается.';
    } else if (lic.state === 'no_license') {
      message = 'Аккаунт подтверждён, но лицензия ещё не выдана. Попроси администратора выдать лицензию.';
    }
  }
  $('license-message').textContent = message;

  const factsEl = $('license-facts');
  if (lic.hasToken) {
    const rows = [];
    if (isAccount) {
      rows.push(['Аккаунт', lic.email || '—', true]);
      if (lic.name) rows.push(['Имя', lic.name]);
      if (lic.valid) {
        rows.push(['Лицензия', lic.perpetual ? 'Бессрочно' : `до ${formatLicenseDate(lic.expiresAt)}`]);
        rows.push(['Осталось', lic.perpetual ? 'Не истекает' : (lic.daysLeft ? daysText(lic.daysLeft) : '—')]);
        if (lic.activatedAt) rows.push(['Выдана', formatLicenseDate(lic.activatedAt)]);
      } else if (lic.state === 'no_license') {
        rows.push(['Лицензия', 'Не выдана']);
      } else if (lic.state === 'blocked') {
        rows.push(['Лицензия', 'Аккаунт заблокирован']);
      } else {
        rows.push(['Лицензия', 'Не активна']);
      }
      if (lic.hwidShort) rows.push(['Привязана к ПК', `${lic.hwidShort}…`, true]);
      if (lic.tokenExpiresAt) rows.push(['Офлайн-проверка', `до ${formatLicenseDateTime(lic.tokenExpiresAt)}`]);
    } else if (isGuest) {
      rows.push(['Доступ', lic.valid ? 'Гостевой · 3 дня' : 'Гостевой · истёк']);
      if (lic.activatedAt) rows.push(['Начало', formatLicenseDateTime(lic.activatedAt)]);
      if (lic.expiresAt) rows.push(['Срок', `до ${formatLicenseDate(lic.expiresAt)}`]);
      rows.push(['Осталось', lic.valid ? (lic.daysLeft ? daysText(lic.daysLeft) : '—') : '0 дней']);
      if (lic.hwidShort) rows.push(['Привязан к ПК', `${lic.hwidShort}…`, true]);
      if (lic.tokenExpiresAt) rows.push(['Офлайн-проверка', `до ${formatLicenseDateTime(lic.tokenExpiresAt)}`]);
    } else {
      if (lic.keyMasked) rows.push(['Ключ', lic.keyMasked, true]);
      rows.push(['Срок', lic.perpetual ? 'Бессрочно' : `до ${formatLicenseDate(lic.expiresAt)}`]);
      rows.push(['Осталось', lic.perpetual ? 'Не истекает' : (lic.daysLeft ? daysText(lic.daysLeft) : '—')]);
      if (lic.activatedAt) rows.push(['Активирован', formatLicenseDate(lic.activatedAt)]);
      if (lic.hwidShort) rows.push(['Привязан к ПК', `${lic.hwidShort}…`, true]);
      if (lic.tokenExpiresAt) rows.push(['Офлайн-проверка', `до ${formatLicenseDateTime(lic.tokenExpiresAt)}`]);
    }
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
  const forgetBtn = $('license-forget');
  forgetBtn.disabled = state.licenseBusy;
  forgetBtn.textContent = isAccount ? 'Выйти из аккаунта' : isGuest ? 'Убрать с ПК' : 'Забыть ключ';
  forgetBtn.title = isAccount
    ? 'Выйти из аккаунта на этом компьютере. Лицензия останется за аккаунтом.'
    : isGuest
      ? 'Убрать гостевой вход с этого компьютера. Пока срок не истёк, можно войти снова.'
      : 'Убрать сохранённый ключ с этого компьютера. Привязка к ПК сохранится.';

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
  $('license-form-hint').textContent = lic.hasToken
    ? 'Новый ключ заменит текущую лицензию на этом компьютере.'
    : 'Формат: SV-XXXXX-XXXXX-XXXXX-XXXXX. Ключ можно вставить целиком.';
  $('license-submit').disabled = activating;
  $('license-key').disabled = activating;

  renderLicensePanels(lic);
}

function renderLicensePanels(lic) {
  const login = state.licenseLogin;
  const waiting = login.phase === 'waiting';
  const starting = login.phase === 'starting';
  const isAccount = lic.hasToken && lic.kind === 'account';

  $('license-account-hint').textContent = isAccount
    ? `Вы вошли как ${lic.email || 'аккаунт'}. Лицензия привязана к аккаунту; чтобы сменить аккаунт, выйди из текущего.`
    : 'Зарегистрируйся или войди через Google на сайте — лицензия привяжется к аккаунту.';

  $('account-login-idle').hidden = waiting || isAccount;
  $('account-login-wait').hidden = !waiting;
  const loginBtn = $('account-login-btn');
  if (loginBtn) {
    loginBtn.disabled = starting;
    const label = $('account-login-btn-label');
    if (label) label.textContent = starting ? 'Получаем код…' : (login.error ? 'Повторить вход' : 'Войти через браузер');
  }

  const errEl = $('account-login-error');
  if (errEl) {
    errEl.textContent = login.error || '';
    errEl.hidden = !login.error || waiting;
  }

  if (waiting) {
    $('account-login-code').textContent = login.userCode || '----';
    $('account-login-status').textContent = 'Ожидаем подтверждение на сайте…';
  }

  const guestBtn = $('guest-start-btn');
  if (guestBtn) {
    const guestActive = lic.hasToken && lic.kind === 'guest' && lic.valid;
    const guestUsed = lic.hasToken && lic.kind === 'guest' && lic.state === 'trial_expired';
    const guestLocked = guestActive || guestUsed || state.guestBusy || (lic.valid && lic.kind !== 'guest');
    guestBtn.disabled = guestLocked;
    const label = $('guest-btn-label');
    if (label) {
      label.textContent = state.guestBusy
        ? 'Подключаем…'
        : guestActive
          ? 'Гостевой доступ активен'
          : guestUsed
            ? 'Гостевой доступ уже использован'
            : 'Попробовать 3 дня';
    }
  }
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

function stopAccountLoginTimer() {
  if (state.licensePollTimer) {
    clearInterval(state.licensePollTimer);
    state.licensePollTimer = 0;
  }
}

function resetAccountLogin() {
  stopAccountLoginTimer();
  state.licenseLogin = { phase: 'idle', deviceCode: '', userCode: '', url: '', error: '' };
}

async function openAccountLoginUrl() {
  const login = state.licenseLogin;
  if (!login.url) return;
  try {
    await invoke('open_url', { url: login.url });
  } catch (err) {
    toast(`Не удалось открыть браузер: ${err}`, 'err');
  }
}

async function startAccountLogin() {
  if (state.licenseLogin.phase === 'starting' || state.licenseLogin.phase === 'waiting') return;
  stopAccountLoginTimer();
  state.licenseLogin = { phase: 'starting', deviceCode: '', userCode: '', url: '', error: '' };
  renderLicense();
  try {
    const res = await invoke('account_login_start');
    state.licenseLogin = {
      phase: 'waiting',
      deviceCode: res.deviceCode || '',
      userCode: res.userCode || '',
      url: res.url || '',
      error: '',
    };
    renderLicense();
    openAccountLoginUrl();
    stopAccountLoginTimer();
    state.licensePollTimer = setInterval(pollAccountLogin, 2000);
  } catch (err) {
    state.licenseLogin = { phase: 'idle', deviceCode: '', userCode: '', url: '', error: String(err) };
    renderLicense();
    toast(String(err), 'err', 5500);
  }
}

async function pollAccountLogin() {
  const login = state.licenseLogin;
  if (login.phase !== 'waiting' || !login.deviceCode) return;
  try {
    const res = await invoke('account_login_poll', { deviceCode: login.deviceCode });
    if (state.licenseLogin.phase !== 'waiting' || state.licenseLogin.deviceCode !== login.deviceCode) return;
    if (res && res.poll === 'approved') {
      resetAccountLogin();
      delete res.poll;
      applyLicense(res);
      if (res.valid) toast(`Вход выполнен: ${res.email || 'аккаунт'}`, 'ok', 4200);
      else toast(res.message || 'Вход выполнен, но лицензия аккаунту не выдана', 'warn', 5500);
      renderLicense();
    }
  } catch (err) {
    if (state.licenseLogin.phase !== 'waiting' || state.licenseLogin.deviceCode !== login.deviceCode) return;
    resetAccountLogin();
    state.licenseLogin.error = String(err);
    renderLicense();
    toast(String(err), 'err', 5500);
  }
}

function cancelAccountLogin() {
  if (state.licenseLogin.phase !== 'starting' && state.licenseLogin.phase !== 'waiting') return;
  resetAccountLogin();
  renderLicense();
}

async function copyAccountCode() {
  const code = state.licenseLogin.userCode;
  if (!code) return;
  try {
    await navigator.clipboard.writeText(code);
    toast('Код скопирован', 'ok', 2000);
  } catch (err) {
    toast('Не удалось скопировать код — выдели его вручную', 'warn');
  }
}

async function startGuest() {
  if (state.guestBusy) return;
  const lic = state.license;
  if (lic.hasToken && lic.kind === 'guest' && lic.valid) return;
  resetAccountLogin();
  state.guestBusy = true;
  renderLicense();
  try {
    const res = await invoke('guest_start');
    applyLicense(res);
    if (res.valid) toast('Гостевой доступ на 3 дня активирован', 'ok', 4200);
    else toast(res.message || 'Гостевой доступ не активирован', kindForLicense(res), 5200);
  } catch (err) {
    toast(String(err), 'err', 5500);
  } finally {
    state.guestBusy = false;
    renderLicense();
  }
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
  const prevKind = state.license.kind;
  const hadLogin = state.licenseLogin.phase !== 'idle';
  if (hadLogin) resetAccountLogin();
  try {
    const res = await invoke('license_forget');
    applyLicense(res);
    const message = prevKind === 'account'
      ? 'Вы вышли из аккаунта на этом компьютере'
      : prevKind === 'guest'
        ? 'Гостевой вход убран с этого компьютера'
        : 'Ключ удалён с этого компьютера';
    toast(message, 'info', 3400);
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
      'Моды доступны только в сборках с загрузчиком. Создай сборку с Fabric, Forge, NeoForge или Quilt на вкладке «Играть» — или запусти Some Visuals. Здесь можно ставить ресурспаки и шейдеры.'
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
  syncModsModeUI();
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
      build: currentBuildId(),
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
      build: currentBuildId(),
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

/* ---------------- installed content ---------------- */
function installedTarget() {
  return {
    visuals: isVisuals(),
    build: currentBuildId(),
    loader: currentLoader(),
    version: currentVersion(),
    kind: state.kind,
  };
}

function installedKindWord(kind) {
  return kind === 'mod' ? 'модов' : kind === 'resourcepack' ? 'ресурспаков' : 'шейдеров';
}

function syncModsModeUI() {
  const toggle = $('installed-toggle');
  const on = state.installedMode;
  toggle.classList.toggle('active', on);
  toggle.setAttribute('aria-pressed', String(on));
  $('search').hidden = on;
  $('installed-bar').hidden = !on;
  document.querySelector('.pagination').hidden = on;
  const inst = state.installed;
  const anyBusy = inst.loading || inst.checking || inst.updatingAll
    || Boolean(inst.updatingProject) || Boolean(inst.toggling) || inst.deleting;
  const checkBtn = $('check-updates');
  const allBtn = $('update-all');
  checkBtn.disabled = anyBusy || !inst.items.some(item => !item.missing);
  allBtn.disabled = anyBusy || !inst.items.some(item => item.update && !item.missing && !item.protected);
  checkBtn.innerHTML = inst.checking
    ? '<span class="spinner spinner-sm"></span>Проверяем…'
    : `${svgIcon('i-refresh')}Проверить обновления`;
  allBtn.innerHTML = inst.updatingAll
    ? '<span class="spinner spinner-sm"></span>Обновляем…'
    : `${svgIcon('i-download')}Обновить всё`;
  $('installed-status').textContent = inst.status;
}

function refreshModsView() {
  if (state.view !== 'mods') return;
  if (state.installedMode) {
    const inst = state.installed;
    inst.items = [];
    inst.status = '';
    inst.error = '';
    loadInstalled();
  } else {
    searchMods();
  }
}

function mergeInstalledItems(items, previousItems) {
  const updates = new Map();
  for (const item of previousItems || []) {
    if (item.update && item.project) updates.set(item.project, item);
  }
  return items.map(item => {
    if (item.update || item.missing || !item.project || !updates.has(item.project)) return item;
    const prev = updates.get(item.project);
    const sameVersion = prev.version_id && item.version_id ? prev.version_id === item.version_id : true;
    return sameVersion ? { ...item, update: prev.update } : item;
  });
}

async function loadInstalled() {
  if (state.view !== 'mods' || !state.installedMode) return;
  syncModKind();
  const inst = state.installed;
  const token = ++inst.request;
  inst.loading = true;
  inst.error = '';
  if (!inst.items.length) skeletonGrid();
  syncModsModeUI();
  try {
    const result = await invoke('installed', installedTarget());
    if (token !== inst.request) return;
    const items = Array.isArray(result && result.items) ? result.items : [];
    inst.items = mergeInstalledItems(items, inst.items);
    inst.loading = false;
    renderInstalled();
  } catch (err) {
    if (token !== inst.request) return;
    inst.loading = false;
    inst.error = String(err);
    renderInstalled();
  }
  syncModsModeUI();
}

function renderInstalled() {
  const inst = state.installed;
  const box = $('results');
  if (inst.loading && !inst.items.length) {
    skeletonGrid();
    return;
  }
  box.replaceChildren();
  if (inst.error && !inst.items.length) {
    const msg = document.createElement('div');
    msg.className = 'results-message';
    msg.textContent = `Не удалось открыть список: ${inst.error}`;
    box.append(msg);
    return;
  }
  if (!inst.items.length) {
    const msg = document.createElement('div');
    msg.className = 'results-message';
    msg.textContent = `В этой сборке пока нет ${installedKindWord(state.kind)}. Переключись обратно в каталог и установи что-нибудь — файлы из папки тоже появятся здесь.`;
    box.append(msg);
    return;
  }
  inst.items.forEach((item, i) => box.append(installedCard(item, i)));
}

function installedCard(item, index) {
  const inst = state.installed;
  const card = document.createElement('article');
  card.className = 'result-card installed-card';
  if (item.missing) card.classList.add('is-missing');
  else if (!item.enabled) card.classList.add('is-disabled');
  card.style.setProperty('--i', Math.min(index, 10));

  const iconUrl = String(item.icon_url || '');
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
    const fallback = state.kind === 'mod' ? 'i-box' : state.kind === 'resourcepack' ? 'i-hud' : 'i-sky';
    icon.innerHTML = svgIcon(fallback);
  }

  const body = document.createElement('div');
  body.className = 'result-body';
  const titleRow = document.createElement('div');
  titleRow.className = 'result-title';
  const title = document.createElement('strong');
  title.textContent = item.title || item.filename || 'Без названия';
  title.title = title.textContent;
  titleRow.append(title);
  if (item.protected) {
    const pill = document.createElement('span');
    pill.className = 'pill';
    pill.textContent = 'Встроен';
    pill.title = item.protected_reason ? `Защищён: ${item.protected_reason}` : 'Защищённый файл сборки';
    titleRow.append(pill);
  } else if (item.missing) {
    const pill = document.createElement('span');
    pill.className = 'pill warn';
    pill.textContent = 'Файл отсутствует';
    titleRow.append(pill);
  } else if (!item.enabled) {
    const pill = document.createElement('span');
    pill.className = 'pill';
    pill.textContent = 'Выключен';
    titleRow.append(pill);
  }
  if (item.update && !item.missing && !item.protected) {
    const pill = document.createElement('span');
    pill.className = 'pill accent';
    pill.textContent = 'Обновление';
    if (item.update.version_number) pill.title = `Доступна версия ${item.update.version_number}`;
    titleRow.append(pill);
  }

  const desc = document.createElement('p');
  desc.className = 'result-desc';
  desc.textContent = item.description
    || (item.managed ? 'Установлено из каталога Modrinth.' : 'Файл добавлен вручную.');
  body.append(titleRow, desc);

  if (item.filename) {
    const file = document.createElement('span');
    file.className = 'installed-file';
    file.textContent = item.filename;
    file.title = item.filename;
    body.append(file);
  }

  const foot = document.createElement('div');
  foot.className = 'installed-foot';
  const version = document.createElement('span');
  version.className = 'installed-version';
  const versionBits = [];
  if (item.version_number) versionBits.push(item.version_number);
  if (item.update && item.update.version_number) versionBits.push(`→ ${item.update.version_number}`);
  version.textContent = versionBits.join(' ');
  const actions = document.createElement('div');
  actions.className = 'installed-actions';
  const locked = Boolean(inst.toggling) || inst.deleting || inst.checking || inst.updatingAll || Boolean(inst.updatingProject);

  if (item.protected) {
    // The launcher owns this file; there is nothing to toggle or remove.
  } else if (item.missing) {
    const del = document.createElement('button');
    del.type = 'button';
    del.className = 'btn small ghost danger';
    del.innerHTML = `${svgIcon('i-trash')}Убрать запись`;
    del.disabled = locked;
    del.onclick = () => openDeleteInstalledConfirm(item);
    actions.append(del);
  } else {
    const toggling = inst.toggling === item.filename;
    const toggle = document.createElement('button');
    toggle.type = 'button';
    toggle.className = 'btn small ghost';
    toggle.innerHTML = toggling ? '<span class="spinner spinner-sm"></span>' : (item.enabled ? 'Выключить' : 'Включить');
    toggle.setAttribute('aria-label', `${item.enabled ? 'Выключить' : 'Включить'} «${item.title || item.filename}»`);
    toggle.disabled = locked;
    toggle.onclick = () => toggleInstalledItem(item);
    actions.append(toggle);

    if (item.update && item.project) {
      const updating = inst.updatingProject === item.project;
      const upd = document.createElement('button');
      upd.type = 'button';
      upd.className = 'btn small';
      upd.innerHTML = updating ? '<span class="spinner spinner-sm"></span>Обновляем…' : `${svgIcon('i-download')}Обновить`;
      upd.disabled = locked;
      upd.onclick = () => updateInstalledItem(item);
      actions.append(upd);
    }

    const del = document.createElement('button');
    del.type = 'button';
    del.className = 'btn small ghost danger';
    del.innerHTML = `${svgIcon('i-trash')}Удалить`;
    del.setAttribute('aria-label', `Удалить «${item.title || item.filename}»`);
    del.disabled = locked;
    del.onclick = () => openDeleteInstalledConfirm(item);
    actions.append(del);
  }

  foot.append(version, actions);
  body.append(foot);
  card.append(icon, body);
  return card;
}

async function checkModUpdates() {
  const inst = state.installed;
  if (inst.loading || inst.checking || inst.updatingAll || inst.updatingProject || inst.toggling || inst.deleting) return;
  if (!inst.items.some(item => !item.missing)) {
    toast('В папке нет файлов для проверки', 'info', 2600);
    return;
  }
  inst.checking = true;
  inst.status = 'Проверяем обновления…';
  syncModsModeUI();
  try {
    const result = await invoke('check_mod_updates', installedTarget());
    inst.items = Array.isArray(result && result.items) ? result.items : [];
    inst.checking = false;
    const checked = Number(result && result.checked) || 0;
    const updates = Number(result && result.updates) || 0;
    inst.status = updates > 0
      ? `Найдено обновлений: ${updates} · проверено файлов: ${checked}`
      : `Обновлений нет · проверено файлов: ${checked}`;
    renderInstalled();
    syncModsModeUI();
    if (updates > 0) toast(`Доступно обновлений: ${updates}`, 'info', 3200);
  } catch (err) {
    inst.checking = false;
    inst.status = '';
    syncModsModeUI();
    toast(String(err), 'err', 6000);
  }
}

async function toggleInstalledItem(item) {
  const inst = state.installed;
  if (inst.checking || inst.updatingAll || inst.updatingProject || inst.toggling || inst.deleting) return;
  inst.toggling = item.filename;
  renderInstalled();
  syncModsModeUI();
  try {
    const result = await invoke('set_installed_enabled', {
      filename: item.filename,
      enabled: !item.enabled,
      ...installedTarget(),
    });
    inst.toggling = '';
    const toggled = Array.isArray(result && result.items) ? result.items : [];
    inst.items = mergeInstalledItems(toggled, inst.items);
    renderInstalled();
    syncModsModeUI();
    toast(item.enabled ? `«${item.title || item.filename}» выключен` : `«${item.title || item.filename}» включён`, 'ok', 2400);
  } catch (err) {
    inst.toggling = '';
    renderInstalled();
    syncModsModeUI();
    toast(String(err), 'err', 5000);
  }
}

async function updateInstalledItem(item) {
  const inst = state.installed;
  if (!item.project || inst.checking || inst.updatingAll || inst.updatingProject || inst.toggling || inst.deleting) return;
  inst.updatingProject = item.project;
  inst.status = `Обновляем «${item.title || item.filename}»…`;
  renderInstalled();
  syncModsModeUI();
  try {
    const result = await invoke('update_installed', { project: item.project, ...installedTarget() });
    inst.updatingProject = '';
    const updated = Number(result && result.updated) || 0;
    await loadInstalled();
    inst.status = updated > 1
      ? `«${item.title || item.filename}» обновлён, файлов: ${updated}`
      : `«${item.title || item.filename}» обновлён`;
    syncModsModeUI();
    toast(inst.status, 'ok', 3200);
  } catch (err) {
    inst.updatingProject = '';
    inst.status = '';
    renderInstalled();
    syncModsModeUI();
    toast(String(err), 'err', 6000);
  }
}

async function updateAllInstalled() {
  const inst = state.installed;
  if (inst.loading || inst.checking || inst.updatingAll || inst.updatingProject || inst.toggling || inst.deleting) return;
  inst.updatingAll = true;
  inst.status = 'Обновляем установленные файлы…';
  renderInstalled();
  syncModsModeUI();
  try {
    const result = await invoke('update_all_installed', installedTarget());
    const updated = Number(result && result.updated) || 0;
    const errors = Array.isArray(result && result.errors) ? result.errors : [];
    inst.updatingAll = false;
    await loadInstalled();
    inst.status = updated > 0 ? `Обновлено проектов: ${updated}` : 'Обновлений нет';
    if (errors.length) {
      inst.status += ` · с ошибкой: ${errors.length}`;
      toast(errors[0], 'warn', 6000);
    } else {
      toast(inst.status, 'ok', 3200);
    }
    syncModsModeUI();
  } catch (err) {
    inst.updatingAll = false;
    inst.status = '';
    renderInstalled();
    syncModsModeUI();
    toast(String(err), 'err', 6000);
  }
}

function openDeleteInstalledConfirm(item) {
  const inst = state.installed;
  if (inst.checking || inst.updatingAll || inst.updatingProject || inst.toggling || inst.deleting) return;
  state.confirm.kind = 'file';
  state.confirm.id = '';
  state.confirm.item = item;
  state.confirm.busy = false;
  state.confirm.returnFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  $('confirm-title').textContent = item.missing ? 'Убрать запись?' : 'Удалить файл?';
  $('confirm-sub').textContent = item.missing ? 'Файла на диске уже нет' : 'Файл будет удалён из папки сборки';
  $('confirm-text').textContent = item.missing
    ? `Запись об установке «${item.title || item.filename}» будет удалена. Если файл вернётся в папку, он появится как добавленный вручную.`
    : `Файл «${item.filename}» будет удалён из папки сборки.${item.project ? ' Запись об установке тоже удалится — при желании проект можно поставить заново из каталога.' : ''}`;
  $('confirm-error').hidden = true;
  $('confirm-error').textContent = '';
  $('confirm-ok').disabled = false;
  $('confirm-ok').textContent = item.missing ? 'Убрать запись' : 'Удалить файл';
  $('confirm-cancel').disabled = false;
  $('confirm-modal').hidden = false;
  requestAnimationFrame(() => $('confirm-cancel').focus());
}

async function confirmDeleteInstalled() {
  const inst = state.installed;
  const item = state.confirm.item;
  if (!item || state.confirm.busy) return;
  state.confirm.busy = true;
  inst.deleting = true;
  const ok = $('confirm-ok');
  const cancel = $('confirm-cancel');
  ok.disabled = true;
  cancel.disabled = true;
  ok.textContent = 'Удаляем…';
  $('confirm-error').hidden = true;
  try {
    const result = await invoke('delete_installed', {
      filename: item.filename || '',
      project: item.project || '',
      ...installedTarget(),
    });
    const deleted = Array.isArray(result && result.items) ? result.items : [];
    inst.items = mergeInstalledItems(deleted, inst.items);
    inst.deleting = false;
    $('confirm-modal').hidden = true;
    state.confirm = { kind: 'build', id: '', item: null, busy: false, returnFocus: null };
    renderInstalled();
    syncModsModeUI();
    toast(item.missing ? 'Запись убрана' : `Файл «${item.filename}» удалён`, 'info', 2800);
  } catch (err) {
    state.confirm.busy = false;
    inst.deleting = false;
    ok.disabled = false;
    cancel.disabled = false;
    ok.textContent = item.missing ? 'Убрать запись' : 'Удалить файл';
    const errEl = $('confirm-error');
    errEl.textContent = String(err);
    errEl.hidden = false;
  }
}

function confirmAction() {
  if (state.confirm.kind === 'file') confirmDeleteInstalled();
  else confirmDeleteBuild();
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
      build: currentBuildId(),
    });
    applyState(s);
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
    const args = {
      visuals: isVisuals(),
      build: currentBuildId(),
      loader: currentLoader(),
      version: currentVersion(),
    };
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
    refreshModsView();
  }
}

function bindEvents() {
  document.querySelectorAll('.nav-item').forEach(btn => {
    btn.onclick = () => switchView(btn.dataset.view);
  });
  $('side-account').onclick = () => switchView('accounts');
  $('play-account').onclick = () => switchView('accounts');
  $('dock-mods').onclick = () => switchView('mods');

  const visualsCard = document.querySelector('.profile-visuals');
  if (visualsCard) visualsCard.onclick = selectVisuals;
  $('create-build').onclick = () => openBuildModal('create');
  $('clone-build').onclick = () => openBuildModal('clone');
  $('rename-build').onclick = () => openBuildModal('rename');
  $('delete-build').onclick = openDeleteConfirm;
  $('build-cancel').onclick = () => closeBuildModal();
  $('build-dismiss').onclick = () => closeBuildModal();
  $('build-form').onsubmit = submitBuildForm;
  $('build-name').oninput = () => { $('build-error').hidden = true; };
  $('build-copy').onchange = () => { $('build-error').hidden = true; };
  $('build-version').onchange = () => {
    if (state.buildForm.submitting) return;
    loadBuildLoaders($('build-version').value);
  };
  document.querySelectorAll('#build-loader-tabs button').forEach(btn => {
    btn.onclick = () => {
      if (btn.disabled || state.buildForm.submitting) return;
      state.buildForm.loader = btn.dataset.loader || '';
      renderBuildFormLoaders();
    };
  });
  $('build-modal').onclick = event => { if (event.target === $('build-modal')) closeBuildModal(); };
  $('confirm-cancel').onclick = () => closeConfirm();
  $('confirm-ok').onclick = confirmAction;
  $('confirm-modal').onclick = event => { if (event.target === $('confirm-modal')) closeConfirm(); };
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
  $('account-login-btn').onclick = startAccountLogin;
  $('account-login-open').onclick = openAccountLoginUrl;
  $('account-login-copy').onclick = copyAccountCode;
  $('account-login-cancel').onclick = cancelAccountLogin;
  $('guest-start-btn').onclick = startGuest;

  $('offline-form').onsubmit = submitOffline;
  $('ms-login').onclick = startMicrosoft;
  $('ms-cancel').onclick = closeMsModal;
  $('ms-open').onclick = openMsLink;
  $('ms-copy').onclick = copyMsCode;
  $('modal').onclick = event => { if (event.target === $('modal')) closeMsModal(); };
  document.addEventListener('keydown', event => {
    if (event.key !== 'Escape') return;
    if (!$('confirm-modal').hidden) closeConfirm();
    else if (!$('build-modal').hidden) closeBuildModal();
    else if (!$('modal').hidden) closeMsModal();
  });

  document.querySelectorAll('#kind-tabs button').forEach(btn => {
    btn.onclick = () => {
      if (btn.disabled) return;
      state.kind = btn.dataset.kind;
      state.page = 0;
      syncModKind();
      refreshModsView();
    };
  });
  $('installed-toggle').onclick = () => {
    state.installedMode = !state.installedMode;
    state.page = 0;
    if (state.installedMode) {
      const inst = state.installed;
      inst.items = [];
      inst.status = '';
      inst.error = '';
    }
    syncModKind();
    refreshModsView();
  };
  $('check-updates').onclick = checkModUpdates;
  $('update-all').onclick = updateAllInstalled;
  $('search').onsubmit = event => {
    event.preventDefault();
    state.page = 0;
    refreshModsView();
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
  if (!$('build-modal').hidden && state.buildForm.mode === 'create') {
    const selected = fillBuildVersions(state.buildForm.version || $('build-version').value);
    if (selected !== state.buildForm.version) await loadBuildLoaders(selected);
  }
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
