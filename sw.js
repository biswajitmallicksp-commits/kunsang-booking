/* Opens the page without internet; bookings always come live from the server. */
const C = 'kh-2', key = r => { const u = new URL(r.url); return u.origin + u.pathname; };
self.addEventListener('install', e => e.waitUntil(self.skipWaiting()));
self.addEventListener('activate', e => e.waitUntil(caches.keys().then(k => Promise.all(k.filter(x => x.startsWith('kh-') && x !== C).map(x => caches.delete(x)))).then(() => self.clients.claim())));
self.addEventListener('fetch', e => {
  if (e.request.mode !== 'navigate') return;
  e.respondWith(fetch(e.request).then(r => { if (r.ok) { const c = r.clone(); caches.open(C).then(x => x.put(key(e.request), c)); } return r; }).catch(async () => (await caches.match(key(e.request))) || Response.error()));
});
self.addEventListener('notificationclick', e => { e.notification.close(); e.waitUntil(self.clients.matchAll({ type:'window' }).then(a => { const w = a.find(x => x.url.includes('/kunsang-booking/')); return w ? w.focus() : self.clients.openWindow('./book/'); })); });
