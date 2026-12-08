// 화면 요소를 만드는 도우미. 글자는 항상 textContent 로 넣으므로
// 도서 제목에 <, ", ' 같은 글자가 있어도 HTML 로 해석되지 않는다.

export function el(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(props)) {
    if (value === undefined || value === null || value === false) continue;
    if (key === 'class') node.className = value;
    else if (key === 'dataset') Object.assign(node.dataset, value);
    else if (key.startsWith('on')) node.addEventListener(key.slice(2), value);
    else node.setAttribute(key, value === true ? '' : value);
  }
  for (const child of children.flat()) {
    if (child === undefined || child === null || child === false) continue;
    node.append(child instanceof Node ? child : String(child));
  }
  return node;
}

/** 상태 코드(AVAILABLE 등)에 맞는 배지 */
export function statusBadge(book) {
  return el('span', { class: `badge badge-${book.status.toLowerCase()}` }, book.statusLabel);
}
