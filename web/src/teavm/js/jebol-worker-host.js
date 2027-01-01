var inbox = [];
var waitingAnswers = new Map();

const jebolDescend = new WebAssembly.Instance(new WebAssembly.Module(new Uint8Array([
  0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00,
  0x01, 0x06, 0x01, 0x60, 0x01, 0x7f, 0x01, 0x7f,
  0x03, 0x02, 0x01, 0x00,
  0x07, 0x08, 0x01, 0x04, 0x64, 0x6f, 0x77, 0x6e, 0x00, 0x00,
  0x0a, 0x17, 0x01, 0x15, 0x00,
  0x20, 0x00, 0x45, 0x04, 0x7f, 0x41, 0x00,
  0x05, 0x20, 0x00, 0x41, 0x01, 0x6b, 0x10, 0x00, 0x41, 0x01, 0x6a, 0x0b, 0x0b,
]))).exports.down;

const jebolShareOfTheStackToSpare = 0.2;
const jebolMillisecondsUntilTheBrowserHasCompiledItWell = 25;
const jebolLevelsToSpare = Math.floor(jebolMeasureStack() * jebolShareOfTheStackToSpare);

function jebolMeasureStack() {
  var most = 0;
  var started = performance.now();
  do {
    most = Math.max(most, jebolCountLevelsThatFit());
  } while (performance.now() - started < jebolMillisecondsUntilTheBrowserHasCompiledItWell);
  return most;
}

function jebolCountLevelsThatFit() {
  var levels = 1024;
  while (jebolCanDescend(levels * 2)) levels *= 2;
  for (var more = levels / 2; more >= 256; more /= 2) {
    if (jebolCanDescend(levels + more)) levels += more;
  }
  return levels;
}

function jebolCanDescend(levels) {
  try {
    jebolDescend(levels);
    return true;
  } catch (tooDeep) {
    return false;
  }
}

function jebolHasStackToSpare() {
  return jebolCanDescend(jebolLevelsToSpare);
}

function jebolAsk(number, written) {
  return new Promise(function (answered) {
    waitingAnswers.set(number, answered);
    self.postMessage(written);
  });
}

function jebolAnswer(said) {
  var waiting = waitingAnswers.get(said.ask);
  if (waiting) {
    waitingAnswers.delete(said.ask);
    waiting(JSON.stringify(said));
  }
}

var jebolApp = null;
var jebolAppFiles = new Map();

function jebolAddressOf(name) {
  return name.split('/').map(encodeURIComponent).join('/');
}

async function jebolFetchAppFile(name) {
  var response = await fetch(jebolAddressOf(name));
  if (response.ok) {
    jebolAppFiles.set(name, new Int8Array(await response.arrayBuffer()));
  } else {
    self.postMessage({
      type: 'printed', stream: 'error', text: 'the site has no ' + name + ', which its app.json lists\n'
    });
  }
}

function jebolListAppTests() {
  return jebolApp && jebolApp.tests || [];
}

function jebolListAppFiles() {
  return Array.from(new Set(Array.from(jebolAppFiles.keys()).concat(jebolListAppTests())));
}

function jebolReadAppFile(name) {
  if (!jebolAppFiles.has(name) && jebolListAppTests().includes(name)) {
    jebolFetchAppFileNow(name);
  }
  return jebolAppFiles.get(name) || null;
}

function jebolFetchAppFileNow(name) {
  var asking = new XMLHttpRequest();
  asking.open('GET', jebolAddressOf(name), false);
  asking.responseType = 'arraybuffer';
  asking.send();
  if (asking.status === 200) {
    jebolAppFiles.set(name, new Int8Array(asking.response));
  }
}

var JEBOL_FILES_FETCHED_AT_ONCE = 32;

async function jebolFetchAppFiles(names) {
  var waiting = names.values();
  async function fetchUntilNoneWaits() {
    for (var name of waiting) {
      await jebolFetchAppFile(name);
    }
  }
  await Promise.all(Array.from({ length: JEBOL_FILES_FETCHED_AT_ONCE }, fetchUntilNoneWaits));
}

