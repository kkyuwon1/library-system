// 행사: 예정 행사 목록, 회원 신청·취소, 내 신청.
import { api } from '/common/api.js';
import { el } from '/common/dom.js';
import { currentUser } from '/header.js';

const $ = (id) => document.getElementById(id);
const list = $('events');
const msg = $('event-msg');
const WEEK = ['일', '월', '화', '수', '목', '금', '토'];

let me = null;
/** 내가 신청한 행사 번호 */
let applied = new Set();

function todayIso() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** "2026-12-20" → "12.20 (일)" */
function dayText(iso) {
  if (!iso) return '';
  const [y, m, d] = iso.split('-').map(Number);
  return `${m}.${d} (${WEEK[new Date(y, m - 1, d).getDay()]})`;
}

function when(e) {
  return [dayText(e.date), e.startTime, e.location].filter(Boolean).join(' · ');
}

function showMessage(text, error = false) {
  msg.textContent = text;
  msg.className = `renew-result${error ? ' error' : ''}`;
  msg.hidden = !text;
}

const isMember = () => me && me.role !== 'STAFF';

function action(e) {
  if (!me) {
    return e.status === 'OPEN'
      ? el('a', { class: 'renew-button', href: `/login.html?next=${encodeURIComponent('/events.html')}` }, '로그인 후 신청')
      : null;
  }
  if (!isMember()) return null;
  if (applied.has(e.eventId)) {
    return [
      el('span', { class: 'event-done' }, '신청 완료'),
      e.date > todayIso() && el('button', { type: 'button', class: 'link-button', onclick: () => cancel(e) }, '취소'),
    ];
  }
  if (e.status !== 'OPEN') return null;
  return el('button', { type: 'button', class: 'renew-button', onclick: () => apply(e) }, '신청');
}

function card(e) {
  const seats = e.capacity == null ? `신청 ${e.applied}명` : `신청 ${e.applied} / ${e.capacity}명`;
  return el('li', { class: 'event-card' },
    el('div', { class: 'event-head' },
      el('span', { class: 'res-kind' }, e.typeName ?? '행사'),
      el('span', { class: `badge event-${e.status.toLowerCase()}` }, e.statusLabel)),
    el('h3', { class: 'event-title' }, e.name),
    el('p', { class: 'event-when' }, when(e)),
    el('p', { class: 'book-meta' },
      [e.condition && `참가 조건 ${e.condition}`, seats, `신청 마감 ${dayText(e.lastApplyDate)}`].filter(Boolean).join(' · ')),
    el('div', { class: 'event-actions' }, action(e)));
}

function mineItem(a) {
  const e = a.event;
  return el('li', { class: `res-item${e.status === 'ENDED' ? ' state-ended' : ''}` },
    el('span', { class: 'res-kind' }, e.typeName ?? '행사'),
    el('div', { class: 'res-main' }, el('strong', {}, e.name), el('span', { class: 'book-meta' }, when(e))),
    e.status === 'ENDED'
      ? el('span', { class: 'res-state res-state-ended' }, '종료')
      : e.date > todayIso() && el('button', { type: 'button', class: 'renew-button', onclick: () => cancel(e) }, '취소'));
}

async function loadMine() {
  if (!isMember()) return;
  const mine = await api.get('/api/user/my/events');
  applied = new Set(mine.map((a) => a.event.eventId));
  $('mine-section').hidden = false;
  $('mine').replaceChildren(...mine.map(mineItem));
  $('mine-empty').hidden = mine.length > 0;
}

async function loadEvents() {
  const events = await api.get('/api/user/events');
  list.replaceChildren(...events.map(card));
  $('events-empty').hidden = events.length > 0;
}

async function reload() {
  try {
    await loadMine();
    await loadEvents();
  } catch (e) {
    showMessage(e.message, true);
  }
}

async function apply(e) {
  if (!confirm(`「${e.name}」\n${when(e)}\n신청할까요?`)) return;
  try {
    await api.post('/api/user/events/apply', { eventId: e.eventId });
    showMessage(`신청 완료: ${e.name}`);
  } catch (err) {
    showMessage(err.message, true);
  }
  await reload();
}

async function cancel(e) {
  if (!confirm(`「${e.name}」 신청을 취소할까요?`)) return;
  try {
    await api.post('/api/user/events/cancel', { eventId: e.eventId });
    showMessage(`취소 완료: ${e.name}`);
  } catch (err) {
    showMessage(err.message, true);
  }
  await reload();
}

me = await currentUser();
await reload();
