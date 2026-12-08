// 이용자 사이트 공통: 화면 오른쪽 가장자리의 'FAQ' 탭과, 누르면 옆에서 열리는 질문 패널.
import { el } from '/common/dom.js';

const QUESTIONS = [
  ['대출 한도·기간', '1인 2권, 14일.'],
  ['대출 연장', '7일씩 최대 2회. 연체 중이거나 대출 정지 중이면 불가.'],
  ['연체 시', '연체 일수만큼 대출 정지.'],
  ['자료 상태', el('dl', { class: 'faq-status' },
    el('dt', {}, el('span', { class: 'badge badge-available' }, '대출 가능')), el('dd', {}, '즉시 대출'),
    el('dt', {}, el('span', { class: 'badge badge-borrowed' }, '대출 중')), el('dd', {}, '반납 후 대출'),
    el('dt', {}, el('span', { class: 'badge badge-unborrowable' }, '대출 불가')), el('dd', {}, '관내 열람만'),
    el('dt', {}, el('span', { class: 'badge badge-lost' }, '분실')), el('dd', {}, '열람 불가'))],
];

const panel = el('dialog', { class: 'faq-drawer', 'aria-labelledby': 'faq-title' },
  el('div', { class: 'faq-body' },
    el('div', { class: 'faq-head' },
      el('h2', { id: 'faq-title' }, '자주 묻는 질문'),
      el('button', { type: 'button', class: 'faq-close', 'aria-label': '닫기', onclick: () => panel.close() }, '×')),
    ...QUESTIONS.map(([q, a]) =>
      el('details', {}, el('summary', {}, q), a instanceof Node ? a : el('p', {}, a))),
    el('p', { class: 'faq-foot' }, '기타 문의: 안내데스크')));

// 패널 바깥(어두운 부분)을 누르면 닫힌다. 패널 안쪽은 .faq-body 가 꽉 채우므로 대상이 panel 이 아니다.
panel.addEventListener('click', (event) => {
  if (event.target === panel) panel.close();
});

const tab = el('button', { type: 'button', class: 'faq-tab', 'aria-haspopup': 'dialog', onclick: () => panel.showModal() }, 'FAQ');

document.body.append(tab, panel);
