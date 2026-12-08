// 직원 관리(인사 권한 부서 전용): 직원·연봉 등록·수정, 휴가 사용 내역 등록·삭제, 부서 등록·수정.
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
const whoBox = $('who-box');
const who = $('who');
const dialog = $('edit-dialog');
const form = $('edit-form');
const note = $('edit-note');
const formError = $('edit-error');
const submitButton = $('submit-edit');
const toast = $('toast');
const segs = [...document.querySelectorAll('.seg')];

/** { departments, employees } */
let data = null;
let vacations = [];
let tab = 'employees';
let editing = null;
let me = null;

const muted = (text) => el('span', { class: 'cell-note' }, text);
const won = (n) => (n == null ? muted('—') : `${n.toLocaleString('ko-KR')}원`);
const thisYear = new Date().getFullYear();
const dateText = (iso) => {
  const [y, m, d] = iso.split('-');
  return Number(y) === thisYear ? `${m}.${d}` : `${y}.${m}.${d}`;
};
const VACATION_BADGE = { PLANNED: 'badge-borrowed', ON: 'badge-available', USED: 'badge-unborrowable' };

function departmentOptions() {
  return data.departments.map((d) => [d.departmentId, d.name]);
}

function employeeLabel(e) {
  return `${e.name} (${e.employeeId}${e.departmentName ? ` · ${e.departmentName}` : ''})`;
}

