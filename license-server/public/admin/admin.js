'use strict';

const $ = (id) => document.getElementById(id);
const TOKEN_KEY = 'sv_admin_token';
const SVG_NS = 'http://www.w3.org/2000/svg';

const app = {
  token: sessionStorage.getItem(TOKEN_KEY) || '',
  tab: 'accounts',
  accounts: [],
  accountStats: { total: 0, licensed: 0, none: 0, expired: 0, blocked: 0 },
  guests: 0,
  accountSearch: '',
  accountFilter: 'all',
  licenses: [],
  stats: { total: 0, active: 0, unused: 0, expired: 0, revoked: 0 },
  filter: 'all',
  search: '',
};

const STATE_LABEL = {
  active: 'Активен',
  unused: 'Не активирован',
  expired: 'Истёк',
  revoked: 'Отозван',
};

const ACCOUNT_LICENSE_LABEL = {
  active: 'Лицензия активна',
  expired: 'Лицензия истекла',
  none: 'Без лицензии',
};

const PROVIDER_LABEL = {
  google: 'Google',
  email: 'Email и пароль',
  google_email: 'Google + пароль',
};

const fmtDate = new Intl.DateTimeFormat('ru-RU', {
  day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit',
});

function fmt(iso) {
  if (!iso) return '—';
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? '—' : fmtDate.format(d);
}

function plural(n, one, few, many) {
  const m10 = n % 10, m100 = n % 100;
  if (m10 === 1 && m100 !== 11) return one;
  if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return few;
  return many;
}

function termText(lic) {
  if (lic.durationDays == null) return 'Навсегда';
  const d = Number(lic.durationDays);
  return `${d} ${plural(d, 'день', 'дня', 'дней')}`;
}

function expiryText(lic) {
  if (lic.durationDays == null) return 'Бессрочно';
  if (!lic.expiresAt) return 'Срок начнётся после активации';
  const left = Math.ceil((new Date(lic.expiresAt).getTime() - Date.now()) / 86400000);
  if (left <= 0) return `Истёк ${fmt(lic.expiresAt)}`;
  return `До ${fmt(lic.expiresAt)} · осталось ${left} ${plural(left, 'день', 'дня', 'дней')}`;
}

let toastTimer = 0;
function toast(message, kind = 'info') {
  const el = $('toast');
  el.textContent = message;
  el.className = `toast ${kind === 'err' ? 'err' : ''}`;
  el.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { el.hidden = true; }, 3800);
}

function iconCopy() {
  const svg = document.createElementNS(SVG_NS, 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('fill', 'none');
  svg.setAttribute('stroke', 'currentColor');
  svg.setAttribute('stroke-width', '1.8');
  svg.setAttribute('stroke-linecap', 'round');
  svg.setAttribute('stroke-linejoin', 'round');
  const p1 = document.createElementNS(SVG_NS, 'rect');
  p1.setAttribute('x', '8.5'); p1.setAttribute('y', '8.5'); p1.setAttribute('width', '11'); p1.setAttribute('height', '11'); p1.setAttribute('rx', '2.2');
  const p2 = document.createElementNS(SVG_NS, 'path');
  p2.setAttribute('d', 'M15.5 8.5V6.7a2 2 0 0 0-2-2H6.7a2 2 0 0 0-2 2v6.8a2 2 0 0 0 2 2h1.8');
  svg.append(p1, p2);
  return svg;
}

async function copyText(text, okMessage = 'Скопировано') {
  try {
    await navigator.clipboard.writeText(text);
    toast(okMessage);
  } catch {
    const ta = document.createElement('textarea');
    ta.value = text;
    ta.style.position = 'fixed';
    ta.style.opacity = '0';
    document.body.append(ta);
    ta.select();
    try { document.execCommand('copy'); toast(okMessage); } catch { toast('Не удалось скопировать', 'err'); }
    ta.remove();
  }
}

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (options.body !== undefined) headers['content-type'] = 'application/json';
  if (app.token) headers.authorization = `Bearer ${app.token}`;
  let res;
  try {
    res = await fetch(path, {
      method: options.method || 'GET',
      headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
    });
  } catch {
    throw new Error('Нет связи с сервером. Проверь интернет.');
  }
  let data = null;
  try { data = await res.json(); } catch { /* ignore */ }
  if (!res.ok || !data || data.ok === false) {
    const err = new Error((data && data.message) || 'Ошибка сервера');
    err.code = data && data.error;
    err.status = res.status;
    throw err;
  }
  return data;
}

