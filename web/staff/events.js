// 행사 관리: 행사·유형 등록·수정, 행사 삭제(신청자 없을 때), 신청자 보기·취소.
import { api } from '/common/api.js';
import { el } from '/common/dom.js';
import { field, readFields } from '/staff/form-fields.js';
import { redirectIfUnauthorized } from '/staff/shell.js';

const $ = (id) => document.getElementById(id);
const head = $('head');
const rows = $('rows');
const stats = $('stats');
const message = $('message');
const addButton = $('add');
const dialog = $('edit-dialog');
const form = $('edit-form');
const formError = $('edit-error');
const note = $('edit-note');
const submitButton = $('submit-edit');
const applicantsDialog = $('applicants-dialog');
const toast = $('toast');
const segs = [...document.querySelectorAll('.seg')];

const STATUS_BADGE = { OPEN: 'badge-available', FULL: 'badge-borrowed', CLOSED: 'badge-unborrowable', ENDED: 'state-ended' };
const WEEK = ['일', '월', '화', '수', '목', '금', '토'];

/** { types, events } */
let data = null;
let tab = 'events';
let editing = null;
/** 신청자 창에 띄운 행사 */
let shown = null;

const muted = (text) => el('span', { class: 'cell-note' }, text);

/** "12.28 (월)", 올해가 아니면 "2027.1.7 (목)" */
function dayText(iso) {
  if (!iso) return '—';
  const [y, m, d] = iso.split('-').map(Number);
  const day = `${m}.${d} (${WEEK[new Date(y, m - 1, d).getDay()]})`;
  return y === new Date().getFullYear() ? day : `${y}.${day}`;
}

function showMessage(text) {
  message.textContent = text;
  message.hidden = !text;
}

function showToast(text) {
  toast.textContent = text;
  toast.hidden = false;
  clearTimeout(showToast.timer);
  showToast.timer = setTimeout(() => { toast.hidden = true; }, 3500);
}

const TABS = {
  events: {
    noun: '행사',
    path: '/api/staff/events',
    idKey: 'eventId',
    columns: ['날짜', '행사', '신청', '신청 마감', '상태'],
    list: () => data.events,
    row: (e) => [
      el('td', { class: 'mono nowrap' }, dayText(e.date), e.startTime ? el('div', { class: 'cell-note' }, e.startTime) : null),
      el('td', { class: 'title' }, e.name,
        el('div', { class: 'cell-note' }, [e.typeName, e.location].filter(Boolean).join(' · ') || '—')),
      el('td', { class: 'num' }, e.capacity == null ? `${e.applied}명` : `${e.applied} / ${e.capacity}명`),
      el('td', { class: 'mono nowrap' }, dayText(e.lastApplyDate)),
      el('td', {}, el('span', { class: `badge ${STATUS_BADGE[e.status]}` }, e.statusLabel)),
    ],
    actions: (e) => [
      el('button', { type: 'button', class: 'btn small', onclick: () => openApplicants(e) }, `신청자 ${e.applied}`),
      el('button', { type: 'button', class: 'btn small', onclick: () => openEdit(e) }, '수정'),
    ],
    fields: () => [
      { name: 'name', label: '행사 이름', required: true, wide: true, placeholder: '예: 겨울 독서교실' },
      { name: 'typeId', label: '유형', kind: 'select', required: true,
        options: [['', '선택'], ...data.types.map((t) => [t.eventTypeId, t.holdingUntil ? `${t.name} (~${t.holdingUntil})` : t.name])] },
      { name: 'location', label: '장소', placeholder: '예: 본관 지하 1층 강당' },
      { name: 'date', label: '행사 날짜', kind: 'date', required: true },
      { name: 'startTime', label: '시작 시각', kind: 'time' },
      { name: 'deadline', label: '신청 마감일', kind: 'date', hint: '비우면 행사 날짜까지' },
      { name: 'capacity', label: '정원', kind: 'number', min: 1, max: 500, hint: '비우면 제한 없음' },
    ],
    note: (e) => (e?.applied > 0 ? `신청자 ${e.applied}명 · 정원은 그 아래로 줄일 수 없음` : ''),
    done: (e, created) => `${created ? '등록' : '수정'} 완료: ${e.name}`,
  },
  types: {
    noun: '유형',
    path: '/api/staff/event-types',
    idKey: 'eventTypeId',
    columns: ['번호', '유형', '참가 조건', '운영 기한', '행사'],
    list: () => data.types,
    row: (t) => [
      el('td', { class: 'mono' }, t.eventTypeId),
      el('td', { class: 'title' }, t.name),
      el('td', {}, t.condition ?? muted('—')),
      el('td', { class: 'mono' }, t.holdingUntil ? dayText(t.holdingUntil) : muted('제한 없음')),
      el('td', { class: 'num' }, `${data.events.filter((e) => e.typeId === t.eventTypeId).length}건`),
    ],
    actions: (t) => [el('button', { type: 'button', class: 'btn small', onclick: () => openEdit(t) }, '수정')],
    fields: () => [
      { name: 'name', label: '유형 이름', required: true, wide: true, placeholder: '예: 저자 강연' },
      { name: 'condition', label: '참가 조건', placeholder: '예: 초등학생과 보호자' },
      { name: 'holdingUntil', label: '운영 기한', kind: 'date', hint: '이 날짜 뒤 행사 등록 불가 · 비우면 제한 없음' },
    ],
    note: () => '',
    done: (t, created) => `${created ? '등록' : '수정'} 완료: ${t.name}`,
  },
};

// ---------- 목록 ----------

