const vscode = require('vscode');
const fs = require('fs');
const path = require('path');

const LONGEST_WAIT = 30;
const BREAKPOINT_LINE = 10;

const report = [];
const check = (what, answer, expected) => {
  const right = expected instanceof RegExp ? expected.test(answer) : answer === expected;
  report.push(right ? `  ok    ${what}` : `  FAIL  ${what}: ${JSON.stringify(answer)}, not ${expected}`);
};

const within = (promise, what) => {
  let timer;
  const late = new Promise((_, refuse) => {
    timer = setTimeout(() => refuse(new Error(`nothing within ${LONGEST_WAIT} s: ${what}`)), LONGEST_WAIT * 1000);
  });
  return Promise.race([promise, late]).finally(() => clearTimeout(timer));
};

const stops = [];
const waiting = [];
let printed = '';

let sessionSettled = () => {};
const nextSettledSession = () => new Promise(done => {
  sessionSettled = done;
});

const hear = message => {
  if (message.command === 'configurationDone') {
    sessionSettled();
  }
  if (message.type !== 'event') {
    return;
  }
  if (message.event === 'stopped') {
    waiting.length ? waiting.shift()(message.body) : stops.push(message.body);
  }
  if (message.event === 'output') {
    printed += message.body.output;
  }
};

const press = command => vscode.commands.executeCommand(`workbench.action.debug.${command}`);
const nextStop = () => within(new Promise(stop => stops.length ? stop(stops.shift()) : waiting.push(stop)), 'a stop');
const nextEnd = () => new Promise(end => {
  const listener = vscode.debug.onDidTerminateDebugSession(() => {
    listener.dispose();
    end();
  });
});

const readStop = async () => {
  const stop = await nextStop();
  const session = vscode.debug.activeDebugSession;
  const { stackFrames } = await session.customRequest('stackTrace', { threadId: stop.threadId });
  return {
    session,
    reason: stop.reason,
    frame: stackFrames[0].id,
    at: stackFrames.map(frame => `${frame.name}:${frame.line}`).join(' < ')
  };
};

const evaluate = async (stop, expression) =>
  (await stop.session.customRequest('evaluate', { expression, frameId: stop.frame, context: 'repl' })).result;

const debugScript = async folder => {
  const script = await vscode.workspace.openTextDocument(path.join(folder.uri.fsPath, 'count.reb'));
  await vscode.window.showTextDocument(script);
  check('a .reb file is REBOL', script.languageId, 'rebol');
  vscode.debug.addBreakpoints([new vscode.SourceBreakpoint(
    new vscode.Location(script.uri, new vscode.Position(BREAKPOINT_LINE - 1, 0)))]);
  const end = nextEnd();
  await press('start');
  let stop = await readStop();
  check('F5 without a launch.json stops at the breakpoint', `${stop.reason} ${stop.at}`, 'breakpoint count.reb:10');
  check('a value is evaluated where it stands', await evaluate(stop, 'i + 1'), '2');
  await press('stepInto');
  check('Step Into enters the function', (await readStop()).at, 'double:4 < count.reb:10');
  await press('stepOut');
  check('Step Out leaves it', (await readStop()).at, 'count.reb:11');
  await press('stepOver');
  stop = await readStop();
  check('Step Over goes round the loop', stop.at, 'count.reb:10');
  check('a word is changed', await evaluate(stop, 'total: 100'), '100');
  vscode.debug.removeBreakpoints(vscode.debug.breakpoints);
  await press('continue');
  await within(end, 'the end of the script');
  check('what it prints is shown', printed, /done 110/);
};

const addLaunchConfigurations = async folder => {
  const read = new Promise(done => {
    const listener = vscode.workspace.onDidChangeConfiguration(change => {
      if (change.affectsConfiguration('launch')) {
        listener.dispose();
        done();
      }
    });
  });
  const settings = path.join(folder.uri.fsPath, '.vscode');
  fs.mkdirSync(settings);
  fs.copyFileSync(path.join(__dirname, 'launch.json'), path.join(settings, 'launch.json'));
  await within(read, 'VS Code reading launch.json');
};

const leaveLoop = async stop => {
  check('Pause stops a loop', stop.reason, 'pause');
  await evaluate(stop, 'stop-now?: true');
  await press('continue');
};

const debugApp = async folder => {
  printed = '';
  const end = nextEnd();
  await vscode.debug.startDebugging(folder, 'Debug the app');
  check('stopOnEntry stops at the first line', (await readStop()).reason, 'entry');
  await press('continue');
  await press('pause');
  await leaveLoop(await readStop());
  await within(end, 'the end of the app');
  check('the app has its arguments', printed, /args \["one" "two"]/);
  check('the loop ended', printed, /left the loop/);
};

const attachToApp = async folder => {
  const end = nextEnd();
  const settled = nextSettledSession();
  await vscode.debug.startDebugging(folder, 'Debug an app that is running');
  await within(settled, 'the connection to the app');
  await vscode.debug.activeDebugSession.customRequest('pause', { threadId: 1 });
  const stop = await readStop();
  await leaveLoop(stop);
  await vscode.debug.stopDebugging(stop.session);
  await within(end, 'the end of the connection');
};

const startWithoutDevTools = async folder => {
  await vscode.workspace.getConfiguration('jebol').update('devTools', '', vscode.ConfigurationTarget.Global);
  const refusal = await vscode.debug.startDebugging(folder, 'Debug the app').then(String, error => error.message);
  check('a missing setting is named', refusal, /Put the path of jebol-dev\.jar in the setting jebol\.devTools/);
};

exports.run = async () => {
  vscode.debug.registerDebugAdapterTrackerFactory('jebol', {
    createDebugAdapterTracker: () => ({ onDidSendMessage: hear })
  });
  const folder = vscode.workspace.workspaceFolders[0];
  try {
    check('the extension is installed', String(!!vscode.extensions.getExtension('jebol.vscode-jebol')), 'true');
    await debugScript(folder);
    await addLaunchConfigurations(folder);
    await debugApp(folder);
    await attachToApp(folder);
    await startWithoutDevTools(folder);
    report.push('finished');
  } catch (error) {
    report.push(`  FAIL  ${error.message}`, `  it printed: ${printed}`);
  }
  fs.writeFileSync(process.env.JEBOL_CHECK_REPORT, `${report.join('\n')}\n`);
};