async function jebolReadStartArguments() {
  jebolApp = await (await fetch('app.json')).json();
  await jebolFetchAppFiles(jebolApp.files);
  return Array.isArray(jebolApp.requires) ? ['only-extensions'].concat(jebolApp.requires) : [];
}

async function jebolReadEntry() {
  var response = await fetch(jebolAddressOf(jebolApp.entry));
  if (!response.ok) {
    throw new Error('the site has no ' + jebolApp.entry + ', which is the script the app starts from');
  }
  return response.text();
}

var jebolStoreRoot = null;

function jebolStoreRootDirectory() {
  if (!jebolStoreRoot) {
    jebolStoreRoot = navigator.storage.getDirectory();
  }
  return jebolStoreRoot;
}

function jebolStoreSegments(path) {
  return path.split('/').filter(function (segment) { return segment.length > 0; });
}

async function jebolStoreDirectoryFor(path, create) {
  var directory = await jebolStoreRootDirectory();
  for (const segment of jebolStoreSegments(path)) {
    directory = await directory.getDirectoryHandle(segment, { create: create });
  }
  return directory;
}

async function jebolStoreFileFor(path, create) {
  var segments = jebolStoreSegments(path);
  var name = segments.pop();
  var directory = await jebolStoreDirectoryFor(segments.join('/'), create);
  return directory.getFileHandle(name, { create: create });
}

function jebolStoreHasSyncHandles(file) {
  return typeof file.createSyncAccessHandle === 'function';
}

async function jebolStoreRead(file) {
  if (!jebolStoreHasSyncHandles(file)) {
    return new Int8Array(await (await file.getFile()).arrayBuffer());
  }
  var access = await file.createSyncAccessHandle();
  var octets = new Int8Array(access.getSize());
  access.read(octets, { at: 0 });
  access.close();
  return octets;
}

async function jebolStoreReplace(file, octets) {
  if (!jebolStoreHasSyncHandles(file)) {
    var writing = await file.createWritable();
    await writing.write(octets);
    await writing.close();
    return;
  }
  var access = await file.createSyncAccessHandle();
  access.truncate(0);
  access.write(octets, { at: 0 });
  access.flush();
  access.close();
}

async function jebolStoreEverything() {
  var found = [];
  async function walk(directory, path) {
    for await (const entry of directory.entries()) {
      var name = entry[0];
      var handle = entry[1];
      if (handle.kind === 'directory') {
        found.push({ path: path + name + '/', directory: true, octets: new Int8Array() });
        await walk(handle, path + name + '/');
      } else {
        found.push({ path: path + name, directory: false, octets: await jebolStoreRead(handle) });
      }
    }
  }
  try {
    await walk(await jebolStoreRootDirectory(), '/');
    return { failed: null, entries: found };
  } catch (problem) {
    return { failed: String(problem && problem.message || problem), entries: [] };
  }
}

async function jebolStoreWrite(path, octets) {
  try {
    await jebolStoreReplace(await jebolStoreFileFor(path, true), octets);
    return { failed: null };
  } catch (problem) {
    return { failed: String(problem && problem.message || problem) };
  }
}

async function jebolStoreMakeDirectory(path) {
  try {
    await jebolStoreDirectoryFor(path, true);
    return { failed: null };
  } catch (problem) {
    return { failed: String(problem && problem.message || problem) };
  }
}

async function jebolStoreRemove(path) {
  try {
    var segments = jebolStoreSegments(path);
    var name = segments.pop();
    var directory = await jebolStoreDirectoryFor(segments.join('/'), false);
    await directory.removeEntry(name, { recursive: true });
    return { failed: null };
  } catch (problem) {
    return { failed: String(problem && problem.message || problem) };
  }
}

var jebolDigestNames = {
  'sha1': 'SHA-1', 'sha256': 'SHA-256', 'sha384': 'SHA-384', 'sha512': 'SHA-512'
};

async function jebolDigest(method, octets) {
  try {
    var taken = await crypto.subtle.digest(jebolDigestNames[method], octets);
    return { failed: null, octets: new Int8Array(taken) };
  } catch (problem) {
    return { failed: String(problem && problem.message || problem), octets: new Int8Array() };
  }
}

