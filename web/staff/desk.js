import { api } from '/common/api.js';
import { el } from '/common/dom.js';
import { monthDay, shortDate } from '/common/loan.js';
import { redirectIfUnauthorized } from '/staff/shell.js';
import { ddayBadge, memberCard, returnSummary } from '/staff/loan-ui.js';

const $ = (id) => document.getElementById(id);
const memberInput = $('member-id');
const memberBox = $('member-box');
const memberMessage = $('member-message');
const lendInput = $('lend-book');
const returnInput = $('return-book');
const log = $('log');
const toast = $('toast');

let currentMemberId = null;

function showToast(text) {
  toast.textContent = text;
  toast.hidden = false;
  clearTimeout(showToast.timer);
  showToast.timer = setTimeout(() => { toast.hidden = true; }, 3000);
}

/** 처리 결과를 오른쪽 기록에 맨 위로 쌓는다. */
function addLog(text, kind = 'ok') {
  const time = new Date().toLocaleTimeString('ko-KR', { hour: '2-digit', minute: '2-digit' });
  log.prepend(el('li', { class: `log-${kind}` }, el('time', {}, time), text));
  $('log-empty').hidden = true;
}

function showMemberError(text) {
  memberMessage.textContent = text;
  memberMessage.hidden = !text;
}

/** 처리 중 오류: 로그인 문제면 이동, 아니면 기록에 남기고 true */
function handle(e) {
  if (redirectIfUnauthorized(e)) return;
  addLog(e.message, 'error');
  showToast(e.message);
}

function loanRow(loan, policy) {
  const renewable = loan.daysLeft >= 0 && loan.renewCount < policy.maxRenewals;
  return el('tr', { class: loan.daysLeft < 0 ? 'late' : null },
    el('td', { class: 'mono' }, loan.bookId),
    el('td', { class: 'title' }, loan.title ?? '—'),
    el('td', {}, shortDate(loan.dueDate)),
    el('td', {}, ddayBadge(loan.daysLeft)),
    el('td', {}, `${loan.renewCount}/${policy.maxRenewals}`),
    el('td', { class: 'actions' },
      el('button', { type: 'button', class: 'btn small', disabled: !renewable, onclick: () => renew(loan.bookId) }, '연장'),
      el('button', { type: 'button', class: 'btn small', onclick: () => giveBack(loan.bookId) }, '반납')));
}

async function loadMember(id) {
  showMemberError('');
  try {
    const detail = await api.get('/api/staff/member', { id });
    currentMemberId = detail.member.memberId;
    memberInput.value = currentMemberId;
    $('member-card').replaceChildren(...memberCard(detail));
    $('member-loans').replaceChildren(...detail.loans.map((l) => loanRow(l, detail.policy)));
    $('member-loans-empty').hidden = detail.loans.length > 0;
    $('lend-button').title = detail.borrowCheck === 'OK' ? '' : `${detail.borrowCheckLabel}: 대출 시 거절됨`;
    memberBox.hidden = false;
    history.replaceState(null, '', `?member=${encodeURIComponent(currentMemberId)}`);
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    currentMemberId = null;
    memberBox.hidden = true;
    showMemberError(e.message);
  }
}

async function refresh() {
  await Promise.all([currentMemberId ? loadMember(currentMemberId) : null, loadOverdue()]);
}

async function lend(event) {
  event.preventDefault();
  const bookId = lendInput.value.trim();
  if (!currentMemberId || !bookId) return;
  try {
    const loan = await api.post('/api/staff/loans', { memberId: currentMemberId, bookId });
    addLog(`${loan.bookId} 「${loan.title}」 대출 · ${loan.memberName}(${loan.memberId}) · 반납 예정 ${monthDay(loan.dueDate)}`);
    showToast(`대출 완료: ${loan.bookId}`);
    lendInput.value = '';
    await refresh();
  } catch (e) {
    handle(e);
  }
  lendInput.focus();
}

async function renew(bookId) {
  try {
    const loan = await api.post('/api/staff/renewals', { bookId });
    addLog(`${loan.bookId} 「${loan.title}」 연장 · 반납 예정 ${monthDay(loan.dueDate)} (${loan.renewCount}회)`);
    showToast(`연장 완료: ${loan.bookId}`);
    await refresh();
  } catch (e) {
    handle(e);
  }
}

async function giveBack(bookId) {
  try {
    const r = await api.post('/api/staff/returns', { bookId });
    addLog(returnSummary(r), r.overdueDays > 0 ? 'warn' : 'ok');
    showToast(r.overdueDays > 0 ? `반납 완료 · 연체 ${r.overdueDays}일` : `반납 완료: ${r.bookId}`);
    await refresh();
    return true;
  } catch (e) {
    handle(e);
    return false;
  }
}

async function loadOverdue() {
  try {
    const list = await api.get('/api/staff/overdue');
    $('overdue-count').textContent = `${list.length}건`;
    $('overdue-rows').replaceChildren(...list.map((loan) => el('tr', {},
      el('td', { class: 'mono' }, loan.bookId),
      el('td', { class: 'title' }, loan.title ?? '—'),
      el('td', {}, el('button', { type: 'button', class: 'link', onclick: () => loadMember(loan.memberId) },
        `${loan.memberName ?? ''} (${loan.memberId})`)),
      el('td', {}, shortDate(loan.dueDate)),
      el('td', {}, el('span', { class: 'badge dday-late' }, `${-loan.daysLeft}일`)),
      el('td', { class: 'actions' },
        el('button', { type: 'button', class: 'btn small', onclick: () => giveBack(loan.bookId) }, '반납')))));
    $('overdue-empty').hidden = list.length > 0;
  } catch (e) {
    if (redirectIfUnauthorized(e)) return;
    $('overdue-count').textContent = '';
    $('overdue-empty').textContent = e.message;
    $('overdue-empty').hidden = false;
  }
}

$('member-form').addEventListener('submit', (event) => {
  event.preventDefault();
  const id = memberInput.value.trim();
  if (id) loadMember(id);
});
$('lend-form').addEventListener('submit', lend);
$('return-form').addEventListener('submit', async (event) => {
  event.preventDefault();
  const bookId = returnInput.value.trim();
  if (!bookId) return;
  if (await giveBack(bookId)) returnInput.value = '';
  returnInput.focus();
});

const start = new URLSearchParams(location.search).get('member');
if (start) loadMember(start);
loadOverdue();
memberInput.focus();
