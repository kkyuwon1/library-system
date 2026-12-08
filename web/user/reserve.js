// 시설 예약: 내 예약, 열람실 좌석·팀룸·미디어 예약. 조회는 누구나, 예약·취소는 회원 로그인.
import { api } from '/common/api.js';
import { el } from '/common/dom.js';
import { currentUser } from '/header.js';

const $ = (id) => document.getElementById(id);
const msg = $('res-msg');
const WEEK = ['일', '월', '화', '수', '목', '금', '토'];
const pad = (n) => String(n).padStart(2, '0');

let rules;
let me = null;

// ---------- 날짜·시각 도우미 ----------

function isoDate(d) {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

/** "2026-12-09" → "12.9 (수)" */
function dayLabel(iso, index) {
  const [y, m, d] = iso.split('-').map(Number);
  const w = WEEK[new Date(y, m - 1, d).getDay()];
  const prefix = index === 0 ? '오늘 ' : index === 1 ? '내일 ' : '';
  return `${prefix}${m}.${d} (${w})`;
}

/** "2026-12-09T10:00" 두 개 → "12.9 (수) 10:00~12:00" */
function rangeLabel(start, end) {
  const [date, from] = start.split('T');
  const [m, d] = date.split('-').slice(1).map(Number);
  const [y] = date.split('-').map(Number);
  const w = WEEK[new Date(y, m - 1, d).getDay()];
  const endDate = end.split('T')[0];
  const to = endDate === date ? end.split('T')[1] : end.replace('T', ' ');
  return `${m}.${d} (${w}) ${from}~${to}`;
}

const hourOf = (iso) => Number(iso.split('T')[1].slice(0, 2));
const at = (date, hour) => `${date}T${pad(hour)}:00`;

function rule(kind) {
  return rules.kinds.find((k) => k.kind === kind);
}

function fillDates(select, kind) {
  const days = [];
  const base = new Date();
  for (let i = 0; i <= rule(kind).daysAhead; i += 1) {
    const d = new Date(base.getFullYear(), base.getMonth(), base.getDate() + i);
    days.push(isoDate(d));
  }
  select.replaceChildren(...days.map((iso, i) => el('option', { value: iso }, dayLabel(iso, i))));
}

/** 그 날짜에 고를 수 있는 시작 시각 (오늘이면 지금 시 이후). */
function startHours(date, kind) {
  const now = new Date();
  const first = date === isoDate(now) ? Math.max(rules.openHour, now.getHours()) : rules.openHour;
  const hours = [];
  for (let h = first; h + rule(kind).minHours <= rules.closeHour; h += 1) hours.push(h);
  return hours;
}

function fillStarts(select, date, kind) {
  const keep = select.value;
  const hours = startHours(date, kind);
  select.replaceChildren(...hours.map((h) => el('option', { value: h }, `${pad(h)}:00`)));
  if (hours.map(String).includes(keep)) select.value = keep;
  select.disabled = hours.length === 0;
  if (hours.length === 0) select.append(el('option', { value: '' }, '마감'));
}

function fillHours(select, start, kind, limit = rules.closeHour) {
  const keep = select.value;
  const r = rule(kind);
  const options = [];
  for (let h = r.minHours; h <= r.maxHours && start + h <= limit; h += 1) options.push(h);
  select.replaceChildren(...options.map((h) => el('option', { value: h }, `${h}시간`)));
  if (options.map(String).includes(keep)) select.value = keep;
}

/** 같은 화면을 연달아 불러올 때 마지막 요청의 결과만 그리게 하는 번호표. */
const latest = {};
function ticket(name) {
  latest[name] = (latest[name] ?? 0) + 1;
  const mine = latest[name];
  return () => latest[name] === mine;
}

// ---------- 알림 ----------

function show(text, error = false) {
  msg.textContent = text;
  msg.className = `renew-result${error ? ' error' : ''}`;
  msg.hidden = false;
}

function needLogin() {
  if (me) return false;
  location.href = `/login.html?next=${encodeURIComponent('/reserve.html')}`;
  return true;
}

async function submit(path, body, after) {
  if (needLogin()) return;
  try {
    const r = await api.post(path, body);
    show(`예약 완료: ${r.place}${r.detail ? ` · ${r.detail}` : ''} · ${rangeLabel(r.start, r.end)}`);
    await loadMine();
    await after();
  } catch (e) {
    if (e.status === 401) { needLogin(); return; }
    show(e.message, true);
  }
}

// ---------- 내 예약 ----------

function mineItem(r) {
  const action = r.state === 'UPCOMING' ? '취소' : r.state === 'IN_USE' ? '이용 종료' : null;
  return el('li', { class: `res-item state-${r.state.toLowerCase()}` },
    el('span', { class: `res-kind kind-${r.kind.toLowerCase()}` }, r.kindLabel),
    el('div', { class: 'res-main' },
      el('strong', {}, r.place),
      el('span', { class: 'book-meta' }, [rangeLabel(r.start, r.end), r.detail].filter(Boolean).join(' · '))),
    el('span', { class: `badge res-state-${r.state.toLowerCase()}` }, r.stateLabel),
    action && el('button', { type: 'button', class: 'renew-button', onclick: () => cancel(r, action) }, action));
}

async function loadMine() {
  const list = $('mine');
  const empty = $('mine-empty');
  if (!me) {
    list.replaceChildren();
    empty.replaceChildren('로그인 후 예약 가능 · ',
      el('a', { href: `/login.html?next=${encodeURIComponent('/reserve.html')}` }, '로그인'));
    empty.hidden = false;
    return;
  }
  if (me.role === 'STAFF') {
    empty.textContent = '직원 계정은 예약 불가 · 회원ID로 로그인';
    empty.hidden = false;
    return;
  }
  try {
    const items = await api.get('/api/user/my/reservations');
    list.replaceChildren(...items.map(mineItem));
    empty.textContent = '예약 없음';
    empty.hidden = items.length > 0;
  } catch (e) {
    empty.textContent = e.message;
    empty.hidden = false;
  }
}

async function cancel(r, action) {
  if (!confirm(`${r.place} · ${rangeLabel(r.start, r.end)}\n${action}할까요?`)) return;
  try {
    const result = await api.post('/api/user/reservations/cancel', { kind: r.kind, id: r.id });
    show(`${result.action === 'CANCELED' ? '취소' : '이용 종료'}: ${r.place}`);
    await loadMine();
    await refreshPanel(r.kind);
  } catch (e) {
    show(e.message, true);
  }
}

// ---------- 탭 ----------

const tabs = ['SEAT', 'TEAMROOM', 'MEDIA'];
let currentTab = 'SEAT';

function selectTab(kind) {
  currentTab = kind;
  for (const k of tabs) {
    $(`tab-${k}`).setAttribute('aria-selected', String(k === kind));
    $(`panel-${k}`).hidden = k !== kind;
  }
  msg.hidden = true;
  refreshPanel(kind);
}

function refreshPanel(kind) {
  if (kind === 'SEAT') return loadRooms();
  if (kind === 'TEAMROOM') return loadTimetable();
  return loadMediaSlots();
}

function ruleText(kind) {
  const r = rule(kind);
  const days = r.daysAhead === 1 ? '오늘·내일' : `${r.daysAhead + 1}일 이내`;
  const extra = { SEAT: '', TEAMROOM: ' · 1인 1일 1건 · 2명 이상', MEDIA: ' · 감상 좌석 자동 배정' }[kind];
  return `${days} · ${r.minHours}~${r.maxHours}시간 · ${pad(rules.openHour)}:00~${pad(rules.closeHour)}:00${extra}`;
}

// ---------- 열람실 ----------

const seat = { rooms: [], room: null, picked: null };

async function loadRooms() {
  try {
    seat.rooms = await api.get('/api/user/rooms');
  } catch (e) {
    show(e.message, true);
    return;
  }
  if (!seat.room || !seat.rooms.some((r) => r.facilityId === seat.room.facilityId)) seat.room = seat.rooms[0] ?? null;
  else seat.room = seat.rooms.find((r) => r.facilityId === seat.room.facilityId);
  $('rooms').replaceChildren(...seat.rooms.map((r) => el('button', {
    type: 'button',
    class: 'room-chip',
    'aria-pressed': String(r === seat.room),
    onclick: () => { seat.room = r; seat.picked = null; loadRooms(); },
  }, el('strong', {}, r.name), el('span', {}, `${r.location ?? ''} · 지금 빈 좌석 ${r.availableSeats}/${r.totalSeats}`))));
  await loadSeats();
}

function seatWindow() {
  return { date: $('seat-date').value, start: Number($('seat-start').value), hours: Number($('seat-hours').value) };
}

async function loadSeats() {
  fillStarts($('seat-start'), $('seat-date').value, 'SEAT');
  fillHours($('seat-hours'), Number($('seat-start').value), 'SEAT');
  const grid = $('seats');
  if (!seat.room || $('seat-start').disabled) {
    grid.replaceChildren(el('p', { class: 'res-empty' }, seat.room ? '오늘 예약 마감' : '열람실 없음'));
    updateSeatSummary();
    return;
  }
  const w = seatWindow();
  const current = ticket('seats');
  let taken = [];
  try {
    taken = await api.get('/api/user/rooms/seats', { facilityId: seat.room.facilityId, start: at(w.date, w.start), hours: w.hours });
  } catch (e) {
    show(e.message, true);
  }
  if (!current()) return;
  if (taken.includes(seat.picked)) seat.picked = null;
  const buttons = [];
  for (let n = 1; n <= seat.room.totalSeats; n += 1) {
    const isTaken = taken.includes(n);
    buttons.push(el('button', {
      type: 'button',
      class: `seat${isTaken ? ' taken' : ''}${n === seat.picked ? ' picked' : ''}`,
      disabled: isTaken,
      'aria-label': `${n}번 좌석${isTaken ? ' 예약됨' : ''}`,
      'aria-pressed': String(n === seat.picked),
      onclick: () => { seat.picked = n; loadSeats(); },
    }, n));
  }
  grid.replaceChildren(...buttons);
  updateSeatSummary();
}

function updateSeatSummary() {
  const w = seatWindow();
  const ok = seat.room && seat.picked && !$('seat-start').disabled;
  $('seat-summary').textContent = ok
    ? `${seat.room.name} ${seat.picked}번 · ${rangeLabel(at(w.date, w.start), at(w.date, w.start + w.hours))}`
    : '좌석 선택';
  $('seat-submit').disabled = !ok;
}

// ---------- 팀룸 ----------

const team = { day: null, room: null, start: null };

async function loadTimetable() {
  const date = $('team-date').value;
  const current = ticket('team');
  let day;
  try {
    day = await api.get('/api/user/teamrooms', { date });
  } catch (e) {
    show(e.message, true);
    return;
  }
  if (!current()) return;
  team.day = day;
  const open = new Set(startHours(date, 'TEAMROOM'));
  const hours = [];
  for (let h = rules.openHour; h < rules.closeHour; h += 1) hours.push(h);
  const booked = (roomId, h) => team.day.slots.some((s) => s.ownerId === roomId && hourOf(s.start) <= h && h < hourOf(s.end));

  const head = el('tr', {}, el('th', { scope: 'col' }, '팀룸'), ...hours.map((h) => el('th', { scope: 'col' }, pad(h))));
  const rows = team.day.rooms.map((room) => el('tr', {},
    el('th', { scope: 'row' }, room.name, el('small', {}, room.open ? `${room.capacity}인` : '예약 불가')),
    ...hours.map((h) => {
      const isBooked = booked(room.teamRoomId, h);
      const usable = room.open && !isBooked && open.has(h);
      const span = Number($('team-hours').value || 1);
      const picked = team.room?.teamRoomId === room.teamRoomId && h >= team.start && h < team.start + span;
      const cls = picked ? 'picked' : isBooked ? 'booked' : !room.open ? 'closed' : !open.has(h) ? 'past' : 'free';
      return el('td', { class: cls },
        usable
          ? el('button', { type: 'button', 'aria-label': `${room.name} ${pad(h)}:00`, onclick: () => pickTeam(room, h) }, '')
          : '');
    })));
  $('timetable').replaceChildren(el('thead', {}, head), el('tbody', {}, ...rows));

  if (team.room && !(team.room.open && open.has(team.start) && !booked(team.room.teamRoomId, team.start))) team.room = null;
  updateTeamForm();
}

function pickTeam(room, h) {
  if (team.room !== room || team.start !== h) $('team-hours').value = '1';
  team.room = room;
  team.start = h;
  loadTimetable();
}

function updateTeamForm() {
  const hoursSel = $('team-hours');
  const headSel = $('team-headcount');
  const ok = Boolean(team.room);
  hoursSel.hidden = !ok;
  headSel.hidden = !ok;
  $('team-submit').disabled = !ok;
  if (!ok) {
    $('team-summary').textContent = '빈 칸 선택';
    hoursSel.replaceChildren();
    headSel.replaceChildren();
    return;
  }
  // 다음 예약 전까지만 고를 수 있게 한다.
  const next = team.day.slots
    .filter((s) => s.ownerId === team.room.teamRoomId && hourOf(s.start) > team.start)
    .map((s) => hourOf(s.start));
  fillHours(hoursSel, team.start, 'TEAMROOM', Math.min(rules.closeHour, ...next));
  const keep = headSel.value;
  const counts = [];
  for (let n = 2; n <= team.room.capacity; n += 1) counts.push(n);
  headSel.replaceChildren(...counts.map((n) => el('option', { value: n }, `${n}명`)));
  if (counts.map(String).includes(keep)) headSel.value = keep;
  const date = $('team-date').value;
  $('team-summary').textContent =
    `${team.room.name} · ${rangeLabel(at(date, team.start), at(date, team.start + Number(hoursSel.value)))}`;
}

// ---------- 미디어 ----------

const media = { list: [], picked: null };

async function loadMedia() {
  try {
    media.list = await api.get('/api/user/media', { q: $('media-q').value.trim() });
  } catch (e) {
    show(e.message, true);
    return;
  }
  $('media-list').replaceChildren(...media.list.map((m) => el('li', {},
    el('button', {
      type: 'button',
      class: 'media-item',
      'aria-pressed': String(media.picked?.mediaId === m.mediaId),
      onclick: () => { media.picked = m; loadMedia(); loadMediaSlots(); },
    },
    el('span', { class: 'res-kind kind-media' }, m.type),
    el('span', { class: 'media-text' },
      el('strong', {}, m.title),
      el('span', { class: 'book-meta' }, m.author ?? ''))))));
  if (media.list.length === 0) $('media-list').replaceChildren(el('li', { class: 'res-empty' }, '검색 결과 없음'));
}

async function loadMediaSlots() {
  const box = $('media-pick');
  if (!media.picked) {
    box.hidden = true;
    return;
  }
  box.hidden = false;
  const m = media.picked;
  $('media-title').textContent = `${m.type} 「${m.title}」`;
  const date = $('media-date').value;
  fillStarts($('media-start'), date, 'MEDIA');
  fillHours($('media-hours'), Number($('media-start').value), 'MEDIA');
  const current = ticket('media');
  let slots = [];
  try {
    slots = await api.get('/api/user/media/slots', { mediaId: m.mediaId, date });
  } catch (e) {
    show(e.message, true);
  }
  if (!current()) return;
  $('media-slots').textContent = slots.length
    ? `예약된 시간: ${slots.map((s) => `${s.start.split('T')[1]}~${s.end.split('T')[1]}`).join(', ')}`
    : '이날 예약 없음';
  const start = Number($('media-start').value);
  const hours = Number($('media-hours').value);
  const ok = !$('media-start').disabled;
  $('media-summary').textContent = ok ? rangeLabel(at(date, start), at(date, start + hours)) : '이날 예약 마감';
  $('media-submit').disabled = !ok;
}

// ---------- 시작 ----------

async function init() {
  [rules, me] = await Promise.all([api.get('/api/user/reservation-rules'), currentUser()]);
  for (const p of document.querySelectorAll('.res-rule')) p.textContent = ruleText(p.dataset.rule);
  fillDates($('seat-date'), 'SEAT');
  fillDates($('team-date'), 'TEAMROOM');
  fillDates($('media-date'), 'MEDIA');

  for (const k of tabs) $(`tab-${k}`).addEventListener('click', () => selectTab(k));
  for (const id of ['seat-date', 'seat-start', 'seat-hours']) $(id).addEventListener('change', loadSeats);
  $('seat-submit').addEventListener('click', () => {
    const w = seatWindow();
    submit('/api/user/reservations/seat',
      { facilityId: seat.room.facilityId, seatNumber: seat.picked, start: at(w.date, w.start), hours: w.hours },
      async () => { seat.picked = null; await loadRooms(); });
  });

  $('team-date').addEventListener('change', () => { team.room = null; loadTimetable(); });
  $('team-hours').addEventListener('change', loadTimetable);
  $('team-submit').addEventListener('click', () => submit('/api/user/reservations/teamroom', {
    teamRoomId: team.room.teamRoomId,
    start: at($('team-date').value, team.start),
    hours: Number($('team-hours').value),
    headcount: Number($('team-headcount').value),
  }, async () => { team.room = null; await loadTimetable(); }));

  $('media-search').addEventListener('submit', (e) => { e.preventDefault(); loadMedia(); });
  for (const id of ['media-date', 'media-start', 'media-hours']) $(id).addEventListener('change', loadMediaSlots);
  $('media-submit').addEventListener('click', () => {
    const date = $('media-date').value;
    submit('/api/user/reservations/media', {
      mediaId: media.picked.mediaId,
      start: at(date, Number($('media-start').value)),
      hours: Number($('media-hours').value),
    }, loadMediaSlots);
  });

  await Promise.all([loadMine(), loadRooms(), loadMedia()]);
  await loadTimetable();
  // 홈 화면 바로가기: /reserve.html?tab=TEAMROOM
  const wanted = new URLSearchParams(location.search).get('tab');
  if (tabs.includes(wanted) && wanted !== 'SEAT') selectTab(wanted);
}

try {
  await init();
} catch (e) {
  show(e.message, true);
}