async function jebolKeyedDigest(method, key, octets) {
  try {
    var imported = await crypto.subtle.importKey('raw', key,
        { name: 'HMAC', hash: { name: jebolDigestNames[method] } }, false, ['sign']);
    var signed = await crypto.subtle.sign('HMAC', imported, octets);
    return { failed: null, octets: new Int8Array(signed) };
  } catch (problem) {
    return { failed: String(problem && problem.message || problem), octets: new Int8Array() };
  }
}

async function jebolDecodeImage(octets) {
  try {
    var bitmap = await createImageBitmap(new Blob([octets]),
        { premultiplyAlpha: 'none', colorSpaceConversion: 'none' });
    var canvas = new OffscreenCanvas(bitmap.width, bitmap.height);
    var brush = canvas.getContext('2d', { colorSpace: 'srgb' });
    brush.drawImage(bitmap, 0, 0);
    var pixels = brush.getImageData(0, 0, bitmap.width, bitmap.height).data;
    return { failed: null, wide: bitmap.width, high: bitmap.height,
      rgba: new Int8Array(pixels.buffer, pixels.byteOffset, pixels.length) };
  } catch (problem) {
    return { failed: String(problem && problem.message || problem), wide: 0, high: 0, rgba: new Int8Array() };
  }
}

async function jebolEncodeImage(rgba, wide, high, mediaType) {
  try {
    var canvas = new OffscreenCanvas(wide, high);
    var brush = canvas.getContext('2d', { colorSpace: 'srgb' });
    brush.putImageData(new ImageData(new Uint8ClampedArray(rgba.buffer, rgba.byteOffset, rgba.length),
        wide, high), 0, 0);
    var written = await canvas.convertToBlob({ type: mediaType });
    if (written.type !== mediaType) {
      return { failed: 'this browser wrote ' + written.type + ' instead', octets: new Int8Array() };
    }
    return { failed: null, octets: new Int8Array(await written.arrayBuffer()) };
  } catch (problem) {
    return { failed: String(problem && problem.message || problem), octets: new Int8Array() };
  }
}

var jebolCarriedFonts = {};

function jebolLoadCarriedFont(isFixedWidth) {
  var name = isFixedWidth ? 'Jebol Carried Fixed' : 'Jebol Carried';
  if (!jebolCarriedFonts[name]) {
    var face = new FontFace(name, isFixedWidth ? 'url(NotoSansMono-Regular.ttf)' : 'url(NotoSans-Regular.ttf)');
    self.fonts.add(face);
    jebolCarriedFonts[name] = face.load();
  }
  return jebolCarriedFonts[name];
}

var jebolMeasuringBrush = null;

function jebolMeasureText(text, size, bold, italic, isFixedWidth) {
  if (jebolMeasuringBrush === null) {
    jebolMeasuringBrush = new OffscreenCanvas(1, 1).getContext('2d');
  }
  jebolMeasuringBrush.font = JebolPainter.fontFor(
    { size: size, bold: bold, italic: italic, 'fixed-width': isFixedWidth });
  var measured = jebolMeasuringBrush.measureText(text);
  return { wide: measured.width, ascent: measured.fontBoundingBoxAscent, descent: measured.fontBoundingBoxDescent };
}

async function jebolPaintOffscreen(pictureJson) {
  try {
    await jebolLoadCarriedFont(false);
    var picture = JSON.parse(pictureJson);
    if (JebolPainter.usesFixedWidthFont(picture.paint)) await jebolLoadCarriedFont(true);
    var canvas = new OffscreenCanvas(picture.wide, picture.high);
    var brush = canvas.getContext('2d', { colorSpace: 'srgb' });
    brush.fillStyle = '#ffffff';
    brush.fillRect(0, 0, picture.wide, picture.high);
    new JebolPainter(brush).paintCalls(picture.paint);
    var pixels = brush.getImageData(0, 0, picture.wide, picture.high).data;
    return { failed: null, rgba: new Int8Array(pixels.buffer, pixels.byteOffset, pixels.length) };
  } catch (problem) {
    return { failed: String(problem && problem.message || problem), rgba: new Int8Array() };
  }
}
