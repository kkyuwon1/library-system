// 희망 도서 처리: 상태별 목록, 반려(사유 필수), 구비 등록(등록하면 트리거가 신청을 구비 완료로 바꾼다).
import { api } from '/common/api.js';
import { el } from '/common/dom.js';
import { shortDate } from '/common/loan.js';
import { redirectIfUnauthorized } from '/staff/shell.js';

const $ = (id) => document.getElementById(id);
const rows = $('rows');
const stats = $('stats');
const message = $('message');
const segs = [...document.querySelectorAll('.seg')];
const rejectDialog = $('reject-dialog');
const rejectForm = $('reject-form');
const rejectError = $('reject-error');
const acquireDialog = $('acquire-dialog');
const acquireForm = $('acquire-form');
const acquireError = $('acquire-error');
const toast = $('toast');

const LABELS = { REQUESTED: '대기', ACQUIRED: '구비', REJECTED: '반려' };

let status = 'REQUESTED';
/** 반려 창에 띄운 신청 */
let target = null;

function showMessage(text) {
  message.textContent = text;
  message.hidden = !text;
}

function showToast(text) {
  toast.textContent = text;
  toast.hidden = false;
  clearTimeout(showToast.timer);
  showToast.timer = setTimeout(() => { toast.hidden = true; }, 3000);
}

function stateCell(r) {
  const badge = el('span', { class: `badge req-${r.status.toLowerCase()}` }, LABELS[r.status] ?? r.status);
  if (r.status === 'ACQUIRED') {
    return [badge, el('span', { class: 'cell-note' }, ` ${r.bookId ?? ''} · ${shortDate(r.processedDate)}`)];
  }
  if (r.status === 'REJECTED') {
    return [badge, el('span', { class: 'cell-note' }, ` ${r.rejectReason ?? ''}`)];
  }
  return [badge];
}

function row(r) {
  const pending = r.status === 'REQUESTED';
  return el('tr', {},
    el('td', { class: 'mono' }, shortDate(r.requestDate)),
    el('td', { class: 'title' }, r.title,
      el('div', { class: 'cell-note' }, [r.author, r.publisher].filter(Boolean).join(' · ') || '—')),
    el('td', {}, `${r.memberName ?? ''}`, el('span', { class: 'cell-note mono' }, ` ${r.memberId}`)),
    el('td', { class: 'state' }, ...stateCell(r)),
    el('td', { class: 'actions' },
      pending && el('button', { type: 'button', class: 'btn small primary', onclick: () => openAcquire(r) }, '구비 등록'),
      pending && el('button', { type: 'button', class: 'btn small', onclick: () => openReject(r) }, '반려')));
}

async function load() {
  showMessage('');
  stats.textContent = '불러오는 중…';
  try {
    const list = await api.get('/api/staff/requests', { status });
    stats.replaceChildren(el('span', { class: 'stat total' }, `${list.length}건`));
    rows.replaceChildren(...list.map(row));
    if (list.length === 0) showMessage(status ? `${LABELS[status]} 신청 없음` : '신청 없음');
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    stats.textContent = '';
    rows.replaceChildren();
    showMessage(e.message);
  }
}

function select(next) {
  status = next;
  for (const s of segs) s.setAttribute('aria-pressed', String(s.dataset.status === next));
  load();
}

// ---------- 반려 ----------

function openReject(r) {
  target = r;
  rejectForm.reset();
  rejectError.hidden = true;
  $('reject-target').textContent = `「${r.title}」 · ${r.memberName ?? ''}(${r.memberId})`;
  rejectDialog.showModal();
  rejectForm.elements.reason.focus();
}

async function submitReject(event) {
  event.preventDefault();
  const button = $('submit-reject');
  rejectError.hidden = true;
  button.disabled = true;
  try {
    await api.post('/api/staff/requests/reject', { requestId: target.requestId, reason: rejectForm.elements.reason.value });
    rejectDialog.close();
    showToast(`반려 완료: 「${target.title}」`);
    await load();
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    rejectError.textContent = e.message;
    rejectError.hidden = false;
  } finally {
    button.disabled = false;
  }
}

// ---------- 구비 등록 ----------

async function loadGenres() {
  try {
    const genres = await api.get('/api/staff/genres');
    acquireForm.elements.genreId.append(...genres.map((g) => el('option', { value: g.genreId }, g.genreName)));
  } catch {
    // 장르 없이도 등록할 수 있다.
  }
}

function openAcquire(r) {
  acquireForm.reset();
  acquireError.hidden = true;
  const f = acquireForm.elements;
  f.title.value = r.title;
  f.author.value = r.author ?? '';
  f.publisher.value = r.publisher ?? '';
  acquireDialog.showModal();
  f.bookId.focus();
}

async function submitAcquire(event) {
  event.preventDefault();
  const f = acquireForm.elements;
  const button = $('submit-acquire');
  acquireError.hidden = true;
  button.disabled = true;
  try {
    const book = await api.post('/api/staff/books', {
      bookId: f.bookId.value,
      isbn: f.isbn.value,
      title: f.title.value,
      author: f.author.value,
      publisher: f.publisher.value,
      storageRoom: f.storageRoom.value,
      genreId: f.genreId.value ? Number(f.genreId.value) : null,
      classification: f.classification.value,
    });
    acquireDialog.close();
    showToast(`구비 등록: ${book.bookId} 「${book.title}」`);
    await load();
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    acquireError.textContent = e.message;
    acquireError.hidden = false;
  } finally {
    button.disabled = false;
  }
}

for (const s of segs) s.addEventListener('click', () => select(s.dataset.status));
rejectForm.addEventListener('submit', submitReject);
$('cancel-reject').addEventListener('click', () => rejectDialog.close());
acquireForm.addEventListener('submit', submitAcquire);
$('cancel-acquire').addEventListener('click', () => acquireDialog.close());

await loadGenres();
await load();
