// Działanie bez internetu. Lista plików i wersja są wstawiane przy budowaniu.
const FILES = __PLIKI__;
const SHELL = 'aplikacja-__WERSJA__';
self.addEventListener('install', (e) => {
  e.waitUntil(caches.open(SHELL).then((c) => c.addAll(FILES)).then(() => self.skipWaiting()));
});
self.addEventListener('activate', (e) => {
  e.waitUntil(caches.keys()
    .then((k) => Promise.all(k.filter((n) => n.startsWith('aplikacja-') && n !== SHELL).map((n) => caches.delete(n))))
    .then(() => self.clients.claim()));
});
self.addEventListener('fetch', (e) => {
  const u = new URL(e.request.url);
  // Modelami .onnx zajmuje się sama aplikacja (pokazuje postęp pobierania).
  if (e.request.method !== 'GET' || u.origin !== location.origin || u.pathname.endsWith('.onnx')) return;
  if (e.request.mode === 'navigate')
    e.respondWith(fetch(e.request).catch(() => caches.match('./', { ignoreSearch: true, ignoreVary: true })));
  else e.respondWith(caches.match(e.request, { ignoreVary: true }).then((r) => r || fetch(e.request)));
});
