// 시설 관리: 시설(열람실 좌석 수)·팀룸·미디어 자료·감상 좌석의 등록·수정.
// 남은 예약과 어긋나는 변경(좌석 줄이기, 정원 줄이기, 유형 바꾸기)은 서버가 막고 이유를 돌려준다.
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
const fieldsBox = $('edit-fields');
const note = $('edit-note');
const formError = $('edit-error');
const submitButton = $('submit-edit');
const toast = $('toast');
const segs = [...document.querySelectorAll('.seg')];

/** 서버에서 받은 목록 전체 (facilities, teamRooms, media, mediaSeats, employees, mediaTypes) */
let data = null;
let tab = 'facilities';
/** 대화상자: 수정 중인 줄 (등록이면 null) */
let editing = null;

const muted = (text) => el('span', { class: 'cell-note' }, text);
const remainingCell = (n) => el('td', { class: 'num' }, n > 0 ? `${n}건` : muted('—'));

function employeeLabel(e) {
  return `${e.employeeName} (${e.employeeId}${e.departmentName ? ` · ${e.departmentName}` : ''})`;
}

/**
 * 탭마다: 표 머리글, 한 줄, 입력 칸, 저장 주소, 번호 열.
 * 입력 칸: name, label, kind(text|number|select|check), required, wide, min, max, hint, list
 */
const TABS = {
  facilities: {
    noun: '시설',
    path: '/api/staff/facilities',
    idKey: 'facilityId',
    columns: ['번호', '이름', '위치', '담당', '빈 좌석', '남은 예약'],
    row: (f) => [
      el('td', { class: 'mono' }, f.facilityId),
      el('td', { class: 'title' }, f.name),
      el('td', {}, f.location ?? muted('—')),
      el('td', {}, f.managerName ?? muted('미지정'), f.managerId ? muted(` ${f.managerId}`) : null),
      el('td', { class: 'num' }, f.totalSeats == null ? muted('—') : `${f.availableSeats} / ${f.totalSeats}석`),
      remainingCell(f.remaining),
    ],
    fields: (f) => [
      { name: 'name', label: '시설 이름', required: true, wide: true, placeholder: '예: 제3열람실' },
      { name: 'location', label: '위치', placeholder: '예: 본관 4층' },
      { name: 'managerId', label: '담당 직원', kind: 'select',
        options: [['', '미지정'], ...data.employees.map((e) => [e.employeeId, employeeLabel(e)])] },
      { name: 'totalSeats', label: '좌석 수', kind: 'number', min: 1, max: 300,
        required: f?.totalSeats != null,
        hint: f?.totalSeats != null ? '열람실 · 1~300석' : '열람실만 입력 · 비우면 일반 시설' },
    ],
    note: (f) => (f?.totalSeats != null && f.remaining > 0
      ? `남은 예약 ${f.remaining}건 · 예약된 좌석 번호 아래로는 줄일 수 없음` : ''),
    done: (f, created) => `${created ? '등록' : '수정'} 완료: ${f.name}`,
  },
  teamRooms: {
    noun: '팀룸',
    path: '/api/staff/teamrooms',
    idKey: 'teamRoomId',
    columns: ['번호', '이름', '정원', '예약', '남은 예약'],
    row: (t) => [
      el('td', { class: 'mono' }, t.teamRoomId),
      el('td', { class: 'title' }, t.name),
      el('td', { class: 'num' }, `${t.capacity}명`),
      el('td', {}, el('span', { class: `badge ${t.open ? 'badge-available' : 'badge-unborrowable'}` },
        t.open ? '가능' : '불가')),
      remainingCell(t.remaining),
    ],
    fields: () => [
      { name: 'name', label: '팀룸 이름', required: true, wide: true, placeholder: '예: 팀룸 D' },
      { name: 'capacity', label: '정원', kind: 'number', required: true, min: 2, max: 30, hint: '2~30명' },
      { name: 'open', label: '예약 가능', kind: 'check', hint: '끄면 새 예약만 막힘 · 남은 예약 유지' },
    ],
    note: (t) => (t?.remaining > 0 ? `남은 예약 ${t.remaining}건 · 예약 인원 아래로는 정원 축소 불가` : ''),
    done: (t, created) => {
      const base = `${created ? '등록' : '수정'} 완료: ${t.name}`;
      return !t.open && t.remaining > 0 ? `${base} · 예약 불가, 남은 예약 ${t.remaining}건 유지` : base;
    },
  },
  media: {
    noun: '미디어 자료',
    path: '/api/staff/media',
    idKey: 'mediaId',
    columns: ['번호', '유형', '제목 · 감독·저자', '보관 위치', '등록일', '감상 좌석', '남은 예약'],
    row: (m) => [
      el('td', { class: 'mono' }, m.mediaId),
      el('td', {}, m.type),
      el('td', { class: 'title' }, m.title, el('div', { class: 'cell-note' }, m.author ?? '—')),
      el('td', {}, m.location ?? muted('—')),
      el('td', { class: 'mono' }, m.registrationDate ? m.registrationDate.replaceAll('-', '.') : '—'),
      el('td', { class: 'num' }, m.seats > 0 ? `${m.seats}석` : el('span', { class: 'badge badge-lost' }, '없음')),
      remainingCell(m.remaining),
    ],
    fields: (m) => [
      { name: 'type', label: '유형', required: true, list: 'media-types', placeholder: '예: DVD',
        locked: m?.remaining > 0 },
      { name: 'location', label: '보관 위치', placeholder: '예: 미디어실 A-4' },
      { name: 'title', label: '제목', required: true, wide: true },
      { name: 'author', label: '감독·저자', wide: true },
    ],
    note: (m) => (m?.remaining > 0 ? `남은 예약 ${m.remaining}건 · 유형 변경 불가` : ''),
    done: (m, created) => {
      const base = `${created ? '등록' : '수정'} 완료: ${m.title}`;
      return m.seats === 0 ? `${base} · ${m.type} 감상 좌석 없음(예약 불가)` : base;
    },
  },
  mediaSeats: {
    noun: '감상 좌석',
    path: '/api/staff/media-seats',
    idKey: 'seatNumber',
    columns: ['번호', '유형', '위치', '남은 예약'],
    row: (s) => [
      el('td', { class: 'mono' }, `${s.seatNumber}번`),
      el('td', {}, s.type),
      el('td', {}, s.location ?? muted('—')),
      remainingCell(s.remaining),
    ],
    fields: (s) => [
      { name: 'type', label: '유형', required: true, list: 'media-types', placeholder: '예: DVD',
        hint: '같은 유형 자료만 감상', locked: s?.remaining > 0 },
      { name: 'location', label: '위치', placeholder: '예: 미디어실 창가' },
    ],
    note: (s) => (s?.remaining > 0 ? `남은 예약 ${s.remaining}건 · 유형 변경 불가` : ''),
    done: (s, created) => `${created ? '등록' : '수정'} 완료: 감상 좌석 ${s.seatNumber}번`,
  },
};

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

