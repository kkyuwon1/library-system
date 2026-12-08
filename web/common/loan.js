// 대출 화면 공통 도우미 (이용자 내 서재, 직원 데스크·회원 관리).

/** "2026-12-04" → "12.4" */
export function shortDate(iso) {
  if (!iso) return '—';
  const [, m, d] = iso.split('-');
  return `${Number(m)}.${Number(d)}`;
}

/** "2026-12-04" → "12월 4일" */
export function monthDay(iso) {
  if (!iso) return '';
  const [, m, d] = iso.split('-');
  return `${Number(m)}월 ${Number(d)}일`;
}

/** 남은 날수 → 표시 글자와 종류. 종류는 ok / soon(3일 이내) / today / late */
export function dday(daysLeft) {
  if (daysLeft < 0) return { text: `연체 ${-daysLeft}일`, kind: 'late' };
  if (daysLeft === 0) return { text: 'D-day', kind: 'today' };
  return { text: `D-${daysLeft}`, kind: daysLeft <= 3 ? 'soon' : 'ok' };
}
