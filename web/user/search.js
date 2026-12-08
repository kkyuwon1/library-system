import { api } from '/common/api.js';
import { el, statusBadge } from '/common/dom.js';

const form = document.getElementById('search-form');
const input = document.getElementById('q');
const filter = document.getElementById('genre-filter');
const summary = document.getElementById('summary');
const results = document.getElementById('results');
const message = document.getElementById('message');

let genres = [];

/** 주소창의 검색 조건 */
function readUrl() {
  const p = new URLSearchParams(location.search);
  return { q: p.get('q') ?? '', genre: p.get('genre') ?? '' };
}

function writeUrl({ q, genre }) {
  const p = new URLSearchParams();
  if (q) p.set('q', q);
  if (genre) p.set('genre', genre);
  const query = p.toString();
  history.pushState(null, '', query ? `?${query}` : location.pathname);
}

function renderFilter(selected) {
  const option = (value, label) =>
    el('li', {},
      el('label', { class: 'filter-option' },
        el('input', { type: 'radio', name: 'genre', value, checked: value === selected }),
        label));
  filter.replaceChildren(option('', '전체'), ...genres.map((g) => option(String(g.genreId), g.genreName)));
}

function showMessage(text) {
  message.textContent = text;
  message.hidden = !text;
}

function bookItem(b) {
  const meta = [b.genreName, b.storageRoom, b.isbn && `ISBN ${b.isbn}`, `도서ID ${b.bookId}`].filter(Boolean);
  return el('li', { class: 'book' },
    el('div', { class: 'book-body' },
      el('h3', { class: 'book-title' }, b.title ?? '(도서명 없음)'),
      el('p', { class: 'book-byline' }, [b.author, b.publisher].filter(Boolean).join(' · ') || '저자 미상'),
      el('p', { class: 'book-meta' }, meta.join(' · '))),
    statusBadge(b));
}

async function search() {
  const { q, genre } = readUrl();
  input.value = q;
  renderFilter(genre);
  const genreName = genres.find((g) => String(g.genreId) === genre)?.genreName;
  const conditions = [q && `“${q}”`, genreName].filter(Boolean).join(', ');

  summary.textContent = '검색 중…';
  results.replaceChildren();
  showMessage('');
  try {
    const books = await api.get('/api/user/books', { q, genre });
    const available = books.filter((b) => b.status === 'AVAILABLE').length;
    summary.textContent = `${conditions ? conditions + ' 검색 결과' : '전체 소장 자료'} ${books.length}권 · 대출 가능 도서 ${available}권`;
    results.replaceChildren(...books.map(bookItem));
    if (books.length === 0) showMessage('검색 결과 없음. 검색어나 장르를 바꿔 보세요.');
  } catch (e) {
    summary.textContent = '';
    showMessage(e.message);
  }
}

form.addEventListener('submit', (event) => {
  event.preventDefault();
  writeUrl({ q: input.value.trim(), genre: readUrl().genre });
  search();
});

filter.addEventListener('change', (event) => {
  writeUrl({ q: readUrl().q, genre: event.target.value });
  search();
});

window.addEventListener('popstate', search);

try {
  genres = await api.get('/api/user/genres');
} catch {
  genres = [];
}
search();
