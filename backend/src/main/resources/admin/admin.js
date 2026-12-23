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
  for (const id of ['counts', 'switches', 'people-list', 'reports-list', 'log-list']) $(id).replaceChildren();
}

async function run(work) {
  $('error').textContent = '';
  try { await work(); } catch (e) { $('error').textContent = e.message; }
}

function ask(title, text, yes, withEmail) {
  $('ask-title').textContent = title;
  $('ask-text').textContent = text;
  $('ask-yes').textContent = yes;
  $('ask-label').hidden = !withEmail;
  $('ask-input').value = '';
  $('ask').returnValue = 'no';
  $('ask').showModal();
  return new Promise(done => $('ask').addEventListener('close', () => done($('ask').returnValue === 'yes' ? { confirm: $('ask-input').value } : null), { once: true }));
}

const day = iso => new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
const time = iso => new Date(iso).toLocaleString('en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });

const SWITCHES = {
  OPEN_SIGN_UP: ['Open sign-up', 'Anyone can make an account'],
  PLUS_REQUIRED: ['Plus costs money', 'Off: everyone has every feature'],
};
const DID = {
  SHUT_OUT: 'Closed the account of', LET_IN: 'Opened the account of', SIGN_OUT: 'Signed out', GIVE_PLUS: 'Gave Plus to', TAKE_PLUS: 'Took Plus from',
  CLEAR_NAME: 'Cleared the name of', MAKE_ADMIN: 'Made admin', TAKE_ADMIN: 'No longer admin', DELETE: 'Deleted an account',
  REPORT_KEEP: 'Report: nothing wrong', REPORT_REMOVE: 'Report: removed', REPORT_REMOVE_AND_SHUT_OUT: 'Report: removed and account closed',
  TURNED_ON: 'Turned on', TURNED_OFF: 'Turned off',
};

function showOverview(o) {
  const counts = [[o.accounts, 'accounts'], [o.newThisWeek, 'new this week'], [o.activeThisWeek, 'active this week'], [o.activities, 'activities'], [o.shutOut, 'closed accounts']];
  $('counts').replaceChildren(...counts.map(([n, what]) => el('div', {}, el('b', { textContent: n.toLocaleString('en-GB') }), el('span', { textContent: what }))));
  $('switches').replaceChildren(...o.switches.map(s => {
    const [title, text] = SWITCHES[s.name];
    const button = el('button', { textContent: s.on ? 'On' : 'Off', disabled: !s.works, onclick: () => run(async () => {
      if (!await ask(title, s.on ? 'Turn it off?' : 'Turn it on?', s.on ? 'Turn off' : 'Turn on')) return;
      showOverview(await call('PUT', '/admin/switches', { name: s.name, on: !s.on }));
    }) });
    button.setAttribute('aria-label', `${title}: ${s.on ? 'on' : 'off'}`);
    if (s.on) button.className = 'tag';
    return el('div', { className: 'row' }, el('div', {}, el('div', { textContent: title }), el('div', { className: 'muted', textContent: s.works ? text : s.on ? 'The server has no list of emails, so anyone can' : 'Needs a mail account on the server' })), button);
  }));
  $('open-reports').hidden = o.openReports === 0;
  $('open-reports').textContent = o.openReports;
  $('log-list').replaceChildren(...(o.log.length ? o.log.map(l => el('div', { className: 'row' },
    el('div', { textContent: [DID[l.action] || l.action, SWITCHES[l.about]?.[0] || l.about].filter(Boolean).join(' ') }),
    el('div', { className: 'muted', textContent: `${time(l.at)}, ${l.admin}` }))) : [el('div', { className: 'muted', textContent: 'Nothing yet' })]));
}

function personCard(p) {
  const act = (action, label, question, danger) => el('button', { textContent: label, className: danger ? 'danger' : '', onclick: () => run(async () => {
    const answer = question ? await ask(label, question, label, action === 'DELETE') : {};
    if (!answer) return;
    showOverview(await call('POST', `/admin/people/${p.id}`, { action, ...answer }));
    await loadPeople();
  }) });
  const state = [p.owner ? 'Owner' : p.admin ? 'Admin' : null, p.plusGiftUntil ? `Plus until ${day(p.plusGiftUntil)}` : null].filter(Boolean).join(', ');
  return el('div', { className: 'card' },
    el('div', { className: 'row' }, el('div', {}, el('h2', { textContent: p.name }), el('div', { className: 'muted', textContent: p.email })),
      el('div', {}, p.shutOut ? el('span', { className: 'bad', textContent: 'Closed ' }) : null, el('span', { className: 'tag', textContent: state }))),
    el('div', { className: 'muted', textContent: `Joined ${day(p.joinedAt)}, ${p.lastSeenAt ? `last seen ${day(p.lastSeenAt)}, ` : ''}${p.activities} activities` }),
    p.owner ? null : el('div', { className: 'actions' },
      p.shutOut ? act('LET_IN', 'Open account') : act('SHUT_OUT', 'Close account', `${p.name} is signed out at once and can't sign in.`, true),
      act('SIGN_OUT', 'Sign out', 'On all their devices.'),
      p.plusGiftUntil ? act('TAKE_PLUS', 'Take Plus back') : act('GIVE_PLUS', 'Give Plus for a year'),
      act('CLEAR_NAME', 'Clear name', 'Their name becomes "Runner".'),
      p.admin ? act('TAKE_ADMIN', 'Remove admin', 'They can no longer open this panel.') : act('MAKE_ADMIN', 'Make admin', `${p.name} can then use this panel.`),
      act('DELETE', 'Delete account', 'Everything of theirs goes, for good.', true)));
}

async function loadPeople() {
  const people = await call('GET', `/admin/people?q=${encodeURIComponent($('search').value)}`);
  $('people-list').replaceChildren(...(people.length ? people.map(personCard) : [el('p', { className: 'muted', textContent: 'Nobody found' })]));
}

const REASONS = { RUDE: 'Rude or hateful', SPAM: 'Spam', FAKE: 'Fake runs or person', OTHER: 'Something else' };

function showReports(reports) {
  $('reports-list').replaceChildren(...(reports.length ? reports.map(r => {
    const act = (action, label, question) => el('button', { textContent: label, className: question ? 'danger' : '', onclick: () => run(async () => {
      if (question && !await ask(label, question, label)) return;
      showReports(await call('POST', `/admin/reports/${r.id}`, { action }));
      showOverview(await call('GET', '/admin/overview'));
    }) });
    return el('div', { className: 'card' },
      el('div', { className: 'row' }, el('div', {}, el('h2', { textContent: r.name }), el('div', { className: 'muted', textContent: r.email })), el('div', { className: 'tag', textContent: REASONS[r.reason] || r.reason })),
      r.words ? el('blockquote', { textContent: r.words }) : null,
      el('div', { className: 'muted', textContent: `${time(r.at)}${r.by ? `, reported by ${r.by}` : ''}` }),
      el('div', { className: 'actions' }, act('KEEP', 'Nothing wrong'), act('REMOVE', r.words ? 'Remove comment' : 'Clear name', r.words ? 'It is gone for everyone.' : 'Their name becomes "Runner".'),
        act('REMOVE_AND_SHUT_OUT', 'Remove and close account', `${r.name} is signed out at once and can't sign in.`)));
  }) : [el('p', { className: 'muted', textContent: 'No open reports' })]));
}

async function open(tab) {
  for (const b of document.querySelectorAll('nav button')) b.toggleAttribute('aria-current', b.dataset.tab === tab);
  for (const s of document.querySelectorAll('#panel > section')) s.hidden = s.id !== tab;
  if (tab === 'people') return loadPeople();
  if (tab === 'reports') return showReports(await call('GET', '/admin/reports'));
  showOverview(await call('GET', '/admin/overview'));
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
let typing;
$('search').addEventListener('input', () => { clearTimeout(typing); typing = setTimeout(() => run(loadPeople), 250); });
