import { api } from '/common/api.js';
import { el, statusBadge } from '/common/dom.js';
import { shortDate } from '/common/loan.js';
import { redirectIfUnauthorized } from '/staff/shell.js';
import { ddayBadge } from '/staff/loan-ui.js';

const $ = (id) => document.getElementById(id);
const searchForm = $('search-form');
const q = $('q');
const genreSelect = $('genre');
const rows = $('rows');
const stats = $('stats');
const message = $('message');
const dialog = $('register-dialog');
const registerForm = $('register-form');
const registerTitle = $('register-title');
const registerError = $('register-error');
const submitButton = $('submit-register');
const detailDialog = $('detail-dialog');
const detailError = $('detail-error');
const statusSelect = $('status-select');
const statusReason = $('status-reason');
const toast = $('toast');

const STATUS_ORDER = [
  ['AVAILABLE', '대출 가능'],
  ['BORROWED', '대출 중'],
  ['UNBORROWABLE', '대출 불가'],
  ['LOST', '분실'],
];

/** 등록 창이 지금 고치고 있는 도서ID. 신규 등록이면 null. */
let editing = null;
/** 상세 창에 띄운 도서 (BookDetailView) */
let shown = null;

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

function renderStats(books) {
  const count = (status) => books.filter((b) => b.status === status).length;
  stats.replaceChildren(
    el('span', { class: 'stat total' }, `${books.length}권`),
    ...STATUS_ORDER.map(([status, label]) =>
      el('span', { class: `stat stat-${status.toLowerCase()}` }, `${label} ${count(status)}`)),
  );
}

function row(b, highlightId) {
  const dash = (v) => v ?? '—';
  return el('tr', {
    class: ['clickable', b.bookId === highlightId ? 'highlight' : null].filter(Boolean).join(' '),
    tabindex: '0',
    dataset: { id: b.bookId },
    onclick: () => openDetail(b.bookId),
    onkeydown: (e) => { if (e.key === 'Enter') openDetail(b.bookId); },
  },
  el('td', { class: 'mono' }, b.bookId),
  el('td', { class: 'title' }, dash(b.title)),
  el('td', {}, dash(b.author)),
  el('td', {}, dash(b.publisher)),
  el('td', {}, dash(b.genreName)),
  el('td', { class: 'mono' }, dash(b.isbn)),
  el('td', {}, dash(b.storageRoom)),
  el('td', {}, statusBadge(b)));
}

async function load(highlightId) {
  showMessage('');
  stats.textContent = '불러오는 중…';
  try {
    const books = await api.get('/api/staff/books', { q: q.value.trim(), genre: genreSelect.value });
    renderStats(books);
    rows.replaceChildren(...books.map((b) => row(b, highlightId)));
    if (books.length === 0) showMessage('조건에 맞는 도서 없음');
    if (highlightId) rows.querySelector('.highlight')?.scrollIntoView({ block: 'center' });
    fillRoomList(books);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    stats.textContent = '';
    rows.replaceChildren();
    showMessage(e.message);
  }
}

function fillRoomList(books) {
  const rooms = [...new Set(books.map((b) => b.storageRoom).filter(Boolean))].sort();
  $('room-list').replaceChildren(...rooms.map((r) => el('option', { value: r })));
}

async function loadGenres() {
  try {
    const genres = await api.get('/api/staff/genres');
    const options = () => genres.map((g) => el('option', { value: g.genreId }, g.genreName));
    genreSelect.append(...options());
    registerForm.elements.genreId.append(...options());
  } catch {
    // 장르를 못 불러와도 검색과 등록(장르 없이)은 할 수 있다.
  }
}

// ---------- 등록·수정 ----------

/**
 * 등록 창 열기. book 을 주면 그 도서를 고치는 창, prefill 을 주면 그 값으로 채운 신규 등록 창.
 */
function openRegister({ book = null, classification = '', prefill = {} } = {}) {
  editing = book?.bookId ?? null;
  registerForm.reset();
  registerError.hidden = true;
  const f = registerForm.elements;
  registerTitle.textContent = editing ? '도서 정보 수정' : '신규 도서 등록';
  submitButton.textContent = editing ? '저장' : '등록';
  f.bookId.readOnly = Boolean(editing);
  $('donor-field').hidden = Boolean(editing);
  const values = book
    ? { ...book, genreId: book.genreId ?? '', classification: classification ?? '' }
    : prefill;
  for (const name of ['bookId', 'isbn', 'title', 'author', 'publisher', 'storageRoom', 'genreId', 'classification']) {
    if (values[name] != null) f[name].value = values[name];
  }
  dialog.showModal();
  (editing ? f.title : f.bookId).focus();
}

async function submitRegister(event) {
  event.preventDefault();
  const f = registerForm.elements;
  const body = {
    bookId: f.bookId.value,
    isbn: f.isbn.value,
    title: f.title.value,
    author: f.author.value,
    publisher: f.publisher.value,
    storageRoom: f.storageRoom.value,
    genreId: f.genreId.value ? Number(f.genreId.value) : null,
    classification: f.classification.value,
    donorId: editing ? null : f.donorId.value,
  };
  registerError.hidden = true;
  submitButton.disabled = true;
  try {
    const book = editing ? await api.put('/api/staff/book', body) : await api.post('/api/staff/books', body);
    dialog.close();
    showToast(`${editing ? '수정' : '등록'} 완료: ${book.bookId} 「${book.title}」`);
    if (!editing) {
      q.value = '';
      genreSelect.value = '';
    }
    await load(book.bookId);
    if (editing) await openDetail(book.bookId);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    registerError.textContent = e.message;
    registerError.hidden = false;
  } finally {
    submitButton.disabled = false;
  }
}

