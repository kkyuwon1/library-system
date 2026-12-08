import { api } from '/common/api.js';
import { el, statusBadge } from '/common/dom.js';

const $ = (id) => document.getElementById(id);
const searchLink = (q) => `/search.html?q=${encodeURIComponent(q)}`;

async function loadGenres() {
  try {
    const genres = await api.get('/api/user/genres');
    $('genre-list').replaceChildren(
      ...genres.map((g) =>
        el('li', {}, el('a', { class: 'chip', href: `/search.html?genre=${g.genreId}` }, g.genreName)),
      ),
    );
  } catch (e) {
    $('genre-error').textContent = e.message;
    $('genre-error').hidden = false;
  }
}

/** 열람실 지금 빈 좌석 합계 (못 불러오면 기본 안내를 그대로 둔다). */
async function loadSeatsNow() {
  try {
    const rooms = await api.get('/api/user/rooms');
    const free = rooms.reduce((n, r) => n + r.availableSeats, 0);
    const total = rooms.reduce((n, r) => n + r.totalSeats, 0);
    $('seat-now').textContent = `지금 빈 좌석 ${free}/${total}석 · 오늘·내일 예약`;
  } catch {
    // 안내 문구 유지
  }
}

async function loadPicks() {
  try {
    const picks = await api.get('/api/user/recommendations');
    $('picks').replaceChildren(...picks.map((p) => el('li', { class: 'pick' },
      el('div', { class: 'pick-head' },
        el('a', { class: 'pick-title', href: searchLink(p.title ?? p.bookId) }, p.title ?? p.bookId),
        statusBadge(p)),
      el('p', { class: 'pick-by' }, [p.author, p.genreName].filter(Boolean).join(' · ')),
      p.comment ? el('p', { class: 'pick-comment' }, `“${p.comment}”`) : null,
      el('p', { class: 'pick-sign' }, `${p.employeeName ?? '사서'} 사서`))));
    $('picks-empty').hidden = picks.length > 0;
  } catch (e) {
    $('picks-empty').textContent = e.message;
    $('picks-empty').hidden = false;
  }
}

async function loadPopular() {
  try {
    const top = await api.get('/api/user/popular');
    $('popular').replaceChildren(...top.map((b) => el('li', {},
      el('span', { class: 'rank' }, String(b.rank)),
      el('a', { href: searchLink(b.title ?? b.bookId) }, b.title ?? b.bookId),
      el('span', { class: 'popular-meta' }, [b.author, `대출 ${b.loanCount}회`].filter(Boolean).join(' · ')))));
    $('popular-empty').hidden = top.length > 0;
  } catch (e) {
    $('popular-empty').textContent = e.message;
    $('popular-empty').hidden = false;
  }
}

/** 다가오는 행사 3건. "12.20 (일) 19:00 · 장소", 상태. */
async function loadEvents() {
  const week = ['일', '월', '화', '수', '목', '금', '토'];
  const day = (iso) => {
    const [y, m, d] = iso.split('-').map(Number);
    return `${m}.${d} (${week[new Date(y, m - 1, d).getDay()]})`;
  };
  try {
    const events = (await api.get('/api/user/events')).slice(0, 3);
    $('home-events').replaceChildren(...events.map((e) => el('li', {},
      el('a', { class: 'home-event', href: '/events.html' },
        el('span', { class: 'home-event-date' }, day(e.date)),
        el('strong', {}, e.name),
        el('span', { class: 'home-event-meta' }, [e.startTime, e.location].filter(Boolean).join(' · ')),
        el('span', { class: `badge event-${e.status.toLowerCase()}` }, e.statusLabel)))));
    $('home-events-empty').hidden = events.length > 0;
  } catch (e) {
    $('home-events-empty').textContent = e.message;
    $('home-events-empty').hidden = false;
  }
}

loadPicks();
loadPopular();
loadEvents();
loadGenres();
loadSeatsNow();
