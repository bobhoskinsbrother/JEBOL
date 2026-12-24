const guideRoot = new URL('.', document.currentScript.src).href;
const guidePages = [
  ['Start', [
    ['index.html', 'Overview'],
    ['running.html', 'Running scripts']
  ]],
  ['The language', [
    ['language.html', 'The REBOL language'],
    ['language.html#differences', 'Differences from Oldes’ Rebol']
  ]],
  ['Writing apps', [
    ['interfaces.html', 'User interfaces'],
    ['device.html', 'Device services'],
    ['access.html', 'What a script can access'],
    ['developing.html', 'Reloading as you write'],
    ['debugging.html', 'Debugging'],
    ['debugging-in-intellij.html', 'Debugging in IntelliJ'],
    ['debugging-in-vscode.html', 'Debugging in VS Code'],
    ['debugging-with-an-llm.html', 'Debugging with an LLM'],
    ['apps.html', 'Packaging an app']
  ]],
  ['In Java', [
    ['java.html', 'Embedding JEBOL']
  ]],
  ['Builds and parts', [
    ['builds.html', 'Jars and builds'],
    ['compressors.html', 'Optional compressors'],
    ['extensions/index.html', 'Extensions', [
      ['extensions/blend2d.html', 'blend2d'],
      ['extensions/blurhash.html', 'blurhash'],
      ['extensions/brotli.html', 'brotli'],
      ['extensions/bzip2.html', 'bzip2'],
      ['extensions/deflate.html', 'deflate'],
      ['extensions/easing.html', 'easing'],
      ['extensions/mathpresso.html', 'mathpresso'],
      ['extensions/postgres.html', 'postgres'],
      ['extensions/sqlite.html', 'sqlite'],
      ['extensions/vault.html', 'vault'],
      ['extensions/zlib-ng.html', 'zlib-ng'],
      ['extensions/zstd.html', 'zstd']
    ]]
  ]]
];
const currentPage = location.href.split('#')[0].replace(/\/$/, '/index.html');
const listPages = pages => {
  const list = document.createElement('ul');
  pages.forEach(([path, title, children = []]) => {
    const item = document.createElement('li');
    const link = document.createElement('a');
    link.href = guideRoot + path;
    link.textContent = title;
    if (link.href === currentPage) link.setAttribute('aria-current', 'page');
    item.append(link);
    const isOpen = [path, ...children.map(([child]) => child)].some(shown => guideRoot + shown === currentPage);
    if (children.length > 0 && isOpen) item.append(listPages(children));
    list.append(item);
  });
  return list;
};
const sideNavigation = document.querySelector('.pages');
guidePages.forEach(([title, pages]) => {
  const group = document.createElement('div');
  group.className = 'group';
  group.textContent = title;
  sideNavigation.append(group, listPages(pages));
});
hljs.registerLanguage('rebol', () => {
  const word = "[A-Za-z?!*+\\-=<>~&|][A-Za-z0-9?!*+\\-=<>~&|'.]*";
  return {
    name: 'REBOL',
    contains: [
      { scope: 'comment', begin: /;/, end: /$/ },
      { scope: 'meta', begin: /^>> |^== / },
      { scope: 'string', begin: /"/, end: /"/, contains: [{ begin: /\^./ }] },
      { scope: 'string', begin: /\{/, end: /\}/, contains: [{ begin: /\^./ }, 'self'] },
      { scope: 'string', begin: /#"/, end: /"/ },
      { scope: 'number', begin: /#\{/, end: /\}/ },
      { scope: 'link', begin: /[a-z][a-z0-9+.-]*:\/\/[^\s\[\]()"]*/ },
      { scope: 'symbol', begin: /%[^\s\[\]()"]+/ },
      { scope: 'string', begin: /[\w.+-]+@[\w.-]+/ },
      { scope: 'tag', begin: /<[a-z][^>\s]*>/ },
      { scope: 'number', begin: /\$\d[\d.,]*|\b\d+-[A-Za-z]{3}-\d+|\b\d+:\d+(:\d+)?|\b\d+x\d+\b|\b\d+(\.\d+){2,}|\b\d+(\.\d+)?%?/ },
      { scope: 'type', begin: new RegExp(word + '!') },
      { scope: 'variable', begin: new RegExp(word + ':(?=\\s|$)') },
      { scope: 'symbol', begin: new RegExp("'" + word) },
      { scope: 'attr', begin: new RegExp('(?<![\\w)\\]])/' + word) }
    ]
  };
});
document.querySelectorAll('pre[class^=language-]').forEach(pre => hljs.highlightElement(pre));
const sections = document.querySelectorAll('main h2[id]');
const toc = document.querySelector('.toc');
if (toc && sections.length > 0) {
  const heading = document.createElement('h2');
  heading.textContent = 'On this page';
  const list = document.createElement('ul');
  sections.forEach(section => {
    const item = document.createElement('li');
    const link = document.createElement('a');
    link.href = '#' + section.id;
    link.textContent = section.textContent;
    item.append(link);
    list.append(item);
  });
  toc.append(heading, list);
}
document.querySelectorAll('.tabs').forEach(group => {
  const panes = [...group.children];
  const bar = document.createElement('div');
  panes.forEach(pane => {
    pane.classList.add('tab');
    const button = document.createElement('button');
    button.textContent = pane.dataset.tab;
    button.onclick = () => show(pane.dataset.tab);
    bar.append(button);
  });
  group.prepend(bar);
});
function show(name) {
  document.querySelectorAll('.tabs').forEach(group => {
    group.querySelectorAll('.tab').forEach(pane => pane.classList.toggle('shown', pane.dataset.tab === name));
    group.querySelectorAll('button').forEach(button => button.setAttribute('aria-selected', button.textContent === name));
  });
  try { localStorage.setItem('platform', name); } catch (e) {}
}
let start = 'Linux';
try { start = localStorage.getItem('platform') || (/Win/.test(navigator.platform) ? 'Windows' : /Mac/.test(navigator.platform) ? 'Mac' : /Android/.test(navigator.userAgent) ? 'Android' : 'Linux'); } catch (e) {}
show(start);
