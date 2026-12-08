// 시설 예약 현황: 열람실 빈 좌석, 날짜별 예약 표, 취소·이용 종료.
import { api } from '/common/api.js';
import { el } from '/common/dom.js';
import { redirectIfUnauthorized } from '/staff/shell.js';

const $ = (id) => document.getElementById(id);
const dateInput = $('date');
const rows = $('rows');
const stats = $('stats');
const message = $('message');
const toast = $('toast');
const segs = [...document.querySelectorAll('.seg')];
const pad = (n) => String(n).padStart(2, '0');

let kind = '';
let list = [];

function isoDate(d) {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

function showToast(text) {
  toast.textContent = text;
  toast.hidden = false;
  clearTimeout(showToast.timer);
  showToast.timer = setTimeout(() => { toast.hidden = true; }, 3000);
}

function showMessage(text) {
  message.textContent = text;
  message.hidden = !text;
}

const time = (iso) => iso.split('T')[1];

async function loadRooms() {
  try {
    const rooms = await api.get('/api/staff/rooms');
    $('rooms').replaceChildren(...rooms.map((r) => {
      const used = r.totalSeats - r.availableSeats;
      const pct = r.totalSeats ? Math.round((used / r.totalSeats) * 100) : 0;
      return el('div', { class: 'room-card' },
        el('div', { class: 'room-card-head' }, el('strong', {}, r.name), el('span', { class: 'cell-note' }, r.location ?? '')),
        el('div', { class: 'room-card-count' }, el('b', {}, r.availableSeats), ` / ${r.totalSeats}석 비어 있음`),
        el('div', { class: 'meter', role: 'img', 'aria-label': `이용률 ${pct}%` }, el('span', { style: `width:${pct}%` })),
        el('div', { class: 'cell-note' }, `지금 이용 ${used}명`));
    }));
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    $('rooms').replaceChildren(el('p', { class: 'message' }, e.message));
  }
}

function row(r) {
  const action = r.state === 'UPCOMING' ? '취소' : r.state === 'IN_USE' ? '이용 종료' : null;
  return el('tr', { class: r.state === 'ENDED' ? 'ended' : null },
    el('td', { class: 'mono' }, `${time(r.start)}~${time(r.end)}`),
    el('td', {}, el('span', { class: `badge kind-${r.kind.toLowerCase()}` }, r.kindLabel)),
    el('td', { class: 'title' }, r.place),
    el('td', {}, r.detail ?? '—'),
    el('td', {}, r.memberName ?? '', el('span', { class: 'cell-note mono' }, ` ${r.memberId}`)),
    el('td', {}, el('span', { class: `badge state-${r.state.toLowerCase()}` }, r.stateLabel)),
    el('td', { class: 'actions' },
      action && el('button', { type: 'button', class: 'btn small', onclick: () => cancel(r, action) }, action)));
}

function render() {
  const shown = kind ? list.filter((r) => r.kind === kind) : list;
  const count = (k) => list.filter((r) => r.kind === k).length;
  stats.replaceChildren(
    el('span', { class: 'stat total' }, `${list.length}건`),
    el('span', { class: 'stat' }, `열람실 ${count('SEAT')}`),
    el('span', { class: 'stat' }, `팀룸 ${count('TEAMROOM')}`),
    el('span', { class: 'stat' }, `미디어 ${count('MEDIA')}`),
    el('span', { class: 'stat stat-available' }, `이용 중 ${list.filter((r) => r.state === 'IN_USE').length}`));
  rows.replaceChildren(...shown.map(row));
  showMessage(shown.length ? '' : '예약 없음');
}

async function load() {
  stats.textContent = '불러오는 중…';
  try {
    list = await api.get('/api/staff/reservations', { date: dateInput.value });
    render();
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    stats.textContent = '';
    rows.replaceChildren();
    showMessage(e.message);
  }
}

async function cancel(r, action) {
  if (!confirm(`${r.memberName ?? r.memberId} · ${r.place} · ${time(r.start)}~${time(r.end)}\n${action}할까요?`)) return;
  try {
    await api.post('/api/staff/reservations/cancel', { kind: r.kind, id: r.id });
    showToast(`${action} 완료: ${r.place}`);
    await Promise.all([load(), loadRooms()]);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    showToast(e.message);
  }
}

function shiftDay(days) {
  const [y, m, d] = dateInput.value.split('-').map(Number);
  dateInput.value = isoDate(new Date(y, m - 1, d + days));
  load();
}

dateInput.value = isoDate(new Date());
dateInput.addEventListener('change', load);
$('prev-day').addEventListener('click', () => shiftDay(-1));
$('next-day').addEventListener('click', () => shiftDay(1));
$('today').addEventListener('click', () => { dateInput.value = isoDate(new Date()); load(); });
for (const s of segs) {
  s.addEventListener('click', () => {
    kind = s.dataset.kind;
    for (const x of segs) x.setAttribute('aria-pressed', String(x === s));
    render();
  });
}

await Promise.all([loadRooms(), load()]);