const TABS = {
  employees: {
    noun: '직원',
    path: '/api/staff/hr/employees',
    idKey: 'employeeId',
    columns: ['번호', '이름', '부서', '연봉', '올해 휴가', '상태'],
    list: () => data.employees,
    row: (e) => [
      el('td', { class: 'mono' }, e.employeeId),
      el('td', { class: 'title' }, e.name, String(e.employeeId) === me?.id ? muted(' 본인') : null),
      el('td', {}, e.departmentName ?? muted('미지정')),
      el('td', { class: 'num' }, won(e.salary)),
      el('td', { class: 'num' }, e.leaveDaysThisYear > 0 ? `${e.leaveDaysThisYear}일` : muted('—')),
      el('td', {}, e.onLeave ? el('span', { class: 'badge badge-borrowed' }, '휴가 중') : muted('근무')),
    ],
    fields: (e) => [
      { name: 'name', label: '이름', required: true },
      { name: 'departmentId', label: '부서', kind: 'select', required: true,
        options: [...(e?.departmentId == null ? [['', '선택']] : []), ...departmentOptions()] },
      { name: 'salary', label: '연봉', kind: 'number', required: true, min: 1, max: 99999999, step: 100000,
        wide: true, hint: '원 · 1~99,999,999' },
    ],
    note: (e) => (e && String(e.employeeId) === me?.id ? '본인 부서는 변경 불가' : ''),
    stats: (list) => [
      `직원 ${list.length}명`,
      list.some((e) => e.onLeave) && `오늘 휴가 ${list.filter((e) => e.onLeave).length}명`,
    ],
    done: (e, created) => `${created ? '등록' : '수정'} 완료: ${e.name} (${e.employeeId})`,
  },
  vacations: {
    noun: '휴가',
    path: '/api/staff/hr/vacations',
    idKey: 'vacationId',
    columns: ['직원', '기간', '일수', '사유', '상태'],
    list: () => vacations,
    row: (v) => [
      el('td', { class: 'title' }, v.employeeName, muted(` ${v.employeeId}`)),
      el('td', { class: 'mono nowrap' }, v.startDate === v.endDate ? dateText(v.startDate)
        : `${dateText(v.startDate)} ~ ${dateText(v.endDate)}`),
      el('td', { class: 'num' }, `${v.days}일`),
      el('td', {}, v.reason ?? muted('—')),
      el('td', {}, el('span', { class: `badge ${VACATION_BADGE[v.status]}` }, v.statusLabel)),
    ],
    action: (v) => el('button', { type: 'button', class: 'btn small', onclick: () => removeVacation(v) }, '삭제'),
    fields: () => [
      { name: 'employeeId', label: '직원', kind: 'select', required: true, wide: true,
        options: [['', '선택'], ...data.employees.map((e) => [e.employeeId, employeeLabel(e)])] },
      { name: 'startDate', label: '시작일', kind: 'date', required: true },
      { name: 'endDate', label: '종료일', kind: 'date', required: true, hint: '하루면 시작일과 같게' },
      { name: 'reason', label: '사유', required: true, list: 'reasons', wide: true, placeholder: '예: 연차',
        hint: '일수는 달력 날수 · 한 번에 30일까지 · 지난 휴가도 기록' },
    ],
    note: () => '',
    stats: (list) => [
      `휴가 ${list.length}건`,
      list.some((v) => v.status === 'PLANNED') && `예정 ${list.filter((v) => v.status === 'PLANNED').length}건`,
    ],
    done: (v) => `등록 완료: ${v.employeeName} ${v.days}일 (${v.reason})`,
  },
  departments: {
    noun: '부서',
    path: '/api/staff/hr/departments',
    idKey: 'departmentId',
    columns: ['번호', '부서명', '위치', '인원', '권한'],
    list: () => data.departments,
    row: (d) => [
      el('td', { class: 'mono' }, d.departmentId),
      el('td', { class: 'title' }, d.name),
      el('td', {}, d.location ?? muted('—')),
      el('td', { class: 'num' }, `${d.headcount}명`),
      el('td', {}, d.hrAccess ? el('span', { class: 'badge badge-available' }, '인사 권한') : muted('—')),
    ],
    fields: () => [
      { name: 'name', label: '부서명', required: true, placeholder: '예: 시설운영과' },
      { name: 'location', label: '위치', placeholder: '예: 지하 1층' },
    ],
    note: (d) => (d?.hrAccess ? '인사 권한은 이 화면에서 변경 불가' : ''),
    stats: (list) => [`부서 ${list.length}`],
    done: (d, created) => `${created ? '등록' : '수정'} 완료: ${d.name}`,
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
  const list = t.list();
  head.replaceChildren(...t.columns.map((c) => el('th', { scope: 'col' }, c)),
    el('th', { scope: 'col' }, el('span', { class: 'visually-hidden' }, '처리')));
  rows.replaceChildren(...list.map((item) => el('tr', { class: item[t.idKey] === highlightId ? 'highlight' : null },
    ...t.row(item),
    el('td', { class: 'actions' }, t.action ? t.action(item)
      : el('button', { type: 'button', class: 'btn small', onclick: () => openEdit(item) }, '수정')))));
  stats.replaceChildren(...t.stats(list).filter(Boolean)
    .map((text, i) => el('span', { class: i === 0 ? 'stat total' : 'stat' }, text)));
  showMessage(list.length === 0 ? `${t.noun} 기록 없음` : '');
  addButton.textContent = `${t.noun} 등록`;
  whoBox.hidden = tab !== 'vacations';
  if (highlightId != null) rows.querySelector('.highlight')?.scrollIntoView({ block: 'center' });
}

function showError(e) {
  stats.textContent = '';
  head.replaceChildren();
  rows.replaceChildren();
  document.querySelector('.admin-toolbar').hidden = true;
  showMessage(e.code === 'HR_ONLY' ? '인사 권한 부서(행정지원과) 전용 화면입니다.' : e.message);
}

async function load(highlightId) {
  try {
    data = await api.get('/api/staff/hr/staff');
    const chosen = who.value;
    who.replaceChildren(el('option', { value: '' }, '전체 직원'),
      ...data.employees.map((e) => el('option', { value: e.employeeId, selected: String(e.employeeId) === chosen },
        employeeLabel(e))));
    vacations = await api.get('/api/staff/hr/vacations', { employee: who.value });
    render(highlightId);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    showError(e);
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
  const values = item ?? (tab === 'vacations' && who.value ? { employeeId: who.value } : null);
  $('edit-fields').replaceChildren(...t.fields(item).map((f) => field(f, values?.[f.name])));
  dialog.showModal();
  form.querySelector('input, select')?.focus();
}

async function submitEdit(event) {
  event.preventDefault();
  const t = TABS[tab];
  const body = readFields(form, t.fields(editing));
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

async function removeVacation(v) {
  const period = v.startDate === v.endDate ? v.startDate : `${v.startDate} ~ ${v.endDate}`;
  if (!confirm(`${v.employeeName} ${period} ${v.reason ?? ''} 휴가 기록을 삭제할까요?`)) return;
  try {
    await api.del('/api/staff/hr/vacation', { id: v.vacationId });
    showToast(`삭제 완료: ${v.employeeName} ${period}`);
    await load();
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    showToast(e.message);
  }
}

for (const s of segs) s.addEventListener('click', () => select(s.dataset.tab));
who.addEventListener('change', () => load());
addButton.addEventListener('click', () => openEdit());
form.addEventListener('submit', submitEdit);
$('cancel-edit').addEventListener('click', () => dialog.close());

try {
  me = await api.get('/api/auth/me');
} catch {
  me = null;
}
await load();
