const vscode = require('vscode');

const THIS_MACHINE = '127.0.0.1';
const WORD_OR_PATH = /[^\s\[\](){}"':;%$@#^,\\\/\d][^\s\[\](){}"':;%$@#^,\\\/]*(\/[^\s\[\](){}"':;%$@#^,\\\/]+)*/;

const readSetting = name => vscode.workspace.getConfiguration('jebol').get(name);

const startDevTools = () => {
  const devTools = readSetting('devTools');
  if (!devTools) {
    throw new Error('Put the path of jebol-dev.jar in the setting jebol.devTools');
  }
  return new vscode.DebugAdapterExecutable(readSetting('java'), ['-jar', devTools, '--debug']);
};

const adapters = {
  createDebugAdapterDescriptor: session => session.configuration.request === 'attach'
    ? new vscode.DebugAdapterServer(session.configuration.port, THIS_MACHINE)
    : startDevTools()
};

const configurations = {
  resolveDebugConfiguration: (folder, configuration) => configuration.type
    ? configuration
    : { name: 'Debug this script', type: 'jebol', request: 'launch', program: '${file}', cwd: '${fileDirname}' }
};

const readable = {
  provideEvaluatableExpression: (document, position) => {
    const range = document.getWordRangeAtPosition(position, WORD_OR_PATH);
    return range && new vscode.EvaluatableExpression(range);
  }
};

exports.activate = context => context.subscriptions.push(
  vscode.debug.registerDebugAdapterDescriptorFactory('jebol', adapters),
  vscode.debug.registerDebugConfigurationProvider('jebol', configurations),
  vscode.languages.registerEvaluatableExpressionProvider('rebol', readable)
);