/* ---------------- auth ---------------- */

function showLogin(message = '') {
  $('login-view').hidden = false;
  $('dash-view').hidden = true;
  $('top-actions').hidden = true;
  const err = $('login-error');
  err.hidden = !message;
  err.textContent = message;
  $('login-password').value = '';
  setTimeout(() => $('login-password').focus(), 30);
}

function showDash() {
  $('login-view').hidden = true;
  $('dash-view').hidden = false;
  $('top-actions').hidden = false;
  switchTab(app.tab);
}

function logout(message = '') {
  app.token = '';
  app.licenses = [];
  app.accounts = [];
  sessionStorage.removeItem(TOKEN_KEY);
  showLogin(message);
}

$('login-form').addEventListener('submit', async (event) => {
  event.preventDefault();
  const btn = $('login-btn');
  const password = $('login-password').value;
  if (!password) return;
  btn.disabled = true;
  $('login-error').hidden = true;
  try {
    const res = await api('/api/admin/login', { method: 'POST', body: { password } });
    app.token = res.token;
    sessionStorage.setItem(TOKEN_KEY, res.token);
    showDash();
    await loadAll();
  } catch (err) {
    const box = $('login-error');
    box.hidden = false;
    box.textContent = err.message || 'Не удалось войти.';
  } finally {
    btn.disabled = false;
  }
});

$('logout').addEventListener('click', () => logout());
$('refresh').addEventListener('click', () => loadAll(true));

/* ---------------- tabs ---------------- */

function switchTab(tab) {
  app.tab = tab === 'keys' ? 'keys' : 'accounts';
  for (const name of ['accounts', 'keys']) {
    const active = app.tab === name;
    $(`tab-${name}`).hidden = !active;
    const btn = $(`tab-btn-${name}`);
    btn.classList.toggle('active', active);
    btn.setAttribute('aria-selected', active ? 'true' : 'false');
  }
}

for (const name of ['accounts', 'keys']) {
  $(`tab-btn-${name}`).addEventListener('click', () => {
    switchTab(name);
    if (app.token) loadTab(name);
  });
}

/* ---------------- data ---------------- */

async function loadAll(manual = false) {
  const results = await Promise.all([loadAccounts(false), loadLicenses(false)]);
  if (manual) {
    if (results.some((ok) => ok)) toast('Данные обновлены');
  }
}

async function loadTab(name) {
  if (name === 'keys') await loadLicenses(false);
  else await loadAccounts(false);
}

async function loadAccounts(manual = false) {
  try {
    const res = await api('/api/admin/accounts');
    app.accounts = res.accounts || [];
    app.accountStats = res.stats || app.accountStats;
    app.guests = Number(res.guests) || 0;
    renderAccountStats();
    renderAccounts();
    if (manual) toast('Список аккаунтов обновлён');
    return true;
  } catch (err) {
    if (err.status === 401) {
      logout('Сессия истекла. Войди заново.');
      return false;
    }
    toast(err.message || 'Не удалось загрузить аккаунты', 'err');
    return false;
  }
}

async function loadLicenses(manual = false) {
  try {
    const res = await api('/api/admin/licenses');
    app.licenses = res.licenses || [];
    app.stats = res.stats || app.stats;
    renderStats();
    renderList();
    if (manual) toast('Список ключей обновлён');
    return true;
  } catch (err) {
    if (err.status === 401) {
      logout('Сессия истекла. Войди заново.');
      return false;
    }
    toast(err.message || 'Не удалось загрузить ключи', 'err');
    return false;
  }
}

