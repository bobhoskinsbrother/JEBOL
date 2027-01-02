const docsRoot = new URL('..', document.currentScript.src).href;
const addressOf = path => new URL(path, docsRoot).href;
const currentPage = location.href.split('#')[0].replace(/\/$/, '/index.html');
const element = (name, properties = {}, ...children) => {
  const made = Object.assign(document.createElement(name), properties);
  made.append(...children);
  return made;
};

const listPages = pages => element('ul', {}, ...pages.map(([path, title, children = []]) => {
  const link = element('a', { href: addressOf(path), textContent: title });
  if (link.href === currentPage) link.setAttribute('aria-current', 'page');
  const isOpen = [path, ...children.map(([child]) => child)].some(shown => addressOf(shown) === currentPage);
  return element('li', {}, link, ...(isOpen && children.length > 0 ? [listPages(children)] : []));
}));

const setMenuOpen = open => {
  document.body.classList.toggle('menu-open', open);
  menuButton.setAttribute('aria-expanded', open);
};
const menuButton = element('button', {
  className: 'menu-button',
  type: 'button',
  innerHTML: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3 18h18v-2H3v2zm0-5h18v-2H3v2zm0-7v2h18V6H3z"/></svg>',
  onclick: () => setMenuOpen(!document.body.classList.contains('menu-open'))
});
menuButton.setAttribute('aria-label', 'Pages');
menuButton.setAttribute('aria-expanded', false);
document.addEventListener('keydown', event => { if (event.key === 'Escape') setMenuOpen(false); });

document.head.append(element('link', { rel: 'icon', type: 'image/svg+xml', href: addressOf('assets/icon.svg') }));
const logo = element('a', { className: 'home', href: addressOf('index.html') }, element('picture', {},
  element('source', { srcset: addressOf('assets/logo-dark.svg'), media: '(prefers-color-scheme: dark)' }),
  element('img', { src: addressOf('assets/logo-light.svg'), alt: 'JEBOL', width: 885, height: 260 })));

const drawer = element('nav', { className: 'drawer', id: 'pages-menu' }, logo,
  ...menu.flatMap(([title, pages]) => [element('div', { className: 'group', textContent: title }), listPages(pages)]));
drawer.setAttribute('aria-label', 'Pages');
menuButton.setAttribute('aria-controls', drawer.id);
document.body.prepend(menuButton, drawer, element('div', { className: 'scrim', onclick: () => setMenuOpen(false) }));
const shownInMenu = drawer.querySelector('[aria-current=page]');
if (shownInMenu) drawer.scrollTop = shownInMenu.offsetTop - drawer.clientHeight / 2;

const main = document.querySelector('main');
const headings = [...main.querySelectorAll('h2[id]')];
if (headings.length > 1) {
  main.after(element('aside', { className: 'contents' },
    element('h2', { textContent: 'On this page' }),
    element('ul', {}, ...headings.map(heading =>
      element('li', {}, element('a', { href: '#' + heading.id, textContent: heading.textContent }))))));
}

const pagesInOrder = menu.flatMap(([, pages]) => pages.flatMap(([path, title, children = []]) => [[path, title], ...children]))
  .filter(([path]) => !path.includes('#'));
const position = pagesInOrder.findIndex(([path]) => addressOf(path) === currentPage);
if (position >= 0) {
  const neighbour = (page, rel, arrowed) => page
    ? [element('a', { href: addressOf(page[0]), rel, textContent: arrowed(page[1]) })]
    : [];
  main.append(element('nav', { className: 'next-pages' },
    ...neighbour(pagesInOrder[position - 1], 'prev', title => '← ' + title),
    ...neighbour(pagesInOrder[position + 1], 'next', title => title + ' →')));
}

const systemOfReader = () => /Win/.test(navigator.platform) ? 'Windows'
  : /Mac/.test(navigator.platform) ? 'Mac'
  : /iPhone|iPad/.test(navigator.platform) ? 'iOS'
  : /Android/.test(navigator.userAgent) ? 'Android'
  : 'Linux';
const showTabs = chosen => document.querySelectorAll('.tabs').forEach(group => {
  const panes = [...group.querySelectorAll('.tab')];
  const names = panes.map(pane => pane.dataset.tab);
  const shown = [chosen, systemOfReader()].find(name => names.includes(name)) ?? names[0];
  panes.forEach(pane => pane.classList.toggle('shown', pane.dataset.tab === shown));
  group.querySelectorAll('button').forEach(button => button.setAttribute('aria-selected', button.textContent === shown));
});
const chooseTab = name => {
  showTabs(name);
  try { localStorage.setItem('platform', name); } catch (e) {}
};
const tabChosenBefore = () => {
  try { return localStorage.getItem('platform'); } catch (e) { return null; }
};
document.querySelectorAll('.tabs').forEach(group => {
  const panes = [...group.children];
  panes.forEach(pane => pane.classList.add('tab'));
  group.prepend(element('div', {}, ...panes.map(pane =>
    element('button', { type: 'button', textContent: pane.dataset.tab, onclick: () => chooseTab(pane.dataset.tab) }))));
});
showTabs(tabChosenBefore());

if (window.hljs) {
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
}
