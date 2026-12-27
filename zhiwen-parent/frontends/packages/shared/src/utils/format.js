/**
 * 智问学伴跨端通用格式化、媒体兜底与文件下载工具
 */

export const clamp = (v, min, max) => (v < min ? min : v > max ? max : v);
export const lerp = (a, b, t) => a + (b - a) * t;

/**
 * 秒数格式化为 HH:mm:ss 或 mm:ss
 */
export function formatDuration(seconds, { alwaysHours = false } = {}) {
  const total = Math.max(0, Math.floor(Number(seconds) || 0));
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  const pad = (n) => String(n).padStart(2, '0');
  if (alwaysHours || h > 0) {
    return `${pad(h)}:${pad(m)}:${pad(s)}`;
  }
  return `${pad(m)}:${pad(s)}`;
}

/**
 * 字节大小格式化 (B / KB / MB / GB)
 */
export function formatFileSize(bytes) {
  const n = Number(bytes) || 0;
  if (n <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const idx = Math.min(Math.floor(Math.log(n) / Math.log(1024)), units.length - 1);
  const val = n / Math.pow(1024, idx);
  return `${val >= 100 || idx === 0 ? val.toFixed(0) : val.toFixed(1)} ${units[idx]}`;
}

/**
 * 分金额转为带千分位的元字符串 (如 19900 -> "199.00")
 */
export function formatAmountCents(cents, { withCommas = true } = {}) {
  const yuan = (Number(cents) || 0) / 100;
  const fixed = yuan.toFixed(2);
  if (!withCommas) return fixed;
  const [intPart, decPart] = fixed.split('.');
  return `${intPart.replace(/\B(?=(\d{3})+(?!\d))/g, ',')}.${decPart}`;
}

/**
 * 课程封面统一解析与降级兜底
 */
export function resolveCourseCover(coverUrl, courseId, defaultCover = '/default-cover.svg') {
  if (coverUrl && typeof coverUrl === 'string' && !coverUrl.includes('/src/assets/images/courses/')) {
    return coverUrl;
  }
  if (courseId && Number(courseId) > 0) {
    return `/courses/course_${courseId}.png`;
  }
  return defaultCover;
}

/**
 * 图片加载失败安全兜底处理器（防无限 onerror 死循环）
 */
export function createImgErrorHandler(fallbackUrl = '/default-cover.svg') {
  return (e) => {
    const img = e?.target;
    if (!img || img.dataset.fallbackApplied) return;
    img.dataset.fallbackApplied = '1';
    img.src = fallbackUrl;
  };
}

/**
 * 触发浏览器 Blob 文件下载并自动释放 ObjectURL
 */
export function downloadBlob(blob, filename = 'export.bin') {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/**
 * 带鉴权 Token 下载服务端 CSV 文件（管理端 / 门户通用）
 */
export async function downloadAuthCsv(url, filename, tokenKey = 'adminToken') {
  const token =
    typeof sessionStorage !== 'undefined'
      ? sessionStorage.getItem(tokenKey) || sessionStorage.getItem('token') || sessionStorage.getItem('adminToken') || ''
      : '';
  const headers = {};
  if (token && token !== 'null' && token !== 'undefined') {
    headers.Authorization = token.startsWith('Bearer ') ? token : `Bearer ${token}`;
    headers.authorization = token;
  }
  const resp = await fetch(url, { headers });
  if (!resp.ok) {
    throw new Error(`导出失败 (HTTP ${resp.status})`);
  }
  const blob = await resp.blob();
  downloadBlob(blob, filename);
}