/* ---------------- accounts rendering ---------------- */

function renderAccountStats() {
  const s = app.accountStats;
  const items = [
    ['Всего аккаунтов', s.total, ''],
    ['С лицензией', s.licensed, 'ok'],
    ['Без лицензии', s.none, 'warn'],
    ['Истекла', s.expired, 'warn'],
    ['Заблокировано', s.blocked, 'err'],
    ['Гостей за всё время', app.guests, ''],
  ];
  const box = $('account-stats');
  box.replaceChildren();
  for (const [label, value, tone] of items) {
    const el = document.createElement('div');
    el.className = `stat ${tone}`;
    const span = document.createElement('span');
    span.textContent = label;
    const strong = document.createElement('strong');
    strong.textContent = String(value ?? 0);
    el.append(span, strong);
    box.append(el);
  }
}

function accountMatches(acc) {
  const f = app.accountFilter;
  if (f === 'licensed' && !acc.license.active) return false;
  if (f === 'none' && acc.license.state !== 'none') return false;
  if (f === 'expired' && acc.license.state !== 'expired') return false;
  if (f === 'blocked' && !acc.blocked) return false;
  const q = app.accountSearch.trim().toLowerCase();
  if (!q) return true;
  return String(acc.email || '').toLowerCase().includes(q) || String(acc.name || '').toLowerCase().includes(q);
}

function accountAction(label, className, onClick) {
  const btn = document.createElement('button');
  btn.type = 'button';
  btn.className = `btn small ${className}`;
  btn.textContent = label;
  btn.addEventListener('click', onClick);
  return btn;
}

function termSelect() {
  const select = document.createElement('select');
  select.className = 'term-select';
  select.setAttribute('aria-label', 'Срок лицензии');
  const options = [
    ['1', '1 день'],
    ['7', '7 дней'],
    ['30', '30 дней'],
    ['90', '90 дней'],
    ['180', '180 дней'],
    ['365', '365 дней'],
    ['0', 'Навсегда'],
  ];
  for (const [value, label] of options) {
    const opt = document.createElement('option');
    opt.value = value;
    opt.textContent = label;
    if (value === '30') opt.selected = true;
    select.append(opt);
  }
  return select;
}

function termDays(value) {
  return value === '0' ? null : Number(value);
}

