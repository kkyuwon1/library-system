// 직원 화면 등록·수정 대화상자의 입력 칸 공통.
// 칸 정의: { name, label, kind, required, wide, min, max, step, hint, list, placeholder, locked, options }
// kind: text(기본) · number · select(번호 값) · choice(글자 값) · check · date · time
import { el } from '/common/dom.js';

const note = (text) => el('span', { class: 'cell-note' }, text);

/** 칸 하나: 보이는 이름표 + 입력 + 도움말. */
export function field(f, value) {
  const id = `field-${f.name}`;
  if (f.kind === 'check') {
    return el('label', { class: 'wide toggle' },
      el('input', { type: 'checkbox', name: f.name, id, checked: value !== false }),
      el('span', {}, f.label), f.hint ? note(f.hint) : null);
  }
  const caption = el('span', {}, f.label, f.required ? el('b', {}, ' *') : null);
  let input;
  if (f.kind === 'select' || f.kind === 'choice') {
    input = el('select', { name: f.name, id },
      ...f.options.map(([v, text]) => el('option', { value: v, selected: String(v) === String(value ?? '') }, text)));
  } else {
    const type = { number: 'number', date: 'date', time: 'time' }[f.kind] ?? 'text';
    input = el('input', {
      name: f.name, id, type, value: value ?? '',
      required: f.required, min: f.min, max: f.max, step: f.step, maxlength: type === 'text' ? 255 : null,
      list: f.list, placeholder: f.placeholder, readonly: f.locked,
    });
  }
  return el('label', { class: f.wide ? 'wide' : null }, caption, input, f.hint ? note(f.hint) : null);
}

/** 칸 값들을 서버에 보낼 객체로. 빈 칸은 null. */
export function readFields(form, fields) {
  const body = {};
  for (const f of fields) {
    const input = form.elements[f.name];
    if (f.kind === 'check') body[f.name] = input.checked;
    else if (input.value === '') body[f.name] = null;
    else if (f.kind === 'number' || f.kind === 'select') body[f.name] = Number(input.value);
    else body[f.name] = input.value;
  }
  return body;
}
