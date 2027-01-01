(function () {
  const written = document.currentScript.dataset;
  const address = 'jebol-dev/editor?page=' + written.page;
  const LET_GO = JSON.stringify({ type: 'request', seq: 0, command: 'disconnect' });
  let told = Promise.resolve();

  window.jebolEditor = {
    folder: decodeURIComponent(written.folder),

    begin: give => new Promise(ready => {
      const line = new EventSource(address);
      line.onmessage = said => give(said.data);
      line.addEventListener('begin', ready);
      line.onerror = () => {
        line.close();
        give(LET_GO);
        ready();
      };
      window.addEventListener('pagehide', () => navigator.sendBeacon(address));
    }),

    take: message => {
      told = told.then(() => fetch(address, { method: 'POST', body: message })).catch(() => {});
    },

    fail: why => window.jebolEditor.take(JSON.stringify({
      type: 'event', event: 'runEnded', body: { ending: "The app's page failed: " + why.split('\n')[0] }
    }))
  };
})();