function renderAccounts() {
  const box = $('accounts-list');
  box.replaceChildren();
  const visible = app.accounts.filter(accountMatches);
  if (!visible.length) {
    const empty = document.createElement('div');
    empty.className = 'empty';
    empty.textContent = app.accounts.length
      ? 'По этому запросу аккаунтов нет.'
      : 'Аккаунтов пока нет. Как только кто-то зарегистрируется на сайте скачки, он появится здесь.';
    box.append(empty);
    return;
  }

  for (const acc of visible) {
    const row = document.createElement('div');
    row.className = 'acc' + (acc.blocked ? ' blocked' : '');

    // account
    const main = document.createElement('div');
    main.className = 'acc-main';
    const avatar = document.createElement('span');
    avatar.className = 'acc-avatar';
    if (acc.picture) {
      const img = document.createElement('img');
      img.src = acc.picture;
      img.alt = '';
      img.referrerPolicy = 'no-referrer';
      img.loading = 'lazy';
      avatar.append(img);
    } else {
      avatar.textContent = String(acc.name || acc.email || '?').trim().slice(0, 1).toUpperCase();
    }
    const info = document.createElement('div');
    info.className = 'acc-info';
    const name = document.createElement('strong');
    name.textContent = acc.name || 'Без имени';
    const email = document.createElement('span');
    email.className = 'acc-email';
    email.textContent = acc.email;
    const meta = document.createElement('small');
    meta.textContent = `${PROVIDER_LABEL[acc.provider] || acc.provider} · создан ${fmt(acc.createdAt)}` +
      (acc.lastLoginAt ? ` · вход ${fmt(acc.lastLoginAt)}` : '');
    info.append(name, email, meta);
    main.append(avatar, info);

    // status
    const statusCol = document.createElement('div');
    statusCol.className = 'lic-col';
    const pill = document.createElement('span');
    pill.className = `pill ${acc.license.state}`;
    pill.textContent = ACCOUNT_LICENSE_LABEL[acc.license.state] || acc.license.state;
    statusCol.append(pill);
    if (acc.blocked) {
      const blocked = document.createElement('span');
      blocked.className = 'pill blocked';
      blocked.textContent = 'Заблокирован';
      statusCol.append(blocked);
    }

    // license
    const licCol = document.createElement('div');
    licCol.className = 'lic-col';
    const lic = acc.license;
    if (lic.active) {
      const mainLine = document.createElement('span');
      mainLine.textContent = lic.perpetual ? 'Бессрочно' : `До ${fmt(lic.expiresAt)}`;
      licCol.append(mainLine);
      if (!lic.perpetual && lic.daysLeft != null) {
        const left = document.createElement('small');
        left.textContent = `Осталось ${lic.daysLeft} ${plural(lic.daysLeft, 'день', 'дня', 'дней')}`;
        licCol.append(left);
      }
      if (lic.grantedAt) {
        const granted = document.createElement('small');
        granted.textContent = `Выдана ${fmt(lic.grantedAt)}`;
        licCol.append(granted);
      }
    } else if (lic.state === 'expired') {
      const expired = document.createElement('span');
      expired.textContent = `Истекла ${fmt(lic.expiresAt)}`;
      licCol.append(expired);
    } else {
      const none = document.createElement('span');
      none.className = 'muted';
      none.textContent = 'Лицензия не выдана';
      licCol.append(none);
    }
    if (lic.note) {
      const note = document.createElement('small');
      note.textContent = lic.note;
      licCol.append(note);
    }

    // actions
    const actions = document.createElement('div');
    actions.className = 'acc-actions';
    const select = termSelect();
    const grantBtn = accountAction('Выдать', '', async () => {
      const days = termDays(select.value);
      const label = days == null ? 'бессрочную лицензию' : `лицензию на ${days} ${plural(days, 'день', 'дня', 'дней')}`;
      await runAccountAction(
        `/api/admin/accounts/${acc.id}/grant`,
        { days, note: lic.note || '' },
        `Выдана ${label}: ${acc.email}`
      );
    });
    actions.append(select, grantBtn);
    actions.append(accountAction('+30 дней', '', async () => {
      await runAccountAction(`/api/admin/accounts/${acc.id}/grant`, { days: 30, note: lic.note || '' }, `Лицензия продлена на 30 дней: ${acc.email}`);
    }));
    if (acc.license.state !== 'none') {
      actions.append(accountAction('Забрать', 'danger', async () => {
        if (!confirm(`Забрать лицензию у ${acc.email}? Лаунчер перестанет пускать в игру при следующей проверке.`)) return;
        await runAccountAction(`/api/admin/accounts/${acc.id}/revoke`, {}, `Лицензия отозвана: ${acc.email}`);
      }));
    }
    actions.append(accountAction(acc.blocked ? 'Разблокировать' : 'Заблокировать', 'ghost', async () => {
      if (!acc.blocked && !confirm(`Заблокировать аккаунт ${acc.email}? Вход в лаунчер и на сайт станет недоступен.`)) return;
      await runAccountAction(
        `/api/admin/accounts/${acc.id}/block`,
        { blocked: !acc.blocked },
        acc.blocked ? `Аккаунт разблокирован: ${acc.email}` : `Аккаунт заблокирован: ${acc.email}`
      );
    }));
    actions.append(accountAction('Удалить', 'ghost', async () => {
      if (!confirm(`Удалить аккаунт ${acc.email} навсегда? Это действие нельзя отменить.`)) return;
      try {
        await api(`/api/admin/accounts/${acc.id}`, { method: 'DELETE' });
        toast(`Аккаунт удалён: ${acc.email}`);
        await loadAccounts();
      } catch (err) {
        if (err.status === 401) return logout('Сессия истекла. Войди заново.');
        toast(err.message || 'Не удалось удалить аккаунт', 'err');
      }
    }));

    row.append(main, statusCol, licCol, actions);
    box.append(row);
  }
}

