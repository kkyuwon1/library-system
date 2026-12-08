// 대출·반납 데스크와 회원 관리가 함께 쓰는 화면 조각.
import { el } from '/common/dom.js';
import { dday, monthDay, shortDate } from '/common/loan.js';

/** 대출 가능 여부 배지. check: OK / PENALTY / OVERDUE / LIMIT */
export function checkBadge(check, label, penaltyUntil) {
  const text = check === 'PENALTY' && penaltyUntil ? `${label} · ${shortDate(penaltyUntil)} 해제` : label;
  return el('span', { class: `badge check-${check.toLowerCase()}` }, text);
}

/** 반납 예정일까지 남은 날 배지 */
export function ddayBadge(daysLeft) {
  const d = dday(daysLeft);
  return el('span', { class: `badge dday-${d.kind}` }, d.text);
}

/** 회원 상세(MemberDetailView) 머리 카드 */
export function memberCard(detail) {
  const m = detail.member;
  return [
    el('div', { class: 'member-main' },
      el('div', { class: 'member-name' }, m.memberName ?? '(이름 없음)', el('span', { class: 'mono' }, m.memberId)),
      el('div', { class: 'member-sub' }, m.phoneNumber ?? '연락처 없음')),
    el('div', { class: 'member-state' },
      checkBadge(detail.borrowCheck, detail.borrowCheckLabel, detail.penaltyUntil),
      el('span', { class: 'member-count' }, `대출 ${detail.loans.length}/${detail.policy.maxBooks}권`)),
  ];
}

/** 반납 결과(ReturnResult) 한 줄 요약 */
export function returnSummary(r) {
  const parts = [`${r.bookId} 「${r.title ?? ''}」 반납`];
  if (r.memberName) parts.push(`${r.memberName}(${r.memberId})`);
  if (r.overdueDays > 0) {
    parts.push(`연체 ${r.overdueDays}일`);
    if (r.penaltyUntil) parts.push(`${monthDay(r.penaltyUntil)}부터 대출 가능`);
  }
  return parts.join(' · ');
}
