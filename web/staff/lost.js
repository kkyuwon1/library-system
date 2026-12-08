// 분실물 관리: 습득물 등록, 상태별 목록·검색, 수정·처리(반환·처분, 보관 중으로 되돌리기).
import { api } from '/common/api.js';
import { el } from '/common/dom.js';
import { field, readFields } from '/staff/form-fields.js';
import { redirectIfUnauthorized } from '/staff/shell.js';

const $ = (id) => document.getElementById(id);
const rows = $('rows');
const stats = $('stats');
const message = $('message');
const q = $('q');
const dialog = $('edit-dialog');
const form = $('edit-form');
const formError = $('edit-error');
const note = $('edit-note');
const submitButton = $('submit-edit');
const toast = $('toast');
const segs = [...document.querySelectorAll('.seg')];

const LABELS = { KEPT: '보관 중', RETURNED: '반환', DISPOSED: '처분' };
const BADGE = { KEPT: 'badge-available', RETURNED: 'badge-unborrowable', DISPOSED: 'badge-lost' };

let status = 'KEPT';
let editing = null;

const muted = (text) => el('span', { class: 'cell-note' }, text);
const dateText = (iso) => (iso ? iso.replaceAll('-', '.') : '—');

function todayIso() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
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

function fields(item) {
  const list = [
    { name: 'type', label: '종류', required: true, placeholder: '예: 우산' },
    { name: 'foundLocation', label: '습득 장소', required: true, placeholder: '예: 제1열람실' },
    { name: 'foundDate', label: '습득일', kind: 'date', max: todayIso(), hint: '비우면 오늘' },
  ];
  if (item) {
    list.push(
      { name: 'status', label: '처리', kind: 'choice', options: Object.entries(LABELS) },
      { name: 'note', label: '메모', wide: true, placeholder: '예: 본인 확인 후 반환, 경찰서 이관',
        hint: '반환·처분일 때만 저장 · 처리일은 바꾼 날' },
    );
  }
  return list;
}

function row(i, highlightId) {
  return el('tr', { class: i.lostItemId === highlightId ? 'highlight' : null },
    el('td', { class: 'mono' }, i.lostItemId),
    el('td', { class: 'mono' }, dateText(i.foundDate)),
    el('td', { class: 'title' }, i.type),
    el('td', {}, i.foundLocation),
    el('td', { class: 'state' },
      el('span', { class: `badge ${BADGE[i.status]}` }, i.statusLabel),
      i.longKept ? el('span', { class: 'badge badge-borrowed long-kept' }, '30일 경과') : null,
      i.processedDate ? muted(` ${dateText(i.processedDate)}${i.note ? ` · ${i.note}` : ''}`) : null),
    el('td', { class: 'actions' },
      i.status === 'KEPT' && el('button', { type: 'button', class: 'btn small primary', onclick: () => quick(i, 'RETURNED') }, '반환'),
      el('button', { type: 'button', class: 'btn small', onclick: () => openEdit(i) }, i.status === 'KEPT' ? '처리' : '수정')));
}

async function load(highlightId) {
  showMessage('');
  try {
    const query = q.value.trim();
    const list = await api.get('/api/staff/lost-items', { status, ...(query ? { q: query } : {}) });
    rows.replaceChildren(...list.map((i) => row(i, highlightId)));
    const long = list.filter((i) => i.longKept).length;
    stats.replaceChildren(
      el('span', { class: 'stat total' }, `${status ? LABELS[status] : '전체'} ${list.length}건`),
      long > 0 && el('span', { class: 'stat' }, `30일 경과 ${long}건`));
    if (list.length === 0) showMessage(query ? '검색 결과 없음' : `${status ? LABELS[status] : ''} 습득물 없음`.trim());
    if (highlightId != null) rows.querySelector('.highlight')?.scrollIntoView({ block: 'center' });
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    rows.replaceChildren();
    stats.textContent = '';
    showMessage(e.message);
  }
}

function select(next) {
  status = next;
  for (const s of segs) s.setAttribute('aria-pressed', String(s.dataset.status === next));
  load();
}

function openEdit(item = null) {
  editing = item;
  form.reset();
  formError.hidden = true;
  note.hidden = !item?.longKept;
  note.textContent = item?.longKept ? '습득 30일 경과 · 처분 검토' : '';
  $('edit-title').textContent = item ? `습득물 ${item.lostItemId}번` : '습득물 등록';
  submitButton.textContent = item ? '저장' : '등록';
  $('edit-fields').replaceChildren(...fields(item).map((f) => field(f, item?.[f.name])));
  dialog.showModal();
  form.querySelector('input')?.focus();
}

async function save(body, done) {
  const saved = editing || body.lostItemId
    ? await api.put('/api/staff/lost-items', body)
    : await api.post('/api/staff/lost-items', body);
  showToast(done(saved));
  await load(saved.lostItemId);
}

async function submitEdit(event) {
  event.preventDefault();
  const body = readFields(form, fields(editing));
  if (editing) body.lostItemId = editing.lostItemId;
  formError.hidden = true;
  submitButton.disabled = true;
  try {
    await save(body, (i) => `${editing ? '저장' : '등록'} 완료: ${i.lostItemId}번 ${i.type} · ${i.statusLabel}`);
    dialog.close();
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    formError.textContent = e.message;
    formError.hidden = false;
  } finally {
    submitButton.disabled = false;
  }
}

/** 목록에서 바로 반환 처리. */
async function quick(i, next) {
  if (!confirm(`${i.lostItemId}번 ${i.type} · 본인 확인 후 ${LABELS[next]} 처리할까요?`)) return;
  editing = null;
  try {
    await save({ ...i, status: next, note: '본인 확인 후 반환' }, (s) => `${LABELS[next]} 처리: ${s.lostItemId}번 ${s.type}`);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    showToast(e.message);
  }
}

for (const s of segs) s.addEventListener('click', () => select(s.dataset.status));
$('search-form').addEventListener('submit', (event) => {
  event.preventDefault();
  load();
});
$('add').addEventListener('click', () => openEdit());
form.addEventListener('submit', submitEdit);
$('cancel-edit').addEventListener('click', () => dialog.close());

await load();
