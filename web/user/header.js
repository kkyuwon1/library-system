// 이용자 사이트 머리글의 로그인 상태 표시. 모든 이용자 화면이 불러 쓴다.
import { api } from '/common/api.js';
import { el } from '/common/dom.js';

async function logout() {
  try {
    await api.post('/api/auth/logout', {});
  } finally {
    location.href = '/';
  }
}

export async function currentUser() {
  try {
    return await api.get('/api/auth/me');
  } catch {
    return null;
  }
}

const box = document.getElementById('account');
if (box) {
  const me = await currentUser();
  if (!me) {
    const next = encodeURIComponent(location.pathname + location.search);
    box.replaceChildren(el('a', { class: 'login-link', href: `/login.html?next=${next}` }, '로그인'));
  } else {
    // replaceChildren 은 null 을 "null" 글자로 넣으므로 빈 항목은 걸러낸다.
    box.replaceChildren(...[
      el('span', { class: 'who' }, `${me.name} 님`),
      me.role === 'STAFF' ? el('a', { class: 'staff-link', href: '/staff/' }, '업무 시스템') : null,
      el('button', { type: 'button', class: 'link-button', onclick: logout }, '로그아웃'),
    ].filter(Boolean));
  }
}
