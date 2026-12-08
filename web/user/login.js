import { api } from '/common/api.js';
import { el } from '/common/dom.js';

const form = document.getElementById('login-form');
const input = document.getElementById('id');
const notice = document.getElementById('notice');
const error = document.getElementById('error');
const submit = document.getElementById('submit');

const params = new URLSearchParams(location.search);

/** 로그인 뒤 돌아갈 곳. 이 사이트 안의 주소만 허용한다. */
function safeNext(value) {
  return value && value.startsWith('/') && !value.startsWith('//') ? value : null;
}

const next = safeNext(params.get('next'));
const wantsStaff = next?.startsWith('/staff');

function show(node, content) {
  node.replaceChildren(...[content].flat());
  node.hidden = false;
}

if (params.get('reason') === 'forbidden') {
  show(notice, '업무 시스템은 직원 전용. 직원번호로 로그인하세요.');
} else if (wantsStaff) {
  show(notice, '업무 시스템: 직원번호로 로그인');
}

form.addEventListener('submit', async (event) => {
  event.preventDefault();
  error.hidden = true;
  submit.disabled = true;
  try {
    const me = await api.post('/api/auth/login', { id: input.value });
    if (wantsStaff && me.role !== 'STAFF') {
      notice.hidden = true;
      show(error, [`${me.name} 님은 회원 계정입니다. 업무 시스템은 직원 전용. `,
        el('a', { href: '/' }, '홈으로')]);
      return;
    }
    location.href = next ?? (me.role === 'STAFF' ? '/staff/' : '/');
  } catch (e) {
    show(error, e.message);
    input.focus();
  } finally {
    submit.disabled = false;
  }
});

input.focus();
