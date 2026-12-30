const vscode = require('vscode');
const { execFile } = require('node:child_process');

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

const debugTheOpenApp = session => {
  const { port, cwd } = session.configuration;
  if (port !== undefined) {
    return new vscode.DebugAdapterServer(port, THIS_MACHINE);
  }
  const tools = readSetting('workbenchTools');
  if (!tools) {
    throw new Error('Put the path of jebol-devtools.jar in the setting jebol.workbenchTools');
  }
  const folder = cwd || session.workspaceFolder?.uri.fsPath;
  if (!folder) {
    throw new Error('Open the app folder in VS Code or give its path as cwd');
  }
  return new Promise((resolve, reject) => {
    execFile(readSetting('java'), ['-jar', tools, 'get-debug-port', folder], { timeout: 40000 },
      (error, output, errors) => {
        if (error) {
          reject(new Error(output.trim() || errors.trim() || error.message));
          return;
        }
        const address = output.trim();
        const found = Number(address);
        if (!/^\d+$/.test(address) || found < 1 || found > 65535) {
          reject(new Error('The dev tools did not give a debugger port'));
          return;
        }
        resolve(new vscode.DebugAdapterServer(found, THIS_MACHINE));
      });
  });
};

const adapters = {
  createDebugAdapterDescriptor: session => session.configuration.request === 'attach'
    ? debugTheOpenApp(session)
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
