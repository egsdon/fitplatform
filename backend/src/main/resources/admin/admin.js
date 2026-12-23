'use strict';
// Sign-in lives in this page's memory only: closing or reloading it signs out.
const api = '/api/v1';
let tokens = null;
let refreshing = null;
const $ = id => document.getElementById(id);

// Everything from the server goes in as text, never as HTML.
function el(tag, props = {}, ...children) {
  const e = Object.assign(document.createElement(tag), props);
  e.append(...children.filter(c => c !== null && c !== undefined));
  return e;
}

async function send(method, path, body, token) {
  const headers = { Accept: 'application/json' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (token) headers.Authorization = `Bearer ${token}`;
  return fetch(api + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
}

async function refresh() {
  // One at a time: a refresh token works once.
  refreshing ??= (async () => {
    const res = await send('POST', '/auth/refresh', { refreshToken: tokens.refreshToken });
    if (!res.ok) { signOut(); throw new Error('Sign in again'); }
    tokens = await res.json();
  })().finally(() => { refreshing = null; });
  return refreshing;
}

async function call(method, path, body) {
  let res = await send(method, path, body, tokens.accessToken);
  if (res.status === 401) { await refresh(); res = await send(method, path, body, tokens.accessToken); }
  if (res.ok) return res.status === 204 ? null : res.json();
  const problem = await res.json().catch(() => ({}));
  throw new Error(problem.fieldErrors?.[0]?.message || problem.detail || problem.title || 'That didn\'t work');
}

function signOut() {
  if (tokens) send('POST', '/auth/logout', { refreshToken: tokens.refreshToken }, tokens.accessToken).catch(() => {});
  tokens = null;
  $('panel').hidden = true;
  $('signin').hidden = false;
  for (const id of ['online', 'message', 'counts', 'charts', 'used', 'sources', 'switches', 'people-list', 'person', 'crews-list', 'reports-list', 'server', 'log-list']) $(id).replaceChildren();
}

async function run(work) {
  $('error').textContent = '';
  try { await work(); } catch (e) { $('error').textContent = e.message; }
}

// {email: true} asks to type it, {days: true} for how long, {danger: true} for what can't be undone.
function ask(title, text, yes, { email = false, days = false, danger = false } = {}) {
  $('ask-title').textContent = title;
  $('ask-text').textContent = text;
  $('ask-yes').textContent = yes;
  $('ask-yes').className = danger ? 'danger' : 'main';
  $('ask-label').hidden = !email;
  $('ask-days').hidden = !days;
  $('ask-input').value = '';
  $('ask').returnValue = 'no';
  $('ask').showModal();
  const answer = () => ({ ...(email && { confirm: $('ask-input').value }), ...(days && { days: Number($('ask-length').value) }) });
  return new Promise(done => $('ask').addEventListener('close', () => done($('ask').returnValue === 'yes' ? answer() : null), { once: true }));
}

const day = iso => new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
const time = iso => new Date(iso).toLocaleString('en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
const number = n => n.toLocaleString('en-GB');
const some = (n, one, many) => `${number(n)} ${n === 1 ? one : many}`;
const size = mb => mb >= 1024 ? `${(mb / 1024).toFixed(1)} GB` : `${number(mb)} MB`;
const muted = text => el('div', { className: 'muted', textContent: text });
const row = (left, right) => el('div', { className: 'row' }, typeof left === 'string' ? el('div', { textContent: left }) : left, typeof right === 'string' ? el('div', { className: 'value', textContent: right }) : right);
const empty = (list, none) => list.length ? list : [muted(none)];
const tiles = counts => counts.map(([n, what]) => el('div', {}, el('b', { textContent: typeof n === 'number' ? number(n) : n }), el('span', { textContent: what })));

function chips(box, choices, chosen, pick) {
  $(box).replaceChildren(...choices.map(([value, label]) => {
    const b = el('button', { textContent: label, onclick: () => run(() => pick(value)) });
    b.setAttribute('aria-pressed', value === chosen);
    return b;
  }));
}

const SWITCHES = {
  OPEN_SIGN_UP: ['Open sign-up', 'Anyone can make an account'],
  ALL_INVITE: ['Everyone can invite', 'Off: only the owner\'s codes let someone new in'],
  COMMENTS: ['Comments', 'Friends can write under runs'],
  PLUS_REQUIRED: ['Plus costs money', 'Off: everyone has every feature'],
};
const CANT = {
  OPEN_SIGN_UP: on => on ? 'The server has no list of emails, so anyone can' : 'Needs a mail account on the server',
  ALL_INVITE: () => 'Sign-up is open, so nobody needs a code',
};
const DID = {
  SHUT_OUT: 'Closed the account of', LET_IN: 'Opened the account of', SIGN_OUT: 'Signed out', GIVE_PLUS: 'Gave Plus to', TAKE_PLUS: 'Took Plus from',
  CLEAR_NAME: 'Cleared the name of', MAKE_ADMIN: 'Made admin', TAKE_ADMIN: 'No longer admin', DELETE: 'Deleted an account',
  REPORT_KEEP: 'Report: nothing wrong with', REPORT_REMOVE: 'Report: removed what was reported of', REPORT_REMOVE_AND_SHUT_OUT: 'Report: removed it and closed the account of',
  TURNED_ON: 'Turned on', TURNED_OFF: 'Turned off', EXPORTED: 'Saved the list of people as a file',
  CREW_CLEAR_NAME: 'Cleared the crew name', CREW_CLOSE: 'Closed the crew',
  MESSAGE: 'Told everyone', MESSAGE_END: 'Took the message down',
};
const USED = {
  PLAN: 'Training plan', FRIENDS: 'Friends', CREW: 'Crew', SHARES_RUNS: 'Show friends their runs', TOWN: 'Town ranking',
  GARMIN: 'Garmin', INTERVALS: 'intervals.icu', ANDROID_PUSH: 'Android with pushes', IPHONE_PUSH: 'iPhone with pushes',
};
const PARTS = { MAIL: 'Email', ANDROID_PUSH: 'Pushes to Android', IPHONE_PUSH: 'Pushes to iPhone', GARMIN: 'Garmin', OWN_MAP: 'Own map' };

// Overview

let days = 30;

function showOverview(o) {
  $('counts').replaceChildren(...tiles([
    [o.accounts, 'accounts'], [o.newThisWeek, 'new this week'], [o.today, 'here today'], [o.activeThisWeek, 'here this week'],
    [o.activities, 'activities'], [o.plusPaid, 'have Plus from a store'], [o.plusGiven, 'have Plus as a gift'], [o.shutOut, 'closed accounts'],
  ]));
  $('switches').replaceChildren(...o.switches.map(s => {
    const [title, text] = SWITCHES[s.name];
    const button = el('button', { textContent: s.on ? 'On' : 'Off', disabled: !s.works, onclick: () => run(async () => {
      if (!await ask(title, s.on ? 'Turn it off?' : 'Turn it on?', s.on ? 'Turn off' : 'Turn on')) return;
      showOverview(await call('PUT', '/admin/switches', { name: s.name, on: !s.on }));
    }) });
    button.setAttribute('aria-label', `${title}: ${s.on ? 'on' : 'off'}`);
    if (s.on) button.className = 'tag';
    return row(el('div', {}, el('div', { textContent: title }), muted(s.works ? text : CANT[s.name](s.on))), button);
  }));
  showMessage(o.message);
  $('open-reports').hidden = o.openReports === 0;
  $('open-reports').textContent = o.openReports;
}

// What everyone sees on Home.
function showMessage(m) {
  const text = el('textarea', { id: 'message-text', maxLength: 160, rows: 2, placeholder: 'One short sentence' });
  text.setAttribute('aria-label', 'Message for everyone');
  const length = el('select', {}, ...[[1, 'For a day'], [3, 'For 3 days'], [7, 'For a week'], [30, 'For a month']].map(([v, t]) => el('option', { value: v, textContent: t, selected: v === 7 })));
  length.setAttribute('aria-label', 'For how long');
  const send = el('button', { textContent: 'Show it', className: 'main', onclick: () => run(async () => {
    if (!text.value.trim() || !await ask('Show this to everyone?', text.value.trim(), 'Show it')) return;
    showOverview(await call('PUT', '/admin/message', { text: text.value, days: Number(length.value) }));
  }) });
  const down = m && el('button', { textContent: 'Take it down', onclick: () => run(async () => showOverview(await call('DELETE', '/admin/message'))) });
  $('message').replaceChildren(...(m ? [row(el('div', {}, el('div', { textContent: m.text }), muted(`Until ${time(m.until)}`)), down)] : []), text, el('div', { className: 'tools' }, length, send));
}

// Who is here now, asked again while the page shows.
async function loadOnline() {
  const o = await call('GET', '/admin/online');
  $('online').replaceChildren(
    el('div', { className: 'counts' }, ...tiles([[o.people.length, 'online now'], [o.outNow, 'out running now']])),
    el('div', { className: 'names' }, ...o.people.slice(0, 30).map(p => el('button', { className: 'link', textContent: p.name, onclick: () => run(() => openPerson(p.id)) }))),
    ...(o.people.length > 30 ? [muted(`and ${number(o.people.length - 30)} more`)] : []),
  );
}
setInterval(() => { if (tokens && !document.hidden && !$('panel').hidden && !$('overview').hidden) loadOnline().catch(() => {}); }, 20000);

const SVG = 'http://www.w3.org/2000/svg';
function svg(tag, attributes, ...children) {
  const e = document.createElementNS(SVG, tag);
  for (const [k, v] of Object.entries(attributes)) e.setAttribute(k, v);
  e.append(...children);
  return e;
}

// One measure, one bar a day. Pointing at a day, or the arrow keys, shows it in the heading.
function chart(title, lines, key, total) {
  const W = 320, H = 96, gap = lines.length > 100 ? 0 : lines.length > 40 ? 1 : 2;
  const most = Math.max(1, ...lines.map(l => l[key]));
  const step = W / lines.length;
  const said = el('span', { className: 'muted' });
  const rest = `${number(total)} in all, most on a day ${number(Math.max(...lines.map(l => l[key])))}`;
  const bars = lines.map((l, i) => {
    const h = l[key] === 0 ? 1.5 : Math.max(3, l[key] / most * H);
    return svg('rect', { x: i * step + gap / 2, y: H - h, width: Math.max(0.6, step - gap), height: h, rx: Math.min(2, step / 4), class: l[key] === 0 ? 'none' : '' });
  });
  const picture = svg('svg', { viewBox: `0 0 ${W} ${H}`, preserveAspectRatio: 'none', role: 'img', tabindex: 0, 'aria-label': `${title}: ${rest}` }, ...bars);
  let at = -1;
  const show = i => {
    bars[at]?.classList.remove('at');
    at = i;
    bars[at]?.classList.add('at');
    said.textContent = at < 0 ? rest : `${day(lines[at].day)}: ${number(lines[at][key])}`;
  };
  picture.addEventListener('pointermove', e => { const r = picture.getBoundingClientRect(); show(Math.min(lines.length - 1, Math.max(0, Math.floor((e.clientX - r.left) / r.width * lines.length)))); });
  picture.addEventListener('pointerleave', () => show(-1));
  picture.addEventListener('blur', () => show(-1));
  picture.addEventListener('keydown', e => {
    const by = { ArrowLeft: -1, ArrowRight: 1 }[e.key];
    if (!by) return;
    e.preventDefault();
    show(at < 0 ? lines.length - 1 : Math.min(lines.length - 1, Math.max(0, at + by)));
  });
  show(-1);
  return el('div', { className: 'card' }, el('div', {}, el('h3', { textContent: title }), said), picture,
    el('div', { className: 'row muted small' }, el('span', { textContent: day(lines[0].day) }), el('span', { textContent: 'today' })));
}

function shares(list, whole) {
  return list.map(([label, n]) => {
    const fill = el('i');
    fill.style.width = `${whole ? n / whole * 100 : 0}%`;
    return el('div', { className: 'share' }, row(label, number(n)), el('div', { className: 'bar' }, fill));
  });
}

async function loadOverview() {
  chips('range', [[7, '7 days'], [30, '30 days'], [90, '90 days'], [365, 'A year']], days, n => { days = n; return loadOverview(); });
  const [o, n] = await Promise.all([call('GET', '/admin/overview'), call('GET', `/admin/numbers?days=${days}`), loadOnline()]);
  showOverview(o);
  const sum = key => n.days.reduce((all, l) => all + l[key], 0);
  const people = chart('People who opened the app', n.days, 'people', 0);
  people.querySelector('span').textContent = `Most on a day ${number(Math.max(...n.days.map(l => l.people)))}`;
  $('charts').replaceChildren(people, chart('Activities', n.days, 'activities', sum('activities')), chart('New accounts', n.days, 'joined', sum('joined')));
  $('used').replaceChildren(...shares(n.used.map(u => [USED[u.what], u.people]).sort((a, b) => b[1] - a[1]), o.accounts));
  $('sources').replaceChildren(...shares([['Recorded in the app', n.recorded], ['Garmin', n.fromGarmin], ['Files', n.fromFiles]], o.activities));
}

// People

let shown = 'ALL';
let listed = [];

const state = p => [p.owner ? 'Owner' : p.admin ? 'Admin' : null, p.plusPaidUntil ? 'Plus from a store' : p.plusGiftUntil ? 'Plus' : null].filter(Boolean).join(', ');

function personRow(p) {
  return el('button', { className: 'row person', onclick: () => run(() => openPerson(p.id)) },
    el('div', {}, el('div', { textContent: p.name }), muted(p.email)),
    el('div', { className: 'end' }, el('div', {}, p.shutOut ? el('span', { className: 'bad', textContent: 'Closed ' }) : null, el('span', { className: 'tag', textContent: [p.online ? 'Online' : null, state(p)].filter(Boolean).join(', ') })),
      muted(`${some(p.activities, 'activity', 'activities')}${p.lastSeenAt ? `, seen ${day(p.lastSeenAt)}` : ''}`)));
}

async function loadPeople(more = false) {
  chips('shown', [['ALL', 'Everyone'], ['ACTIVE', 'Here this week'], ['QUIET', 'Quiet for a month'], ['ONLINE', 'Online now'], ['PLUS', 'Plus'], ['ADMINS', 'Admins'], ['CLOSED', 'Closed']], shown, v => { shown = v; return loadPeople(); });
  const asked = new URLSearchParams({ q: $('search').value, show: shown, sort: $('sort').value, from: more ? listed.length : 0 });
  const page = await call('GET', `/admin/people?${asked}`);
  listed = more ? [...listed, ...page.people] : page.people;
  $('people-total').textContent = some(page.total, 'person', 'people');
  $('people-list').replaceChildren(...empty(listed.map(personRow), 'Nobody found'));
  $('people-more').hidden = listed.length >= page.total || page.people.length === 0;
}

// A cell that starts like a formula would run as one in a spreadsheet.
const cell = v => `"${String(v ?? '').replace(/^[=+\-@\t\r]/, "'$&").replaceAll('"', '""')}"`;

async function save() {
  if (!await ask('Save as file', 'Names and emails of everyone. Keep it safe.', 'Save')) return;
  const people = await call('POST', '/admin/export');
  const lines = [['Name', 'Email', 'Joined', 'Last seen', 'Activities', 'Admin', 'Closed', 'Plus until'],
    ...people.map(p => [p.name, p.email, p.joinedAt, p.lastSeenAt, p.activities, p.admin ? 'yes' : '', p.shutOut ? 'yes' : '', p.plusPaidUntil || p.plusGiftUntil])];
  const url = URL.createObjectURL(new Blob(['\ufeff' + lines.map(l => l.map(cell).join(',')).join('\r\n')], { type: 'text/csv' }));
  el('a', { href: url, download: 'fitplatform-people.csv' }).click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function actions(p) {
  const act = (action, label, question, extra = {}) => el('button', { textContent: label, className: extra.danger ? 'danger' : '', onclick: () => run(async () => {
    const answer = question ? await ask(label, question, label, extra) : {};
    if (!answer) return;
    showOverview(await call('POST', `/admin/people/${p.id}`, { action, ...answer }));
    if (action === 'DELETE') await open('people'); else await openPerson(p.id);
  }) });
  if (p.owner) return muted('The owner\'s account can\'t be changed here.');
  return el('div', { className: 'actions' },
    act('SIGN_OUT', 'Sign out', 'On all their devices.'),
    act('GIVE_PLUS', p.plusGiftUntil ? 'Change Plus gift' : 'Give Plus', 'It costs them nothing.', { days: true }),
    p.plusGiftUntil ? act('TAKE_PLUS', 'Take Plus back', 'Their gift ends now.') : null,
    act('CLEAR_NAME', 'Clear name', 'Their name becomes "Runner".'),
    p.admin ? act('TAKE_ADMIN', 'Remove admin', 'They can no longer open this panel.') : act('MAKE_ADMIN', 'Make admin', `${p.name} can then use this panel.`),
    p.shutOut ? act('LET_IN', 'Open account') : act('SHUT_OUT', 'Close account', `${p.name} is signed out at once and can't sign in.`, { danger: true }),
    act('DELETE', 'Delete account', 'Everything of theirs goes, for good.', { email: true, danger: true }));
}

const link = p => el('button', { className: 'link', textContent: p.name, onclick: () => run(() => openPerson(p.id)) });
const names = people => el('div', { className: 'names' }, ...people.map(link));

async function openPerson(id) {
  const d = await call('GET', `/admin/people/${id}`);
  const p = d.person;
  const yes = b => b ? 'Yes' : 'No';
  show('person', 'people');
  $('person').replaceChildren(
    el('div', {}, el('button', { textContent: 'Back to people', onclick: () => run(() => open('people')) })),
    row(el('div', {}, el('h1', { textContent: p.name }), muted(p.email)), el('div', { className: 'end' }, p.shutOut ? el('div', { className: 'bad', textContent: 'Closed' }) : null, el('div', { className: 'tag', textContent: state(p) }))),
    el('div', { className: 'counts' }, ...tiles([[p.activities, 'activities'], [d.activitiesLately, 'in the last 30 days'], [d.friends.length, 'friends'], [d.invited, 'invited'], [d.comments, 'comments']])),
    actions(p),
    el('div', { className: 'columns' },
      el('div', {}, el('h2', { textContent: 'Account' }), el('div', { className: 'card' },
        row('Joined', day(p.joinedAt)), row('Last seen', p.lastSeenAt ? time(p.lastSeenAt) : 'Never'), row('Signed in on', some(d.signIns, 'device', 'devices')),
        row('Agreed to the terms', d.agreedAt ? day(d.agreedAt) : 'Not yet'),
        p.plusPaidUntil ? row('Plus from a store until', day(p.plusPaidUntil)) : null, p.plusGiftUntil ? row('Plus gift until', day(p.plusGiftUntil)) : null,
        d.invitedBy ? row('Invited by', link(d.invitedBy)) : null)),
      el('div', {}, el('h2', { textContent: 'Use' }), el('div', { className: 'card' },
        row('Recorded in the app', number(d.recorded)), row('Last activity', d.lastActivityAt ? day(d.lastActivityAt) : 'None'), row('Training plan', yes(d.plan)),
        row('Garmin', yes(d.garmin)), row('intervals.icu', yes(d.intervals)), row('Phones with pushes', d.phones.map(x => x === 'IOS' ? 'iPhone' : 'Android').join(', ') || 'None'),
        row('Crew', d.crew || 'None')))),
    ...(d.friends.length ? [el('h2', { textContent: 'Friends' }), names(d.friends)] : []),
    ...(d.reports.length || d.blockedBy ? [el('h2', { textContent: 'Reports about them' }), ...(d.blockedBy ? [muted(`Blocked by ${some(d.blockedBy, 'person', 'people')}`)] : []),
      el('div', { className: 'list' }, ...d.reports.map(r => reportCard(r, () => openPerson(id))))] : []),
    ...(d.log.length ? [el('h2', { textContent: 'What admins did' }), el('div', { className: 'card rows' }, ...d.log.map(logRow))] : []));
}

// Crews

async function loadCrews(list) {
  const crews = list || await call('GET', '/admin/crews');
  $('crews-list').replaceChildren(...empty(crews.map(c => {
    const act = (action, label, question, danger) => el('button', { textContent: label, className: danger ? 'danger' : '', onclick: () => run(async () => {
      if (await ask(label, question, label, { danger })) await loadCrews(await call('POST', `/admin/crews/${c.id}`, { action }));
    }) });
    return el('div', { className: 'card' }, row(el('h2', { textContent: c.name }), `${some(c.members.length, 'runner', 'runners')}, since ${day(c.since)}`), names(c.members),
      el('div', { className: 'actions' }, act('CLEAR_NAME', 'Clear name', 'Its name becomes "Crew".'), act('CLOSE', 'Close crew', 'It is gone for all its runners.', true)));
  }), 'No crews yet'));
}

// Reports

const REASONS = { RUDE: 'Rude or hateful', SPAM: 'Spam', FAKE: 'Fake runs or person', OTHER: 'Something else' };
const OUTCOMES = { KEEP: 'Nothing wrong', REMOVE: 'Removed', REMOVE_AND_SHUT_OUT: 'Removed, account closed' };
let settled = false;

function reportCard(r, after) {
  const act = (action, label, question) => el('button', { textContent: label, className: question ? 'danger' : '', onclick: () => run(async () => {
    if (question && !await ask(label, question, label, { danger: true })) return;
    await call('POST', `/admin/reports/${r.id}`, { action });
    showOverview(await call('GET', '/admin/overview'));
    await after();
  }) });
  return el('div', { className: 'card' },
    row(el('div', {}, el('h2', {}, link({ id: r.person, name: r.name })), muted(r.email)), el('div', { className: 'tag', textContent: REASONS[r.reason] || r.reason })),
    r.words ? el('blockquote', { textContent: r.words }) : null,
    muted(`${time(r.at)}${r.by ? `, reported by ${r.by}` : ''}`),
    r.doneAt ? muted(`${OUTCOMES[r.outcome] || r.outcome}: ${time(r.doneAt)}${r.doneBy ? `, ${r.doneBy}` : ''}`)
      : el('div', { className: 'actions' }, act('KEEP', 'Nothing wrong'), act('REMOVE', r.words ? 'Remove comment' : 'Clear name', r.words ? 'It is gone for everyone.' : 'Their name becomes "Runner".'),
        act('REMOVE_AND_SHUT_OUT', 'Remove and close account', `${r.name} is signed out at once and can't sign in.`)));
}

async function loadReports() {
  chips('reports-shown', [[false, 'Open'], [true, 'Settled']], settled, v => { settled = v; return loadReports(); });
  const reports = await call('GET', `/admin/reports?settled=${settled}`);
  $('reports-list').replaceChildren(...empty(reports.map(r => reportCard(r, loadReports)), settled ? 'None settled yet' : 'No open reports'));
}

// Crashes

async function loadCrashes() {
  const crashes = await call('GET', '/admin/crashes');
  $('crashes-list').replaceChildren(...empty(crashes.map(c => el('div', { className: 'card' },
    row(el('div', { className: 'bad', textContent: c.error }), `${some(c.times, 'time', 'times')}, ${some(c.people, 'person', 'people')}`),
    muted(`Last ${time(c.last)}, ${c.platform === 'IOS' ? 'iPhone' : 'Android'} app ${c.version}, ${c.device}`),
    el('details', {}, el('summary', { textContent: 'Where in the code' }), el('pre', { textContent: c.stack })))), 'No crashes in the last 90 days'));
}

// Server

async function loadServer() {
  const s = await call('GET', '/admin/server');
  const minutes = Math.floor((Date.now() - new Date(s.upSince)) / 60000);
  const up = minutes < 60 ? `${minutes} min` : minutes < 2880 ? `${Math.floor(minutes / 60)} h` : `${Math.floor(minutes / 1440)} days`;
  const used = (part, whole) => {
    const fill = el('i', { className: part / whole > 0.9 ? 'full' : '' });
    fill.style.width = `${part / whole * 100}%`;
    return el('div', { className: 'bar' }, fill);
  };
  $('server').replaceChildren(
    el('div', { className: 'counts' }, ...tiles([[up, 'running'], [s.requests, 'requests'], [s.failed, 'failed'], [`${s.averageMs.toFixed(0)} ms`, 'on average']])),
    el('div', { className: 'columns' },
      el('div', {}, el('h2', { textContent: 'Room' }), el('div', { className: 'card' },
        el('div', { className: 'share' }, row('Memory', `${size(s.memoryUsedMb)} of ${size(s.memoryMostMb)}`), used(s.memoryUsedMb, s.memoryMostMb)),
        el('div', { className: 'share' }, row('Disk', `${size(s.diskFreeMb)} free of ${size(s.diskMb)}`), used(s.diskMb - s.diskFreeMb, s.diskMb)),
        row('Database', size(s.databaseMb)))),
      el('div', {}, el('h2', { textContent: 'Set up' }), el('div', { className: 'card' }, ...s.parts.map(p => row(PARTS[p.part], p.on ? 'Yes' : 'Not yet'))))),
    el('h2', { textContent: 'Slowest addresses' }),
    el('div', { className: 'card' }, ...empty(s.slowest.map(a => row(el('div', {}, el('div', { textContent: a.address }), muted(`Asked ${some(a.times, 'time', 'times')}`)), `${a.averageMs.toFixed(0)} ms`)), 'Nothing asked yet')),
    el('h2', { textContent: 'Warnings since it started' }),
    el('div', { className: 'card' }, ...empty(s.problems.map(p => el('div', {}, el('div', { className: p.error ? 'bad' : '', textContent: p.text }), muted(`${time(p.at)}, ${p.where}`))), 'None')));
}

// Log

let logged = [];
const logRow = l => row(el('div', { textContent: [DID[l.action] || l.action, SWITCHES[l.about]?.[0] || l.about].filter(Boolean).join(' ') }), el('div', { className: 'muted end', textContent: `${time(l.at)}, ${l.admin}` }));

async function loadLog(more = false) {
  const page = await call('GET', `/admin/log${more ? `?before=${logged.at(-1).n}` : ''}`);
  logged = more ? [...logged, ...page] : page;
  $('log-list').replaceChildren(...empty(logged.map(logRow), 'Nothing yet'));
  $('log-more').hidden = page.length < 50;
}

const TABS = { overview: loadOverview, people: () => loadPeople(), crews: () => loadCrews(), reports: loadReports, crashes: loadCrashes, server: loadServer, log: () => loadLog() };

function show(section, tab = section) {
  for (const b of document.querySelectorAll('nav button')) b.toggleAttribute('aria-current', b.dataset.tab === tab);
  for (const s of document.querySelectorAll('#panel > section')) s.hidden = s.id !== section;
  window.scrollTo(0, 0);
}

async function open(tab) {
  show(tab);
  return TABS[tab]();
}

$('signin-form').addEventListener('submit', async event => {
  event.preventDefault();
  $('signin-error').textContent = '';
  try {
    const res = await send('POST', '/auth/login', { email: $('email').value, password: $('password').value });
    if (!res.ok) throw new Error(res.status === 429 ? 'Too many tries. Wait ten minutes.' : 'Wrong email or password');
    tokens = await res.json();
    const first = await send('GET', '/admin/overview', undefined, tokens.accessToken);
    if (!first.ok) { signOut(); throw new Error('This account isn\'t an admin'); }
    $('password').value = '';
    $('signin').hidden = true;
    $('panel').hidden = false;
    await run(() => open('overview'));
  } catch (e) { $('signin-error').textContent = e.message; }
});
$('signout').addEventListener('click', signOut);
for (const b of document.querySelectorAll('nav button')) b.addEventListener('click', () => run(() => open(b.dataset.tab)));
$('people-more').addEventListener('click', () => run(() => loadPeople(true)));
$('log-more').addEventListener('click', () => run(() => loadLog(true)));
$('sort').addEventListener('change', () => run(loadPeople.bind(null, false)));
$('export').addEventListener('click', () => run(save));
let typing;
$('search').addEventListener('input', () => { clearTimeout(typing); typing = setTimeout(() => run(() => loadPeople()), 250); });
