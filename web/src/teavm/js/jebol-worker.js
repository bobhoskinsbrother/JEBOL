importScripts('jebol-web-runtime.js', 'jebol-paint.js', 'jebol-worker-host.js');

var jebol = null;

onmessage = function (event) {
  var said = event.data;
  if (said && said.type === 'run-app') {
    jebolReadEntry().then(function (source) {
      jebol.runApp(source, jebolApp.entry, jebolApp.colour || null, jebolApp.look || null);
    }).catch(function (problem) {
      self.postMessage({ type: 'failed', text: problem.message });
    });
    return;
  }
  if (said && said.type === 'editor') {
    jebol.hearEditor(said.message);
    return;
  }
  if (said && typeof said.run === 'string') {
    if (jebol) {
      jebol.runScript(said.run);
    } else {
      self.postMessage({ type: 'failed', text: 'the interpreter was not ready to run a script' });
    }
    return;
  }
  if (said && said.type === 'answer') {
    jebolAnswer(said);
    return;
  }
  inbox.push(JSON.stringify(said));
};

self.addEventListener('unhandledrejection', function (event) {
  var why = event.reason && event.reason.stack ? event.reason.stack : String(event.reason);
  self.postMessage({ type: 'failed', text: 'the worker dropped a promise: ' + why });
});

self.addEventListener('error', function (event) {
  var detail = event.message || String(event.error);
  if (event.error && event.error.stack) {
    detail = detail + '\n' + event.error.stack;
  }
  self.postMessage({ type: 'failed', text: 'the worker errored: ' + detail });
});

var jebolStartedLoadingAt = performance.now();

var jebolModule = 'jebol-web.wasm';

var jebolBytesBetweenReports = 256 * 1024;

function jebolReportDownload(received, total, done) {
  self.postMessage({ type: 'downloading', received: received, total: total, done: done });
}

function jebolCountWhileDownloading(response) {
  if (!response.ok || !response.body) {
    return response;
  }
  var isCompressed = response.headers.get('Content-Encoding') !== null;
  var total = isCompressed ? 0 : Number(response.headers.get('Content-Length')) || 0;
  var received = 0;
  var reportedAt = 0;
  var reader = response.body.getReader();
  jebolReportDownload(0, total, false);
  var counted = new ReadableStream({
    pull: function (controller) {
      return reader.read().then(function (part) {
        if (part.done) {
          jebolReportDownload(received, total, true);
          controller.close();
          return;
        }
        received += part.value.length;
        if (received - reportedAt >= jebolBytesBetweenReports) {
          reportedAt = received;
          jebolReportDownload(received, total, false);
        }
        controller.enqueue(part.value);
      });
    }
  });
  return new Response(counted, { status: response.status, statusText: response.statusText, headers: response.headers });
}

var jebolFetch = self.fetch;

self.fetch = function (resource, init) {
  var fetched = jebolFetch.call(self, resource, init);
  return resource === jebolModule ? fetched.then(jebolCountWhileDownloading) : fetched;
};

var jebolAsked = new URLSearchParams(self.location.search);

var jebolStartArguments = jebolAsked.has('app') ? jebolReadStartArguments() : Promise.resolve([]);

if (jebolAsked.has('debugged')) {
  jebolStartArguments = jebolStartArguments.then(function (read) {
    return ['debugged=' + jebolAsked.get('debugged')].concat(read);
  });
}

Promise.all([TeaVM.wasmGC.load(jebolModule), jebolStartArguments]).then(function (loaded) {
  var teavm = loaded[0];
  self.fetch = jebolFetch;
  var loadedAt = performance.now();
  jebol = teavm.exports;
  try {
    teavm.exports.main(loaded[1]);
  } catch (problem) {
    var why = problem && problem.stack ? problem.stack : String(problem);
    self.postMessage({ type: 'failed', text: 'booting the interpreter threw: ' + why });
    return;
  }
  self.postMessage({
    type: 'loaded',
    loadMs: Math.round(loadedAt - jebolStartedLoadingAt),
    mainMs: Math.round(performance.now() - loadedAt)
  });
}, function (why) {
  self.fetch = jebolFetch;
  self.postMessage({ type: 'failed', text: 'failed to load the interpreter: ' + why });
});