// ---------- 상세 ----------

function info(label, ...value) {
  const shownValue = value.filter((v) => v !== null && v !== undefined && v !== '');
  return [el('dt', {}, label), el('dd', {}, ...(shownValue.length ? shownValue : ['—']))];
}

function statusInfo(d) {
  const parts = [statusBadge(d.book)];
  if (d.statusReason) parts.push(` ${d.statusReason}`);
  if (d.lostDate) parts.push(` ${shortDate(d.lostDate)} 분실`);
  return parts;
}

function loanInfo(loan) {
  if (!loan) return [];
  return [`${loan.memberName ?? ''}(${loan.memberId}) · ${shortDate(loan.dueDate)} 반납 예정 `, ddayBadge(loan.daysLeft)];
}

function donationInfo(d) {
  if (!d) return [];
  return [`${d.donorName ?? ''}(${d.donorId})`, d.donationDate ? ` · ${shortDate(d.donationDate)}` : ''];
}

function renderDetail(d) {
  const b = d.book;
  $('detail-title').textContent = b.title;
  $('detail-sub').textContent = [b.bookId, b.author, b.publisher].filter(Boolean).join(' · ');
  $('detail-info').replaceChildren(
    ...info('상태', ...statusInfo(d)),
    ...info('장르', b.genreName),
    ...info('분류', d.classification),
    ...info('자료실', b.storageRoom),
    ...info('ISBN', b.isbn),
    ...info('재고', `같은 도서 ${d.sameTitleTotal}권 · 대출 가능 ${d.sameTitleAvailable}권`),
    ...info('누적 대출', `${d.loanCount}회`),
    ...info('대출자', ...loanInfo(d.loan)),
    ...info('기증', ...donationInfo(d.donation)),
  );

  const onLoan = b.status === 'BORROWED';
  statusSelect.value = onLoan ? 'AVAILABLE' : b.status;
  statusSelect.disabled = onLoan;
  $('apply-status').disabled = onLoan;
  statusReason.value = d.statusReason ?? '';
  statusReason.hidden = statusSelect.value !== 'UNBORROWABLE';
  const note = $('status-note');
  note.textContent = onLoan ? '대출 중 · 반납 후 변경 가능' : '';
  note.hidden = !onLoan;

  renderPick(d);
}

function renderPick(d) {
  const r = d.recommendation;
  const box = $('pick-box');
  if (r) {
    box.replaceChildren(el('div', { class: 'pick-card' },
      el('div', {},
        el('div', { class: 'pick-comment' }, r.comment || '(한 줄 평 없음)'),
        el('div', { class: 'member-sub' }, `${r.employeeName ?? r.employeeId} · ${shortDate(r.recommendDate)}`)),
      el('button', { type: 'button', class: 'btn small', onclick: removePick }, '추천 해제')));
    return;
  }
  if (d.book.status === 'LOST') {
    box.replaceChildren(el('p', { class: 'note' }, '분실 도서는 추천 불가'));
    return;
  }
  const comment = el('input', { id: 'pick-comment', maxlength: '100', placeholder: '한 줄 평 (100자 이내)' });
  box.replaceChildren(el('div', { class: 'inline-form' },
    el('label', { class: 'visually-hidden', for: 'pick-comment' }, '한 줄 평'),
    comment,
    el('button', { type: 'button', class: 'btn', onclick: () => addPick(comment.value) }, '추천')));
}

async function openDetail(bookId) {
  detailError.hidden = true;
  try {
    const d = await api.get('/api/staff/book', { id: bookId });
    shown = d;
    renderDetail(d);
    if (!detailDialog.open) detailDialog.showModal();
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    showToast(e.message);
  }
}

/** 상세 창 안의 동작 공통: 실행 → 알림 → 목록·상세 새로 고침, 실패하면 창 안에 오류 표시 */
async function act(run, doneText) {
  detailError.hidden = true;
  try {
    await run();
    showToast(doneText);
    const id = shown.book.bookId;
    await load(id);
    await openDetail(id);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    detailError.textContent = e.message;
    detailError.hidden = false;
  }
}

function applyStatus() {
  const status = statusSelect.value;
  const label = statusSelect.selectedOptions[0].textContent;
  act(() => api.post('/api/staff/book/status', {
    bookId: shown.book.bookId,
    status,
    reason: status === 'UNBORROWABLE' ? statusReason.value : null,
  }), `상태 변경: ${label}`);
}

function addPick(comment) {
  act(() => api.post('/api/staff/recommendations', { bookId: shown.book.bookId, comment }), '추천 등록');
}

function removePick() {
  act(() => api.del('/api/staff/recommendation', { bookId: shown.book.bookId }), '추천 해제');
}

// ---------- 이벤트 ----------

searchForm.addEventListener('submit', (event) => {
  event.preventDefault();
  load();
});
genreSelect.addEventListener('change', () => load());
$('reset').addEventListener('click', () => {
  q.value = '';
  genreSelect.value = '';
  load();
});
$('open-register').addEventListener('click', () => openRegister());
$('cancel-register').addEventListener('click', () => dialog.close());
registerForm.addEventListener('submit', submitRegister);
statusSelect.addEventListener('change', () => {
  statusReason.hidden = statusSelect.value !== 'UNBORROWABLE';
  if (!statusReason.hidden) statusReason.focus();
});
$('apply-status').addEventListener('click', applyStatus);
$('edit-from-detail').addEventListener('click', () => {
  detailDialog.close();
  openRegister({ book: shown.book, classification: shown.classification });
});

await loadGenres();
await load();