async function runAccountAction(path, body, okMessage) {
  try {
    await api(path, { method: 'POST', body });
    toast(okMessage);
    await loadAccounts();
  } catch (err) {
    if (err.status === 401) return logout('Сессия истекла. Войди заново.');
    toast(err.message || 'Не удалось выполнить действие', 'err');
  }
}

$('grant-all-form').addEventListener('submit', async (event) => {
  event.preventDefault();
  const btn = $('grant-all-btn');
  const days = termDays($('grant-all-term').value);
  const label = days == null ? 'бессрочную лицензию' : `лицензию на ${days} ${plural(days, 'день', 'дня', 'дней')}`;
  if (!confirm(`Выдать ${label} всем аккаунтам без активной лицензии?`)) return;
  btn.disabled = true;
  try {
    const res = await api('/api/admin/accounts/grant-all', {
      method: 'POST',
      body: { days, note: $('grant-all-note').value },
    });
    $('grant-all-note').value = '';
    toast(res.updated ? `Лицензия выдана аккаунтам: ${res.updated}` : 'Аккаунтов без лицензии нет');
    await loadAccounts();
  } catch (err) {
    if (err.status === 401) return logout('Сессия истекла. Войди заново.');
    toast(err.message || 'Не удалось выдать лицензии', 'err');
  } finally {
    btn.disabled = false;
  }
});

$('account-search').addEventListener('input', () => { app.accountSearch = $('account-search').value; renderAccounts(); });
$('account-filter').addEventListener('change', () => { app.accountFilter = $('account-filter').value; renderAccounts(); });

/* ---------------- licenses (legacy keys) ---------------- */

async function createLicenses(event) {
  event.preventDefault();
  const btn = $('create-btn');
  const term = $('term').value;
  let durationDays;
  if (term === '0') durationDays = null;
  else if (term === 'custom') durationDays = Number($('custom-days').value);
  else durationDays = Number(term);
  if (durationDays !== null && (!Number.isInteger(durationDays) || durationDays < 1 || durationDays > 3650)) {
    toast('Укажи срок от 1 до 3650 дней', 'err');
    return;
  }
  const count = Number($('count').value);
  if (!Number.isInteger(count) || count < 1 || count > 50) {
    toast('Количество ключей — от 1 до 50', 'err');
    return;
  }
  btn.disabled = true;
  try {
    const res = await api('/api/admin/licenses', {
      method: 'POST',
      body: { durationDays, note: $('note').value, count },
    });
    showCreated(res.licenses || []);
    $('note').value = '';
    $('count').value = '1';
    await loadLicenses();
    toast(res.licenses.length > 1 ? `Создано ключей: ${res.licenses.length}` : 'Ключ создан');
  } catch (err) {
    if (err.status === 401) return logout('Сессия истекла. Войди заново.');
    toast(err.message || 'Не удалось создать ключ', 'err');
  } finally {
    btn.disabled = false;
  }
}

