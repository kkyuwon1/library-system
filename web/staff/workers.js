// 요원·봉사자(인사 권한 부서 전용): 사회복무요원 등록·수정, 자원봉사자 등록·수정과 활동 기록 추가·삭제.
// 부서는 따로 적지 않고 담당 직원의 부서로 보여 준다.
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
const submitButton = $('submit-edit');
const activityDialog = $('activity-dialog');
const activityForm = $('activity-form');
const activityError = $('activity-error');
const toast = $('toast');
const segs = [...document.querySelectorAll('.seg')];

/** { employees, workers, volunteers } */
let data = null;
let tab = 'workers';
let editing = null;
/** 활동 기록 대화상자의 봉사자 */
let current = null;

const muted = (text) => el('span', { class: 'cell-note' }, text);
const thisYear = new Date().getFullYear();
const dateText = (iso) => {
  if (!iso) return '—';
  const [y, m, d] = iso.split('-');
  return Number(y) === thisYear ? `${m}.${d}` : `${y}.${m}.${d}`;
};
const hoursText = (h) => `${Number.isInteger(h) ? h : h.toFixed(1)}시간`;
const STATUS_BADGE = { SERVING: 'badge-available', SCHEDULED: 'badge-borrowed', DISCHARGED: 'badge-unborrowable' };

function todayIso() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function managerOptions() {
  return [['', '선택'], ...data.employees.map((e) =>
    [e.employeeId, `${e.employeeName} (${e.employeeId}${e.departmentName ? ` · ${e.departmentName}` : ''})`])];
}

const below = (text) => el('div', { class: 'cell-note' }, text);
const nameCell = (name, phone) => el('td', { class: 'title' }, name, below(phone ?? '연락처 없음'));
const managerCell = (name, id, dept) => el('td', { class: 'nowrap' }, name, muted(` ${id}`), below(dept ?? '부서 없음'));