function render(highlightId) {
  const t = TABS[tab];
  const list = t.list();
  head.replaceChildren(...t.columns.map((c) => el('th', { scope: 'col' }, c)),
    el('th', { scope: 'col' }, el('span', { class: 'visually-hidden' }, '관리')));
  rows.replaceChildren(...list.map((item) => el('tr', { class: item[t.idKey] === highlightId ? 'highlight' : null },
    ...t.row(item), el('td', { class: 'actions' }, ...t.actions(item)))));
  if (tab === 'events') {
    const count = (s) => data.events.filter((e) => e.status === s).length;
    stats.replaceChildren(
      el('span', { class: 'stat total' }, `행사 ${list.length}`),
      el('span', { class: 'stat' }, `접수 중 ${count('OPEN')}`),
      el('span', { class: 'stat' }, `정원 마감 ${count('FULL')}`),
      el('span', { class: 'stat' }, `종료 ${count('ENDED')}`));
  } else {
    stats.replaceChildren(el('span', { class: 'stat total' }, `유형 ${list.length}`));
  }
  showMessage(list.length === 0 ? `등록된 ${t.noun} 없음` : '');
  addButton.textContent = `${t.noun} 등록`;
  if (highlightId != null) rows.querySelector('.highlight')?.scrollIntoView({ block: 'center' });
}

async function load(highlightId) {
  try {
    data = await api.get('/api/staff/event-admin');
    render(highlightId);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    rows.replaceChildren();
    stats.textContent = '';
    showMessage(e.message);
  }
}

function select(next) {
  tab = next;
  for (const s of segs) s.setAttribute('aria-pressed', String(s.dataset.tab === next));
  if (data) render();
}

// ---------- 등록·수정 ----------

function openEdit(item = null) {
  const t = TABS[tab];
  editing = item;
  form.reset();
  formError.hidden = true;
  const noteText = t.note(item);
  note.textContent = noteText;
  note.hidden = !noteText;
  $('edit-title').textContent = item ? `${t.noun} 수정 · ${item[t.idKey]}번` : `${t.noun} 등록`;
  submitButton.textContent = item ? '저장' : '등록';
  $('edit-fields').replaceChildren(...t.fields().map((f) => field(f, item?.[f.name])));
  $('delete-edit').hidden = !(item && tab === 'events');
  dialog.showModal();
  form.querySelector('input, select')?.focus();
}

async function submitEdit(event) {
  event.preventDefault();
  const t = TABS[tab];
  const body = readFields(form, t.fields());
  if (editing) body[t.idKey] = editing[t.idKey];
  formError.hidden = true;
  submitButton.disabled = true;
  try {
    const saved = editing ? await api.put(t.path, body) : await api.post(t.path, body);
    dialog.close();
    showToast(t.done(saved, !editing));
    await load(saved[t.idKey]);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    formError.textContent = e.message;
    formError.hidden = false;
  } finally {
    submitButton.disabled = false;
  }
}

async function remove(e) {
  dialog.close();
  if (e.applied > 0) {
    showToast(`신청자 ${e.applied}명 · 신청을 먼저 취소해야 삭제할 수 있습니다.`);
    return;
  }
  if (!confirm(`「${e.name}」 행사를 삭제할까요?`)) return;
  try {
    await api.del('/api/staff/event', { id: e.eventId });
    showToast(`삭제 완료: ${e.name}`);
    await load();
  } catch (err) {
    if (redirectIfUnauthorized(err)) return;
    showToast(err.message);
  }
}

// ---------- 신청자 ----------

async function openApplicants(e) {
  shown = e;
  $('applicants-title').textContent = `신청자 · ${e.name}`;
  $('applicants-sub').textContent = `${dayText(e.date)} ${e.startTime ?? ''} · ${e.capacity == null ? '정원 없음' : `정원 ${e.capacity}명`}`;
  $('applicants-error').hidden = true;
  await loadApplicants();
  if (!applicantsDialog.open) applicantsDialog.showModal();
}

async function loadApplicants() {
  try {
    const list = await api.get('/api/staff/event/applicants', { id: shown.eventId });
    $('applicant-rows').replaceChildren(...list.map((a) => el('tr', {},
      el('td', {}, a.memberName ?? '', muted(` ${a.memberId}`)),
      el('td', { class: 'mono' }, a.phone ?? '—'),
      el('td', { class: 'mono' }, a.appliedAt.replace('T', ' ')),
      el('td', { class: 'actions' },
        el('button', { type: 'button', class: 'btn small', onclick: () => cancelApplicant(a) }, '신청 취소')))));
    $('applicants-empty').hidden = list.length > 0;
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    $('applicants-error').textContent = e.message;
    $('applicants-error').hidden = false;
  }
}

async function cancelApplicant(a) {
  if (!confirm(`${a.memberName ?? a.memberId} 님의 신청을 취소할까요?`)) return;
  try {
    await api.post('/api/staff/event/applicants/cancel', { eventId: shown.eventId, memberId: a.memberId });
    showToast(`신청 취소: ${a.memberName ?? a.memberId}`);
    await loadApplicants();
    await load(shown.eventId);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    $('applicants-error').textContent = e.message;
    $('applicants-error').hidden = false;
  }
}

for (const s of segs) s.addEventListener('click', () => select(s.dataset.tab));
addButton.addEventListener('click', () => openEdit());
form.addEventListener('submit', submitEdit);
$('cancel-edit').addEventListener('click', () => dialog.close());
$('delete-edit').addEventListener('click', () => remove(editing));

await load();
