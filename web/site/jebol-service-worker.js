self.addEventListener('install', () => self.skipWaiting());

self.addEventListener('activate', event => event.waitUntil(self.clients.claim()));

self.addEventListener('periodicsync', event => {
  let scheduled;
  try {
    scheduled = JSON.parse(event.tag);
  } catch (notJebols) {
    return;
  }
  event.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(pages => {
    pages.forEach(page => page.postMessage({ type: 'fired', kind: 'job', name: scheduled.name }));
  }));
});