const TABS = {
  workers: {
    noun: '사회복무요원',
    path: '/api/staff/hr/workers',
    columns: ['번호', '이름 · 연락처', '담당 직원', '하루 근무', '복무 기간', '상태'],
    list: () => data.workers,
    row: (w) => [
      el('td', { class: 'mono' }, w.workerId),
      nameCell(w.name, w.phone),
      managerCell(w.employeeName, w.employeeId, w.departmentName),
      el('td', { class: 'num' }, hoursText(w.hours)),
      el('td', { class: 'mono nowrap' }, `${dateText(w.startDate)} ~ ${dateText(w.endDate)}`),
      el('td', {}, el('span', { class: `badge ${STATUS_BADGE[w.status]}` }, w.statusLabel)),
    ],
    fields: () => [
      { name: 'name', label: '이름', required: true },
      { name: 'phone', label: '연락처', placeholder: '010-0000-0000' },
      { name: 'employeeId', label: '담당 직원', kind: 'select', required: true, options: managerOptions() },
      { name: 'hours', label: '하루 근무', kind: 'number', required: true, min: 1, max: 8, step: 0.5,
        hint: '시간 · 1~8, 30분 단위' },
      { name: 'startDate', label: '소집일', kind: 'date', required: true },
      { name: 'endDate', label: '소집 해제일', kind: 'date', required: true },
    ],
    stats: (list) => [
      `사회복무요원 ${list.length}명`,
      `복무 중 ${list.filter((w) => w.status === 'SERVING').length}명`,
    ],
  },
  volunteers: {
    noun: '자원봉사자',
    path: '/api/staff/hr/volunteers',
    columns: ['번호', '이름 · 연락처', '담당 직원', '활동', '누적 시간', '최근 활동'],
    list: () => data.volunteers,
    row: (v) => [
      el('td', { class: 'mono' }, v.workerId),
      nameCell(v.name, v.phone),
      managerCell(v.managerName, v.managerId, v.departmentName),
      el('td', { class: 'num' }, v.activityCount > 0 ? `${v.activityCount}회` : muted('—')),
      el('td', { class: 'num' }, v.activityCount > 0 ? hoursText(v.totalHours) : muted('—')),
      el('td', { class: 'mono' }, dateText(v.lastActivityDate)),
    ],
    fields: () => [
      { name: 'name', label: '이름', required: true },
      { name: 'phone', label: '연락처', placeholder: '010-0000-0000' },
      { name: 'managerId', label: '담당 직원', kind: 'select', required: true, wide: true, options: managerOptions() },
    ],
    stats: (list) => [
      `자원봉사자 ${list.length}명`,
      `누적 ${hoursText(list.reduce((sum, v) => sum + v.totalHours, 0))}`,
    ],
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
  rows.replaceChildren(...list.map((item) => el('tr', { class: item.workerId === highlightId ? 'highlight' : null },
    ...t.row(item),
    el('td', { class: 'actions' },
      tab === 'volunteers' && el('button', { type: 'button', class: 'btn small primary', onclick: () => openActivities(item) }, '활동'),
      el('button', { type: 'button', class: 'btn small', onclick: () => openEdit(item) }, '수정')))));
  stats.replaceChildren(...t.stats(list).map((text, i) => el('span', { class: i === 0 ? 'stat total' : 'stat' }, text)));
  showMessage(list.length === 0 ? `등록된 ${t.noun} 없음` : '');
  addButton.textContent = `${t.noun} 등록`;
  if (highlightId != null) rows.querySelector('.highlight')?.scrollIntoView({ block: 'center' });
}

async function load(highlightId) {
  try {
    data = await api.get('/api/staff/hr/workers');
    render(highlightId);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    stats.textContent = '';
    head.replaceChildren();
    rows.replaceChildren();
    document.querySelector('.admin-toolbar').hidden = true;
    showMessage(e.code === 'HR_ONLY' ? '인사 권한 부서(행정지원과) 전용 화면입니다.' : e.message);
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
  $('edit-title').textContent = item ? `${t.noun} 수정 · ${item.workerId}번` : `${t.noun} 등록`;
  submitButton.textContent = item ? '저장' : '등록';
  $('edit-fields').replaceChildren(...t.fields().map((f) => field(f, item?.[f.name])));
  dialog.showModal();
  form.querySelector('input')?.focus();
}

async function submitEdit(event) {
  event.preventDefault();
  const t = TABS[tab];
  const body = readFields(form, t.fields());
  if (editing) body.workerId = editing.workerId;
  formError.hidden = true;
  submitButton.disabled = true;
  try {
    const saved = editing ? await api.put(t.path, body) : await api.post(t.path, body);
    dialog.close();
    showToast(`${editing ? '수정' : '등록'} 완료: ${saved.name}`);
    await load(saved.workerId);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    formError.textContent = e.message;
    formError.hidden = false;
  } finally {
    submitButton.disabled = false;
  }
}

// ---------- 활동 기록 ----------

const ACTIVITY_FIELDS = [
  { name: 'date', label: '활동일', kind: 'date', required: true, max: todayIso() },
  { name: 'hours', label: '인정 시간', kind: 'number', required: true, min: 0.5, max: 8, step: 0.5,
    hint: '시간 · 30분 단위' },
  { name: 'description', label: '내용', wide: true, placeholder: '예: 서가 정리' },
];

function resetActivityForm() {
  activityForm.reset();
  $('activity-fields').replaceChildren(...ACTIVITY_FIELDS.map((f) =>
    field(f, f.name === 'date' ? todayIso() : null)));
}

async function loadActivities() {
  const list = await api.get('/api/staff/hr/volunteer/activities', { id: current.workerId });
  const total = list.reduce((sum, a) => sum + a.hours, 0);
  $('activity-sub').textContent = `${current.name} (${current.workerId}) · ${list.length}회 · 누적 ${hoursText(total)}`;
  $('activity-rows').replaceChildren(...list.map((a) => el('tr', {},
    el('td', { class: 'mono' }, dateText(a.date)),
    el('td', { class: 'num' }, hoursText(a.hours)),
    el('td', {}, a.description ?? muted('—')),
    el('td', { class: 'actions' },
      el('button', { type: 'button', class: 'btn small', onclick: () => removeActivity(a) }, '삭제')))));
  $('activity-empty').hidden = list.length > 0;
}

async function openActivities(v) {
  current = v;
  activityError.hidden = true;
  $('activity-title').textContent = '활동 기록';
  resetActivityForm();
  try {
    await loadActivities();
    activityDialog.showModal();
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    showToast(e.message);
  }
}

async function addActivity(event) {
  event.preventDefault();
  const body = { ...readFields(activityForm, ACTIVITY_FIELDS), workerId: current.workerId };
  activityError.hidden = true;
  $('submit-activity').disabled = true;
  try {
    const a = await api.post('/api/staff/hr/volunteer/activities', body);
    showToast(`기록 완료: ${current.name} ${dateText(a.date)} ${hoursText(a.hours)}`);
    resetActivityForm();
    await loadActivities();
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    activityError.textContent = e.message;
    activityError.hidden = false;
  } finally {
    $('submit-activity').disabled = false;
  }
}

async function removeActivity(a) {
  if (!confirm(`${current.name} ${a.date} 활동 기록(${hoursText(a.hours)})을 삭제할까요?`)) return;
  try {
    await api.del('/api/staff/hr/volunteer/activity', { id: a.activityId });
    await loadActivities();
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    activityError.textContent = e.message;
    activityError.hidden = false;
  }
}

for (const s of segs) s.addEventListener('click', () => select(s.dataset.tab));
addButton.addEventListener('click', () => openEdit());
form.addEventListener('submit', submitEdit);
$('cancel-edit').addEventListener('click', () => dialog.close());
activityForm.addEventListener('submit', addActivity);
$('close-activity').addEventListener('click', () => activityDialog.close());
activityDialog.addEventListener('close', () => load(current?.workerId));

await load();
