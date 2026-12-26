const CACHE_NAME = 'zhiwen-shell-v1';
const SHELL = ['/', '/manifest.webmanifest'];
self.addEventListener('install', (e) => {
  e.waitUntil(caches.open(CACHE_NAME).then((c) => c.addAll(SHELL)).then(() => self.skipWaiting()));
});
self.addEventListener('activate', (e) => {
  e.waitUntil(caches.keys().then((keys) => Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))).then(() => self.clients.claim()));
});
self.addEventListener('fetch', (e) => {
  const req = e.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);
  if (url.origin !== self.location.origin) return;
  // 仅缓存公开题库/面经/OJ 与静态壳，绝不缓存鉴权或私密接口
  const isCacheableApi = url.pathname.startsWith('/customer/question-bank/')
    || url.pathname.startsWith('/customer/interview-experience/')
    || url.pathname.startsWith('/customer/oj/problems');
  if (isCacheableApi) {
    e.respondWith(
      fetch(req).then((res) => {
        const clone = res.clone();
        caches.open(CACHE_NAME).then((c) => c.put(req, clone));
        return res;
      }).catch(() => caches.match(req))
    );
  }
});