function showCreated(licenses) {
  const box = $('created');
  box.replaceChildren();
  if (!licenses.length) { box.hidden = true; return; }
  box.hidden = false;

  const head = document.createElement('div');
  head.className = 'created-head';
  const title = document.createElement('strong');
  title.textContent = licenses.length > 1 ? `Созданные ключи (${licenses.length})` : 'Ключ создан';
  const copyAll = document.createElement('button');
  copyAll.type = 'button';
  copyAll.className = 'btn small ghost';
  copyAll.textContent = 'Копировать все';
  copyAll.addEventListener('click', () => copyText(licenses.map((l) => l.key).join('\n'), 'Ключи скопированы'));
  head.append(title, copyAll);
  box.append(head);

  for (const lic of licenses) {
    const row = document.createElement('div');
    row.className = 'created-row';
    const code = document.createElement('code');
    code.textContent = lic.key;
    const copy = document.createElement('button');
    copy.type = 'button';
    copy.className = 'icon-btn';
    copy.title = 'Копировать ключ';
    copy.setAttribute('aria-label', 'Копировать ключ');
    copy.append(iconCopy());
    copy.addEventListener('click', () => copyText(lic.key, 'Ключ скопирован'));
    row.append(code, copy);
    box.append(row);
  }
}

/* ---------------- licenses rendering ---------------- */

function renderStats() {
  const s = app.stats;
  const items = [
    ['Всего', s.total, ''],
    ['Активные', s.active, 'ok'],
    ['Не активированы', s.unused, ''],
    ['Истёкшие', s.expired, 'warn'],
    ['Отозванные', s.revoked, 'err'],
  ];
  const box = $('stats');
  box.replaceChildren();
  for (const [label, value, tone] of items) {
    const el = document.createElement('div');
    el.className = `stat ${tone}`;
    const span = document.createElement('span');
    span.textContent = label;
    const strong = document.createElement('strong');
    strong.textContent = String(value ?? 0);
    el.append(span, strong);
    box.append(el);
  }
}

function matches(lic) {
  if (app.filter !== 'all' && lic.state !== app.filter) return false;
  const q = app.search.trim().toLowerCase();
  if (!q) return true;
  return String(lic.key || '').toLowerCase().includes(q) || String(lic.note || '').toLowerCase().includes(q);
}

function makeCol(label, value) {
  const col = document.createElement('div');
  col.className = 'lic-col';
  const small = document.createElement('small');
  small.textContent = label;
  const span = document.createElement('span');
  span.textContent = value;
  col.append(small, span);
  return col;
}

function actionButton(label, className, onClick) {
  const btn = document.createElement('button');
  btn.type = 'button';
  btn.className = `btn small ${className}`;
  btn.textContent = label;
  btn.addEventListener('click', onClick);
  return btn;
}

