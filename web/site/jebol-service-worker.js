importScripts('jebol-web-runtime.js', 'jebol-paint.js', 'jebol-worker-host.js');

var NO_PAGE = 'no page is open';
var MS_TO_TAKE_JOB = 5000;
var MS_FOR_ANSWER_TO_ARRIVE = 1000;

var jebol = null;
var booting = null;
var running = null;
var pagelessRuns = Promise.resolve();

self.postMessage = function (written) {
  var said = typeof written === 'string' ? JSON.parse(written) : written;
  if (said.type === 'ask') {
    jebolAnswer({ type: 'answer', ask: said.ask, answer: 'refused', why: NO_PAGE });
  } else if (said.type === 'printed') {
    (said.stream === 'error' ? console.error : console.log)(said.text);
  } else if (said.type === 'booted') {
    booting.started();
  } else if (said.type === 'finished' && running) {
    console.log(said.text);
    running.finished(said.text);
  } else if (said.type === 'failed') {
    if (running) {
      running.failed(new Error(said.text));
    } else if (booting) {
      booting.failed(new Error(said.text));
    }
  }
};

function bootJebol() {
  if (!booting) {
    var started;
    var failed;
    var whenBooted = new Promise(function (resolve, reject) {
      started = resolve;
      failed = reject;
    });
    booting = { started: started, failed: failed, booted: whenBooted };
    Promise.all([TeaVM.wasmGC.load('jebol-web.wasm'), jebolReadStartArguments()]).then(function (loaded) {
      jebol = loaded[0].exports;
      jebol.main(loaded[1]);
    }).catch(failed);
  }
  return booting.booted;
}

async function runWithoutPage(kind, scheduled) {
  await bootJebol();
  await new Promise(function (finished, failed) {
    running = { finished: finished, failed: failed };
    jebol.runFiring(kind, scheduled.name, scheduled.script);
  });
  running = null;
}

self.addEventListener('install', () => self.skipWaiting());

self.addEventListener('activate', event => event.waitUntil(self.clients.claim()));

function jebolKeyOf(notification) {
  return notification.data && typeof notification.data.jebolKey === 'string' ? notification.data.jebolKey : null;
}

function openPages() {
  return self.clients.matchAll({ type: 'window', includeUncontrolled: true });
}

self.addEventListener('notificationclick', event => {
  const key = jebolKeyOf(event.notification);
  if (key === null) {
    return;
  }
  event.notification.close();
  const told = { type: 'notification', answer: 'clicked', key: key };
  event.waitUntil(openPages().then(pages => {
    if (pages.length > 0) {
      pages[0].postMessage(told);
      return pages[0].focus().catch(() => null);
    }
    return self.clients.openWindow(self.registration.scope).then(page => page && page.postMessage(told));
  }));
});

self.addEventListener('notificationclose', event => {
  const key = jebolKeyOf(event.notification);
  if (key === null) {
    return;
  }
  event.waitUntil(openPages().then(pages => {
    if (pages.length > 0) {
      pages[0].postMessage({ type: 'notification', answer: 'dismissed', key: key });
    }
  }));
});

function offerJob(page, name) {
  return new Promise(resolve => {
    const answers = new MessageChannel();
    const nobodyTookIt = setTimeout(() => resolve(false), MS_TO_TAKE_JOB + MS_FOR_ANSWER_TO_ARRIVE);
    answers.port1.onmessage = answer => {
      clearTimeout(nobodyTookIt);
      if (answer.data !== 'taken') {
        resolve(answer.data === 'finished');
      }
    };
    page.postMessage({ type: 'job-offered', name: name, takeBefore: Date.now() + MS_TO_TAKE_JOB }, [answers.port2]);
  });
}

self.addEventListener('periodicsync', event => {
  let scheduled;
  try {
    scheduled = JSON.parse(event.tag);
  } catch (notJebols) {
    return;
  }
  event.waitUntil(openPages().then(pages => Promise.all(pages.map(page => offerJob(page, scheduled.name)))).then(finished => {
    if (finished.includes(true)) {
      return null;
    }
    pagelessRuns = pagelessRuns.then(() => runWithoutPage('job', scheduled)).catch(problem =>
        console.error('the job ' + scheduled.name + ' did not run: ' + (problem && problem.message || problem)));
    return pagelessRuns;
  }));
});
