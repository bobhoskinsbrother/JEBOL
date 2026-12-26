(function () {
  const news = new EventSource('jebol-dev/changes?start=' + document.currentScript.dataset.start);
  let startingAgain = false;

  window.addEventListener('beforeunload', leaving => {
    if (startingAgain) {
      leaving.stopImmediatePropagation();
    }
  }, { capture: true });

  news.addEventListener('start-again', () => {
    startingAgain = true;
    news.close();
    location.reload();
  });

  news.addEventListener('problem', said => console.error(said.data));
})();
