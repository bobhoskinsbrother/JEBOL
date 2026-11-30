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
document.querySelectorAll('.pages a').forEach(link => {
  if (link.href.split('#')[0] === location.href.split('#')[0]) link.setAttribute('aria-current', 'page');
});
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
