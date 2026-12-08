import { api } from '/common/api.js';
import { el } from '/common/dom.js';
import { dday, monthDay, shortDate } from '/common/loan.js';

const $ = (id) => document.getElementById(id);
const errorBox = $('my-error');
const statusBox = $('my-status');
const loansList = $('loans');
const renewResult = $('renew-result');

function statusCard(my) {
  const { policy } = my;
  const count = my.loans.length;
  let headline;
  let detail;
  if (my.borrowCheck === 'PENALTY') {
    headline = '대출 정지';
    detail = `${monthDay(my.penaltyUntil)}부터 대출 가능`;
  } else if (my.borrowCheck === 'OVERDUE') {
    headline = '연체 도서 있음';
    detail = '연체 도서 반납 후 대출 가능';
  } else if (my.borrowCheck === 'LIMIT') {
    headline = '대출 한도 도달';
    detail = '반납 후 추가 대출 가능';
  } else {
    headline = '대출 가능';
    detail = `${policy.maxBooks - count}권 추가 대출 가능`;
  }
  statusBox.className = `my-status status-${my.borrowCheck.toLowerCase()}`;
  statusBox.replaceChildren(
    el('div', { class: 'my-who' }, el('strong', {}, my.member.memberName), ` 님 · ${my.member.memberId}`),
    el('div', { class: 'my-count' }, el('b', {}, String(count)), ` / ${policy.maxBooks}권`),
    el('div', { class: 'my-state' }, el('strong', {}, headline), el('span', {}, detail)),
    el('p', { class: 'my-rule' },
      `대출 ${policy.loanDays}일 · 연장 ${policy.renewDays}일씩 최대 ${policy.maxRenewals}회 · 연체 시 연체 일수만큼 대출 정지`),
  );
  statusBox.hidden = false;
}

function renewBlockReason(loan, my) {
  if (loan.daysLeft < 0) return '연체 도서 연장 불가';
  if (my.borrowCheck === 'PENALTY') return '대출 정지 중 연장 불가';
  if (loan.renewCount >= my.policy.maxRenewals) return '연장 횟수 소진';
  return null;
}

function loanItem(loan, my) {
  const d = dday(loan.daysLeft);
  const blocked = renewBlockReason(loan, my);
  return el('li', { class: `my-loan ${d.kind}` },
    el('div', { class: 'my-loan-body' },
      el('h3', {}, loan.title ?? '(도서명 없음)'),
      el('p', { class: 'book-meta' },
        `도서ID ${loan.bookId} · 대출 ${shortDate(loan.borrowDate)} · 반납 예정 ${shortDate(loan.dueDate)} · 연장 ${loan.renewCount}/${my.policy.maxRenewals}회`)),
    el('div', { class: 'my-loan-side' },
      el('span', { class: `dday dday-${d.kind}` }, d.text),
      el('button', {
        type: 'button', class: 'renew-button', disabled: Boolean(blocked),
        title: blocked ?? `반납 예정일 ${my.policy.renewDays}일 연장`,
        onclick: () => renew(loan),
      }, blocked ? '연장 불가' : `${my.policy.renewDays}일 연장`)));
}

function historyRow(h) {
  const note = [h.overdueDays > 0 ? `연체 ${h.overdueDays}일` : null, h.renewCount > 0 ? `연장 ${h.renewCount}회` : null]
    .filter(Boolean).join(' · ') || '—';
  return el('tr', { class: h.overdueDays > 0 ? 'late' : null },
    el('td', {}, h.title ?? h.bookId),
    el('td', {}, shortDate(h.borrowDate)),
    el('td', {}, shortDate(h.returnDate)),
    el('td', {}, note));
}

async function renew(loan) {
  renewResult.hidden = true;
  try {
    const updated = await api.post('/api/user/my/renew', { bookId: loan.bookId });
    await load();
    showRenewResult(`「${updated.title}」 반납 예정일 ${monthDay(updated.dueDate)}로 연장`, false);
  } catch (e) {
    showRenewResult(e.message, true);
  }
}

function showRenewResult(text, isError) {
  renewResult.textContent = text;
  renewResult.classList.toggle('error', isError);
  renewResult.hidden = false;
}

const WISH_STATUS = {
  REQUESTED: ['대기', 'wish-requested'],
  ACQUIRED: ['구비 완료', 'wish-acquired'],
  REJECTED: ['반려', 'wish-rejected'],
};

function wishItem(w) {
  const [label, kind] = WISH_STATUS[w.status] ?? [w.status, ''];
  let note = `신청 ${shortDate(w.requestDate)}`;
  if (w.status === 'ACQUIRED') note += ` · 구비 ${shortDate(w.processedDate)} · 도서ID ${w.bookId}`;
  if (w.status === 'REJECTED') note += ` · 사유: ${w.rejectReason ?? '—'}`;
  return el('li', { class: 'wish' },
    el('div', {},
      w.status === 'ACQUIRED'
        ? el('a', { class: 'wish-title', href: `/search.html?q=${encodeURIComponent(w.bookId)}` }, w.title)
        : el('span', { class: 'wish-title' }, w.title),
      el('p', { class: 'book-meta' }, [[w.author, w.publisher].filter(Boolean).join(' · '), note].filter(Boolean).join(' — '))),
    el('span', { class: `wish-badge ${kind}` }, label));
}

async function loadWishes() {
  const list = await api.get('/api/user/my/requests');
  $('wishes').replaceChildren(...list.map(wishItem));
  $('wishes-empty').hidden = list.length > 0;
}

function showWishResult(text, isError) {
  const box = $('wish-result');
  box.textContent = text;
  box.classList.toggle('error', isError);
  box.hidden = false;
}

$('wish-form').addEventListener('submit', async (event) => {
  event.preventDefault();
  const f = event.target.elements;
  const button = $('wish-submit');
  button.disabled = true;
  try {
    const w = await api.post('/api/user/my/requests',
      { title: f.title.value, author: f.author.value, publisher: f.publisher.value });
    event.target.reset();
    showWishResult(`「${w.title}」 신청 완료`, false);
    await loadWishes();
  } catch (e) {
    showWishResult(e.message, true);
  } finally {
    button.disabled = false;
  }
});

async function load() {
  try {
    const my = await api.get('/api/user/my');
    await loadWishes();
    statusCard(my);
    loansList.replaceChildren(...my.loans.map((l) => loanItem(l, my)));
    $('loans-empty').hidden = my.loans.length > 0;
    $('history').replaceChildren(...my.history.map(historyRow));
    $('history-empty').hidden = my.history.length > 0;
  } catch (e) {
    if (e.status === 401) {
      location.href = `/login.html?next=${encodeURIComponent('/my.html')}`;
      return;
    }
    document.querySelectorAll('.my-section').forEach((s) => { s.hidden = true; });
    errorBox.replaceChildren(...(e.status === 403
      ? ['내 서재는 회원 전용. 직원은 ', el('a', { href: '/staff/' }, '업무 시스템'), ' 이용']
      : [e.message]));
    errorBox.hidden = false;
  }
}

load();
