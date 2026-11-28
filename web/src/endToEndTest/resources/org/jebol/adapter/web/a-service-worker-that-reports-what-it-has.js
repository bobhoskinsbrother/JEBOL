var loadedScripts = null;
try {
  importScripts('jebol-web-runtime.js', 'jebol-paint.js');
  loadedScripts = 'yes';
} catch (problem) {
  loadedScripts = String(problem);
}

self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', event => event.waitUntil(self.clients.claim()));

async function writesAFileWithoutASyncHandle() {
  try {
    var root = await navigator.storage.getDirectory();
    var file = await root.getFileHandle('probe.txt', { create: true });
    var writing = await file.createWritable();
    await writing.write('probed');
    await writing.close();
    var read = await (await file.getFile()).text();
    await root.removeEntry('probe.txt');
    return read;
  } catch (problem) {
    return String(problem);
  }
}

async function report() {
  return {
    loadedScripts: loadedScripts,
    syncHandle: typeof FileSystemFileHandle !== 'undefined'
        && typeof FileSystemFileHandle.prototype.createSyncAccessHandle === 'function' ? 'yes' : 'no',
    writable: await writesAFileWithoutASyncHandle(),
    offscreenCanvas: typeof OffscreenCanvas === 'function' ? 'yes' : 'no',
    fonts: typeof self.fonts !== 'undefined' && typeof FontFace === 'function' ? 'yes' : 'no',
    subtle: typeof crypto !== 'undefined' && crypto.subtle ? 'yes' : 'no'
  };
}

self.addEventListener('message', event => {
  if (event.data === 'report') {
    event.waitUntil(report().then(found => event.source.postMessage({ type: 'report', found: found })));
  }
});
