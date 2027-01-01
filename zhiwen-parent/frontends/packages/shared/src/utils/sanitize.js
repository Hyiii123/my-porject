/**
 * 安全 HTML 白名单清洗工具（零外部依赖，基于浏览器原生 DOMParser）。
 * 用于防止题干、选项、解析等富文本字段通过 v-html 触发存储型 XSS。
 */

const ALLOWED_TAGS = new Set([
  'a', 'b', 'blockquote', 'br', 'code', 'div', 'em', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6',
  'hr', 'i', 'img', 'li', 'ol', 'p', 'pre', 's', 'small', 'span', 'strong', 'sub', 'sup',
  'table', 'tbody', 'td', 'tfoot', 'th', 'thead', 'tr', 'u', 'ul',
]);

const DROP_WITH_CONTENT_TAGS = new Set([
  'script', 'style', 'iframe', 'frame', 'frameset', 'object', 'embed',
  'applet', 'svg', 'math', 'noscript', 'template', 'form', 'textarea', 'select', 'option',
]);

const ALLOWED_ATTRS = new Set([
  'alt', 'class', 'colspan', 'height', 'href', 'rel', 'rowspan', 'src', 'target', 'title', 'width',
]);

const SAFE_URL_RE = /^(?:https?:|\/|#|\.\.?\/)/i;
const SAFE_IMG_DATA_RE = /^data:image\/(?:png|jpeg|jpg|gif|webp|bmp);base64,[a-z0-9+/=\s]+$/i;

export function escapeHtml(input) {
  return String(input ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function isSafeUrl(raw, isImageSrc = false) {
  const val = String(raw ?? '').trim().replace(/[\u0000-\u001f\u007f\s]+/g, '');
  if (!val) return false;
  if (isImageSrc && SAFE_IMG_DATA_RE.test(String(raw ?? '').trim())) {
    return true;
  }
  return SAFE_URL_RE.test(val);
}

function sanitizeNode(node, doc) {
  const children = Array.from(node.childNodes || []);
  for (const child of children) {
    if (child.nodeType === 8) {
      // 移除 HTML 注释
      node.removeChild(child);
      continue;
    }
    if (child.nodeType !== 1) {
      continue;
    }
    const tag = child.tagName.toLowerCase();
    if (DROP_WITH_CONTENT_TAGS.has(tag)) {
      node.removeChild(child);
      continue;
    }
    sanitizeNode(child, doc);
    if (!ALLOWED_TAGS.has(tag)) {
      // 非白名单标签仅解包保留安全子节点
      const frag = doc.createDocumentFragment();
      while (child.firstChild) {
        frag.appendChild(child.firstChild);
      }
      node.replaceChild(frag, child);
      continue;
    }
    for (const attr of Array.from(child.attributes || [])) {
      const name = attr.name.toLowerCase();
      if (name.startsWith('on') || !ALLOWED_ATTRS.has(name)) {
        child.removeAttribute(attr.name);
        continue;
      }
      if (name === 'href') {
        if (!isSafeUrl(attr.value, false)) {
          child.removeAttribute(attr.name);
        }
      } else if (name === 'src') {
        if (tag !== 'img' || !isSafeUrl(attr.value, true)) {
          child.removeAttribute(attr.name);
        }
      } else if (name === 'target') {
        if (attr.value !== '_blank' && attr.value !== '_self') {
          child.removeAttribute(attr.name);
        }
      }
    }
    if (tag === 'a' && child.getAttribute('target') === '_blank') {
      child.setAttribute('rel', 'noopener noreferrer');
    }
  }
}

export function sanitizeHtml(input) {
  if (input === null || input === undefined) return '';
  const raw = String(input);
  if (!raw) return '';
  // 无标签纯文本快速直返转义结果，降低渲染开销
  if (!raw.includes('<') && !raw.includes('>')) {
    return raw;
  }
  if (typeof DOMParser === 'undefined') {
    return escapeHtml(raw);
  }
  try {
    const parser = new DOMParser();
    const doc = parser.parseFromString(raw, 'text/html');
    sanitizeNode(doc.body, doc);
    return doc.body.innerHTML;
  } catch {
    return escapeHtml(raw);
  }
}
