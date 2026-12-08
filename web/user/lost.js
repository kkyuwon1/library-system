// 분실물: 보관 중인 습득물 조회 (종류·습득 장소 검색).
import { api } from '/common/api.js';
import { el } from '/common/dom.js';

const $ = (id) => document.getElementById(id);
const form = $('lost-search');
const input = $('lost-q');
const rows = $('lost-rows');
const summary = $('lost-summary');
const empty = $('lost-empty');

const dateText = (iso) => (iso ? iso.replaceAll('-', '.') : '—');

async function load() {
  const q = input.value.trim();
  try {
    const items = await api.get('/api/user/lost-items', q ? { q } : undefined);
    rows.replaceChildren(...items.map((i) => el('tr', {},
      el('td', {}, dateText(i.foundDate)), el('td', {}, i.type), el('td', {}, i.foundLocation))));
    summary.textContent = q ? `"${q}" 보관 중 ${items.length}건` : `보관 중 ${items.length}건`;
    empty.textContent = q ? '검색 결과 없음 · 안내데스크에 문의해 주세요.' : '보관 중인 습득물 없음';
    empty.hidden = items.length > 0;
  } catch (e) {
    summary.textContent = '';
    rows.replaceChildren();
    empty.textContent = e.message;
    empty.hidden = false;
  }
}

form.addEventListener('submit', (event) => {
  event.preventDefault();
  const q = input.value.trim();
  history.replaceState(null, '', q ? `?q=${encodeURIComponent(q)}` : location.pathname);
  load();
});

input.value = new URLSearchParams(location.search).get('q') ?? '';
await load();
