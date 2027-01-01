(function () {
  const canvas = document.getElementById('screen');
  const screen = new JebolScreen(canvas);
  const loading = new JebolLoading(document.getElementById('loading'));
  const pageOpenedAt = performance.now();

  let unfinished = '';

  function print(text, toErrors) {
    const lines = (unfinished + text).split('\n');
    unfinished = lines.pop();
    lines.forEach(line => toErrors ? console.error(line) : console.log(line));
  }

  function finishTheLine() {
    if (unfinished !== '') {
      console.log(unfinished);
      unfinished = '';
    }
  }

  const editor = window.jebolEditor || null;
  const worker = new Worker('jebol-worker.js?app'
      + (editor ? '&debugged=' + encodeURIComponent(editor.folder) : ''));

  function postToWorker(fields) {
    worker.postMessage(fields);
  }

  function tellEditorOfFailure(why) {
    if (editor) {
      editor.fail(why);
    }
  }

  const asks = new JebolAsks({ canvas: canvas, answer: postToWorker, tell: postToWorker, key: postToWorker });
  const navigation = new JebolNavigation({ tell: postToWorker, tellAsThePageGoes: postToWorker });

  function hearWorker(message) {
    const said = typeof message.data === 'string' ? JSON.parse(message.data) : message.data;
    if (said.type === 'paint') {
      loading.finish();
      screen.paint(said.picture);
    } else if (said.type === 'downloading') {
      loading.reportDownload(said.received, said.total, said.done);
    } else if (said.type === 'ask') {
      asks.take(said);
    } else if (said.type === 'typing') {
      asks.holdTyping(said);
    } else if (said.type === 'cursor') {
      screen.useCursor(said);
    } else if (said.type === 'function-keys') {
      input.captureFunctionKeys(said.keys);
    } else if (said.type === 'navigate' || said.type === 'guard' || said.type === 'title') {
      navigation.take(said);
    } else if (said.type === 'printed') {
      print(said.text, said.stream === 'error');
    } else if (said.type === 'booted') {
      print('booted in ' + Math.round(performance.now() - pageOpenedAt) + ' ms\n');
      loading.say('Starting the app');
      const ready = editor
          ? editor.begin(message => postToWorker({ type: 'editor', message: message }))
          : Promise.resolve();
      ready.then(() => postToWorker({ type: 'run-app' }));
    } else if (said.type === 'to-editor') {
      editor.take(said.message);
    } else if (said.type === 'loaded') {
      print('worker loaded in ' + said.loadMs + ' ms and started the interpreter in '
          + said.mainMs + ' ms\n');
    } else if (said.type === 'finished') {
      input.captureFunctionKeys([]);
      asks.endApp();
      loading.finish();
      print(said.text);
      finishTheLine();
    } else if (said.type === 'failed') {
      input.captureFunctionKeys([]);
      asks.endApp();
      loading.fail('JEBOL could not start: ' + said.text);
      finishTheLine();
      console.error('failed ' + said.text);
      tellEditorOfFailure(said.text);
    }
  }

  worker.onmessage = hearWorker;

  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('jebol-service-worker.js').catch(problem =>
        console.error('the service worker could not be registered: ' + problem));
    navigator.serviceWorker.addEventListener('message', event => {
      if (event.data && event.data.type === 'job-offered') {
        asks.holdJob(event.data, event.ports[0]);
      } else if (event.data && event.data.type === 'notification') {
        postToWorker({ type: 'notification', answer: event.data.answer, key: event.data.key });
      }
    });
  }
  window.addEventListener('pagehide', () => asks.handJobsBack());
  worker.onerror = problem => {
    input.captureFunctionKeys([]);
    asks.endApp();
    loading.fail('JEBOL could not start: ' + problem.message);
    finishTheLine();
    console.error('worker error ' + problem.message);
    tellEditorOfFailure(problem.message);
  };
  navigation.arrive();

  const input = new JebolInput(canvas, postToWorker);
  input.reportViewportSize();
})();
