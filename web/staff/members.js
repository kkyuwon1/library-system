import { api } from '/common/api.js';
import { el } from '/common/dom.js';
import { shortDate } from '/common/loan.js';
import { redirectIfUnauthorized } from '/staff/shell.js';
import { ddayBadge, memberCard } from '/staff/loan-ui.js';

const $ = (id) => document.getElementById(id);
const q = $('q');
const filter = $('filter');
const rows = $('rows');
const stats = $('stats');
const message = $('message');
const detailDialog = $('detail-dialog');
const editDialog = $('edit-dialog');
const editForm = $('edit-form');
const editError = $('edit-error');
const submitEdit = $('submit-edit');
const toast = $('toast');

/** 수정 창이 지금 고치고 있는 회원. 신규 등록이면 null. */
let editing = null;
/** 상세 창에 띄운 회원 */
let shown = null;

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

function stateBadge(m) {
  if (m.penaltyUntil) return el('span', { class: 'badge check-penalty' }, `대출 정지 · ${shortDate(m.penaltyUntil)} 해제`);
  if (m.overdueCount > 0) return el('span', { class: 'badge check-overdue' }, '연체 중');
  return '—';
}

function row(m, highlightId) {
  return el('tr', {
    class: ['clickable', m.memberId === highlightId ? 'highlight' : null].filter(Boolean).join(' '),
    tabindex: '0',
    onclick: () => openDetail(m.memberId),
    onkeydown: (e) => { if (e.key === 'Enter') openDetail(m.memberId); },
  },
  el('td', { class: 'mono' }, m.memberId),
  el('td', {}, m.memberName ?? '—'),
  el('td', { class: 'mono' }, m.phoneNumber ?? '—'),
  el('td', { class: 'num' }, m.borrowedCount),
  el('td', { class: 'num' }, m.overdueCount || '—'),
  el('td', {}, stateBadge(m)));
}

async function load(highlightId) {
  showMessage('');
  stats.textContent = '불러오는 중…';
  try {
    const list = await api.get('/api/staff/members', { q: q.value.trim(), filter: filter.value });
    const count = (f) => list.filter(f).length;
    stats.replaceChildren(
      el('span', { class: 'stat total' }, `${list.length}명`),
      el('span', { class: 'stat' }, `대출 중 ${count((m) => m.borrowedCount > 0)}`),
      el('span', { class: 'stat stat-borrowed' }, `연체 ${count((m) => m.overdueCount > 0)}`),
      el('span', { class: 'stat stat-lost' }, `대출 정지 ${count((m) => m.penaltyUntil)}`));
    rows.replaceChildren(...list.map((m) => row(m, highlightId)));
    if (list.length === 0) showMessage('조건에 맞는 회원 없음');
    if (highlightId) rows.querySelector('.highlight')?.scrollIntoView({ block: 'center' });
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    stats.textContent = '';
    rows.replaceChildren();
    showMessage(e.message);
  }
}

async function openDetail(id) {
  try {
    const d = await api.get('/api/staff/member', { id });
    shown = d.member;
    $('detail-card').replaceChildren(...memberCard(d));
    $('to-desk').href = `/staff/desk.html?member=${encodeURIComponent(d.member.memberId)}`;
    $('detail-loans').replaceChildren(...d.loans.map((l) => el('tr', { class: l.daysLeft < 0 ? 'late' : null },
      el('td', { class: 'mono' }, l.bookId),
      el('td', { class: 'title' }, l.title ?? '—'),
      el('td', {}, shortDate(l.borrowDate)),
      el('td', {}, shortDate(l.dueDate)),
      el('td', {}, ddayBadge(l.daysLeft)),
      el('td', {}, `${l.renewCount}/${d.policy.maxRenewals}`))));
    $('detail-loans-empty').hidden = d.loans.length > 0;
    $('detail-history').replaceChildren(...d.history.map((h) => el('tr', {},
      el('td', { class: 'mono' }, h.bookId),
      el('td', { class: 'title' }, h.title ?? '—'),
      el('td', {}, shortDate(h.borrowDate)),
      el('td', {}, shortDate(h.returnDate)),
      el('td', {}, h.overdueDays > 0 ? el('span', { class: 'badge dday-late' }, `${h.overdueDays}일`) : '—'),
      el('td', {}, h.renewCount || '—'))));
    $('detail-history-empty').hidden = d.history.length > 0;
    detailDialog.showModal();
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    showToast(e.message);
  }
}

function openEdit(member) {
  editing = member;
  editForm.reset();
  editError.hidden = true;
  const f = editForm.elements;
  $('edit-title').textContent = member ? '회원 정보 수정' : '신규 회원 등록';
  submitEdit.textContent = member ? '저장' : '등록';
  f.memberId.readOnly = Boolean(member);
  if (member) {
    f.memberId.value = member.memberId;
    f.memberName.value = member.memberName ?? '';
    f.phoneNumber.value = member.phoneNumber ?? '';
  }
  editDialog.showModal();
  (member ? f.memberName : f.memberId).focus();
}

async function submit(event) {
  event.preventDefault();
  const f = editForm.elements;
  const body = { memberId: f.memberId.value, memberName: f.memberName.value, phoneNumber: f.phoneNumber.value };
  editError.hidden = true;
  submitEdit.disabled = true;
  try {
    const saved = editing
      ? await api.put('/api/staff/member', body)
      : await api.post('/api/staff/members', body);
    editDialog.close();
    showToast(`${editing ? '수정' : '등록'} 완료: ${saved.memberId} ${saved.memberName}`);
    if (!editing) {
      q.value = '';
      filter.value = '';
    }
    await load(saved.memberId);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    editError.textContent = e.message;
    editError.hidden = false;
  } finally {
    submitEdit.disabled = false;
  }
}

$('search-form').addEventListener('submit', (event) => {
  event.preventDefault();
  load();
});
filter.addEventListener('change', () => load());
$('reset').addEventListener('click', () => {
  q.value = '';
  filter.value = '';
  load();
});
$('open-register').addEventListener('click', () => openEdit(null));
$('edit-from-detail').addEventListener('click', () => {
  detailDialog.close();
  openEdit(shown);
});
$('cancel-edit').addEventListener('click', () => editDialog.close());
editForm.addEventListener('submit', submit);

load();