// ---------- 목록 ----------

function render(highlightId) {
  const t = TABS[tab];
  const list = data[tab];
  head.replaceChildren(...t.columns.map((c) => el('th', { scope: 'col' }, c)),
    el('th', { scope: 'col' }, el('span', { class: 'visually-hidden' }, '수정')));
  rows.replaceChildren(...list.map((item) => el('tr', { class: item[t.idKey] === highlightId ? 'highlight' : null },
    ...t.row(item),
    el('td', { class: 'actions' },
      el('button', { type: 'button', class: 'btn small', onclick: () => openEdit(item) }, '수정')))));
  const remaining = list.reduce((sum, item) => sum + item.remaining, 0);
  stats.replaceChildren(
    el('span', { class: 'stat total' }, `${t.noun} ${list.length}`),
    remaining > 0 && el('span', { class: 'stat' }, `남은 예약 ${remaining}건`));
  showMessage(list.length === 0 ? `등록된 ${t.noun} 없음` : '');
  addButton.textContent = `${t.noun} 등록`;
  $('media-types').replaceChildren(...data.mediaTypes.map((v) => el('option', { value: v })));
  if (highlightId != null) rows.querySelector('.highlight')?.scrollIntoView({ block: 'center' });
}

async function load(highlightId) {
  try {
    data = await api.get('/api/staff/facility-admin');
    render(highlightId);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    stats.textContent = '';
    rows.replaceChildren();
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
  fieldsBox.replaceChildren(...t.fields(item).map((f) => field(f, item?.[f.name])));
  dialog.showModal();
  form.querySelector('input:not([readonly]), select')?.focus();
}

function formBody() {
  const t = TABS[tab];
  const body = readFields(form, t.fields(editing));
  if (editing) body[t.idKey] = editing[t.idKey];
  return body;
}

async function submitEdit(event) {
  event.preventDefault();
  const t = TABS[tab];
  formError.hidden = true;
  submitButton.disabled = true;
  try {
    const saved = editing ? await api.put(t.path, formBody()) : await api.post(t.path, formBody());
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

for (const s of segs) s.addEventListener('click', () => select(s.dataset.tab));
addButton.addEventListener('click', () => openEdit());
form.addEventListener('submit', submitEdit);
$('cancel-edit').addEventListener('click', () => dialog.close());

await load();
