// 직원 사이트 공통: 왼쪽 메뉴의 로그인 정보, 로그아웃, 권한 오류 처리.
import { api } from '/common/api.js';
import { el } from '/common/dom.js';

const LOGIN = '/login.html?next=%2Fstaff%2F';

/**
 * API 가 401(로그인 필요)·403(직원 아님)으로 답하면 로그인 화면으로 보낸다. 처리했으면 true.
 * 인사 권한 없음(HR_ONLY)은 직원이 맞으므로 보내지 않고 화면이 메시지를 보여 준다.
 */
export function redirectIfUnauthorized(error) {
  if (error?.code === 'HR_ONLY') return false;
  if (error?.status === 401 || error?.status === 403) {
    location.href = error.status === 403 ? `${LOGIN}&reason=forbidden` : LOGIN;
    return true;
  }
  return false;
}

async function logout() {
  try {
    await api.post('/api/auth/logout', {});
  } finally {
    location.href = '/login.html';
  }
}

const box = document.getElementById('staff-user');
try {
  const me = await api.get('/api/auth/me');
  if (!me || me.role !== 'STAFF') {
    redirectIfUnauthorized({ status: me ? 403 : 401 });
  } else {
    box.replaceChildren(
      el('div', { class: 'staff-name' }, me.name),
      el('div', { class: 'staff-dept' }, [me.department, `직원 번호 ${me.id}`].filter(Boolean).join(' · ')),
      el('button', { type: 'button', class: 'logout', onclick: logout }, '로그아웃'),
    );
    // 인사 메뉴는 인사 권한 부서에만 보인다(권한은 API 가 요청마다 다시 확인).
    for (const item of document.querySelectorAll('.nav-hr')) item.hidden = !me.hr;
  }
} catch {
  // 로그인 정보를 못 불러와도 화면은 그대로 둔다. API 오류는 각 화면이 보여 준다.
}