function renderList() {
  const box = $('list');
  box.replaceChildren();
  const visible = app.licenses.filter(matches);
  if (!visible.length) {
    const empty = document.createElement('div');
    empty.className = 'empty';
    empty.textContent = app.licenses.length
      ? 'По этому запросу ключей нет.'
      : 'Ключей пока нет. Сгенерируй первый ключ выше.';
    box.append(empty);
    return;
  }

  for (const lic of visible) {
    const row = document.createElement('div');
    row.className = `lic ${lic.state}`;

    // key + note
    const keyCol = document.createElement('div');
    keyCol.className = 'lic-col';
    const keyLine = document.createElement('div');
    keyLine.className = 'key-line';
    const code = document.createElement('code');
    code.className = 'key-code';
    code.textContent = lic.key;
    const copy = document.createElement('button');
    copy.type = 'button';
    copy.className = 'icon-btn';
    copy.title = 'Копировать ключ';
    copy.setAttribute('aria-label', 'Копировать ключ');
    copy.append(iconCopy());
    copy.addEventListener('click', () => copyText(lic.key, 'Ключ скопирован'));
    keyLine.append(code, copy);
    keyCol.append(keyLine);
    if (lic.note) {
      const note = document.createElement('span');
      note.className = 'note';
      note.textContent = lic.note;
      keyCol.append(note);
    }
    // status
    const statusCol = document.createElement('div');
    statusCol.className = 'lic-col';
    const pill = document.createElement('span');
    pill.className = `pill ${lic.state}`;
    pill.textContent = STATE_LABEL[lic.state] || lic.state;
    statusCol.append(pill);

    // term
    const termCol = makeCol('Срок', termText(lic));
    const expiry = document.createElement('small');
    expiry.textContent = expiryText(lic);
    termCol.append(expiry);

    // binding
    const bindCol = document.createElement('div');
    bindCol.className = 'lic-col';
    const bindLabel = document.createElement('small');
    bindLabel.textContent = 'Привязка';
    const bindValue = document.createElement('span');
    bindValue.textContent = lic.boundHwidShort ? `ПК ${lic.boundHwidShort}…` : 'Не привязан';
    bindCol.append(bindLabel, bindValue);
    if (lic.activatedAt) {
      const activated = document.createElement('small');
      activated.textContent = `Активирован ${fmt(lic.activatedAt)}`;
      bindCol.append(activated);
    }
    if (lic.lastSeenAt) {
      const seen = document.createElement('small');
      seen.textContent = `Последний вход ${fmt(lic.lastSeenAt)}`;
      bindCol.append(seen);
    }
    const createdSmall = document.createElement('small');
    createdSmall.textContent = `Создан ${fmt(lic.createdAt)}`;
    keyCol.append(createdSmall);

    // actions
    const actions = document.createElement('div');
    actions.className = 'lic-actions';
    if (lic.boundHwid) {
      actions.append(actionButton('Сбросить привязку', '', async () => {
        if (!confirm('Сбросить привязку к компьютеру? Текущая активация перестанет работать, ключ останется — его можно будет снова ввести, в том числе на этом же ПК. Срок действия сохранится.')) return;
        await runAction(`/api/admin/licenses/${lic.id}/reset`, {}, 'Привязка сброшена');
      }));
    }
    if (lic.durationDays != null) {
      actions.append(actionButton('+30 дней', '', async () => {
        await runAction(`/api/admin/licenses/${lic.id}/extend`, { days: 30 }, 'Срок продлён на 30 дней');
      }));
    }
    if (lic.revoked) {
      actions.append(actionButton('Вернуть', 'ok', async () => {
        await runAction(`/api/admin/licenses/${lic.id}/revoke`, { revoked: false }, 'Ключ восстановлен');
      }));
    } else {
      actions.append(actionButton('Отозвать', 'danger', async () => {
        if (!confirm('Отозвать ключ? Лаунчер перестанет пускать в игру с этим ключом при следующей проверке.')) return;
        await runAction(`/api/admin/licenses/${lic.id}/revoke`, { revoked: true }, 'Ключ отозван');
      }));
    }
    if (!lic.boundHwid) {
      actions.append(actionButton('Удалить', 'ghost', async () => {
        if (!confirm('Удалить неиспользованный ключ навсегда? Это действие нельзя отменить.')) return;
        try {
          await api(`/api/admin/licenses/${lic.id}`, { method: 'DELETE' });
          toast('Ключ удалён');
          await loadLicenses();
        } catch (err) {
          if (err.status === 401) return logout('Сессия истекла. Войди заново.');
          toast(err.message || 'Не удалось удалить ключ', 'err');
        }
      }));
    }

    row.append(keyCol, statusCol, termCol, bindCol, actions);
    box.append(row);
  }
}

async function runAction(path, body, okMessage) {
  try {
    await api(path, { method: 'POST', body });
    toast(okMessage);
    await loadLicenses();
  } catch (err) {
    if (err.status === 401) return logout('Сессия истекла. Войди заново.');
    toast(err.message || 'Не удалось выполнить действие', 'err');
  }
}

/* ---------------- events / init ---------------- */

$('term').addEventListener('change', () => {
  const custom = $('term').value === 'custom';
  $('custom-field').hidden = !custom;
  if (custom) $('custom-days').focus();
});
$('create-form').addEventListener('submit', createLicenses);
$('search').addEventListener('input', () => { app.search = $('search').value; renderList(); });
$('filter').addEventListener('change', () => { app.filter = $('filter').value; renderList(); });

(async function init() {
  if (!app.token) { showLogin(); return; }
  showDash();
  await loadAll();
})();
