const MOST_ASKS_OF_A_SAVE_PICKER = 10;
const CAMERA_FIRST_FRAME_WAIT = 10000;
const SELECT_ALL = 1;

class JebolAsks {

  constructor(page) {
    this.page = page;
    this.typingHeld = false;
    this.savedHandles = new Map();
    this.midiAccess = null;
    this.midiConnections = new Map();
    this.midiConnectionsMade = 0;
    this.cameraStreams = new Map();
    this.cameraStreamsOpened = 0;
    this.prompt = null;
    this.typing = null;
    this.jobs = [];
    this.appHasEnded = false;
  }

  take(ask) {
    const kind = 'answer' + ask.kind.split('-').map(word => word[0].toUpperCase() + word.slice(1)).join('');
    if (typeof this[kind] !== 'function') {
      this.refuse(ask, 'this page has no answer for ' + ask.kind);
      return;
    }
    Promise.resolve()
        .then(() => this[kind](ask))
        .catch(problem => this.refuse(ask, String(problem && problem.message || problem)));
  }

  isTyping() {
    return this.typingHeld;
  }

  holdTyping(said) {
    const typing = this.typingInput();
    if (said.moved) {
      this.placePasswordInput(typing, said.password);
      return;
    }
    this.typingHeld = said.held;
    typing.setAttribute('aria-label', said.heading || 'Type into the form on the screen');
    if (said.password) {
      this.layPasswordInput(typing, said.password);
    } else {
      JebolAsks.hideInput(typing);
    }
    if (said.held) {
      typing.value = '';
      typing.focus({ preventScroll: true });
    } else {
      typing.blur();
    }
  }

  layPasswordInput(typing, field) {
    typing.setAttribute('autocomplete', field.holdsText ? 'new-password' : 'current-password');
    typing.setAttribute('type', 'password');
    typing.style.cssText = 'position:fixed;box-sizing:border-box;margin:0;border:0;padding:0;outline:0;'
        + 'font-size:16px;color:transparent;background:transparent;caret-color:transparent;pointer-events:none';
    this.placePasswordInput(typing, field);
  }

  placePasswordInput(typing, field) {
    const canvas = this.page.canvas.getBoundingClientRect();
    Object.assign(typing.style, {
      left: canvas.left + field.left + 'px',
      top: canvas.top + field.top + 'px',
      width: field.wide + 'px',
      height: field.high + 'px'
    });
  }

  static hideInput(typing) {
    typing.setAttribute('type', 'text');
    typing.setAttribute('autocomplete', 'off');
    typing.style.cssText = 'position:fixed;left:0;bottom:0;width:1px;height:1px;opacity:0;border:0;padding:0;'
        + 'font-size:16px;z-index:-1';
  }

  static isFilledByPasswordManager(typing, changed) {
    return typing.type === 'password'
        && (!changed.inputType || changed.inputType === 'insertReplacementText');
  }

  give(ask, fields) {
    this.page.answer(Object.assign({ type: 'answer', ask: ask.ask, answer: 'given' }, fields || {}));
  }

  decline(ask) {
    this.page.answer({ type: 'answer', ask: ask.ask, answer: 'declined' });
  }

  refuse(ask, why) {
    this.page.answer({ type: 'answer', ask: ask.ask, answer: 'refused', why: why });
  }

  async periodicSync() {
    if (!('serviceWorker' in navigator)) {
      throw new Error('this browser has no service workers, so no Periodic Background Sync');
    }
    const registration = await navigator.serviceWorker.ready;
    if (!registration.periodicSync) {
      throw new Error('this browser has no Periodic Background Sync');
    }
    return registration.periodicSync;
  }

  async scheduledTags(sync) {
    const tags = await sync.getTags();
    return tags.map(tag => {
      try {
        return { tag: tag, scheduled: JSON.parse(tag) };
      } catch (notJebols) {
        return null;
      }
    }).filter(each => each !== null && typeof each.scheduled.name === 'string');
  }

  async answerSchedule(ask) {
    const sync = await this.periodicSync();
    const permission = await navigator.permissions.query({ name: 'periodic-background-sync' });
    if (permission.state !== 'granted') {
      throw new Error('this browser has not allowed the app Periodic Background Sync');
    }
    for (const each of await this.scheduledTags(sync)) {
      if (each.scheduled.name === ask.name) {
        await sync.unregister(each.tag);
      }
    }
    const tag = JSON.stringify({ name: ask.name, timing: ask.timing, script: ask.script });
    await sync.register(tag, { minInterval: Number(ask.interval) });
    this.give(ask);
  }

  async answerCancelScheduled(ask) {
    const sync = await this.periodicSync();
    const found = (await this.scheduledTags(sync)).filter(each => each.scheduled.name === ask.name);
    for (const each of found) {
      await sync.unregister(each.tag);
    }
    if (found.length > 0) {
      this.give(ask);
    } else {
      this.decline(ask);
    }
  }

  async answerListScheduled(ask) {
    const sync = await this.periodicSync();
    this.give(ask, { scheduled: (await this.scheduledTags(sync)).map(each => each.scheduled) });
  }

  holdJob(offered, offerer) {
    if (this.appHasEnded) {
      offerer.postMessage('refused');
      return;
    }
    this.jobs.push({ name: offered.name, takeBefore: offered.takeBefore, taken: false, offerer: offerer });
    this.page.tell({ type: 'fired', kind: 'job', name: offered.name });
  }

  handJobsBack() {
    this.jobs.forEach(job => job.offerer.postMessage('refused'));
    this.jobs = [];
  }

  endApp() {
    this.appHasEnded = true;
    this.handJobsBack();
  }

  answerTakeJob(ask) {
    this.jobs = this.jobs.filter(job => job.taken || Date.now() < job.takeBefore);
    const job = this.jobs.find(each => each.name === ask.name && !each.taken);
    if (!job) {
      this.decline(ask);
      return;
    }
    job.taken = true;
    job.offerer.postMessage('taken');
    this.give(ask);
  }

  answerFinishJob(ask) {
    const job = this.jobs.find(each => each.name === ask.name && each.taken);
    if (job) {
      job.offerer.postMessage('finished');
      this.jobs = this.jobs.filter(each => each !== job);
    }
    this.give(ask);
  }

  answerColour(ask) {
    const prompt = this.showPrompt('The app asks you to choose a colour.', 'Use this colour', ['colour', 'hex']);
    const suggested = ask.suggested || '#000000';
    prompt.colour.value = suggested;
    prompt.hex.value = suggested;
    prompt.onYes = () => this.give(ask, { colour: prompt.colour.value.toLowerCase() });
    prompt.onNo = () => this.decline(ask);
  }

  answerOpenFiles(ask) {
    const prompt = this.showPrompt(ask.many ? 'The app asks you to choose files.' : 'The app asks you to choose a file.',
        'Choose…', ['file']);
    prompt.file.value = '';
    prompt.file.multiple = !!ask.many;
    if (ask.accept) {
      prompt.file.setAttribute('accept', ask.accept);
    } else {
      prompt.file.removeAttribute('accept');
    }
    prompt.onYes = () => { prompt.file.click(); return 'stay'; };
    prompt.onNo = () => this.decline(ask);
    prompt.onCancel = () => this.decline(ask);
    prompt.onFiles = async chosen => {
      const files = [];
      for (const file of chosen) {
        files.push({ name: file.name, octets: this.asBase64(new Uint8Array(await file.arrayBuffer())) });
      }
      this.give(ask, { files: files });
    };
  }

  answerOpenFolder(ask) {
    const prompt = this.showPrompt('The app asks you to choose a folder.', 'Choose…', ['folder']);
    prompt.folder.value = '';
    prompt.onYes = () => { prompt.folder.click(); return 'stay'; };
    prompt.onNo = () => this.decline(ask);
    prompt.onCancel = () => this.decline(ask);
    prompt.onFiles = async chosen => {
      const files = [];
      for (const file of chosen) {
        files.push({ path: file.webkitRelativePath || file.name,
          octets: this.asBase64(new Uint8Array(await file.arrayBuffer())) });
      }
      this.give(ask, { files: files });
    };
  }

  answerSaveFile(ask) {
    const prompt = this.showPrompt('The app asks where to save ' + ask.name + '.', 'Save…', ['name']);
    prompt.name.value = ask.name;
    prompt.onNo = () => this.decline(ask);
    prompt.onYes = () => {
      const named = prompt.name.value.trim() || ask.name;
      if (typeof window.showSaveFilePicker !== 'function') {
        this.give(ask, { name: named });
        return;
      }
      this.openSavePicker(named, MOST_ASKS_OF_A_SAVE_PICKER).then(handle => {
        this.savedHandles.set(handle.name, handle);
        this.give(ask, { name: handle.name });
      }, problem => {
        if (problem && problem.name === 'AbortError') {
          this.decline(ask);
        } else {
          this.refuse(ask, 'the browser refused its save picker: ' + (problem && problem.message || problem));
        }
      });
    };
  }

  openSavePicker(named, asksLeft) {
    return window.showSaveFilePicker({ suggestedName: named }).catch(problem => {
      const clickIsStillLive = !!navigator.userActivation && navigator.userActivation.isActive;
      if (problem && problem.name === 'NotAllowedError' && clickIsStillLive && asksLeft > 1) {
        return this.openSavePicker(named, asksLeft - 1);
      }
      throw problem;
    });
  }

  async answerSendSavedFile(ask) {
    const octets = this.fromBase64(ask.octets || '');
    const handle = this.savedHandles.get(ask.name);
    if (handle) {
      const writing = await handle.createWritable();
      await writing.write(octets);
      await writing.close();
      this.give(ask);
      return;
    }
    const link = document.createElement('a');
    link.href = URL.createObjectURL(new Blob([octets]));
    link.download = ask.name;
    link.style.display = 'none';
    document.body.appendChild(link);
    link.click();
    setTimeout(() => { URL.revokeObjectURL(link.href); link.remove(); }, 60000);
    this.give(ask);
  }

  answerOpenTab(ask) {
    const shown = ask.target || ask.name;
    const prompt = this.showPrompt('The app asks to open ' + shown + ' in a new tab.', 'Open', []);
    prompt.onNo = () => this.decline(ask);
    prompt.onYes = () => {
      const address = ask.target
          || URL.createObjectURL(new Blob([this.fromBase64(ask.octets || '')], { type: this.mediaTypeFor(ask.name) }));
      const opened = window.open(address, '_blank');
      if (opened) {
        opened.opener = null;
        this.give(ask);
      } else {
        this.refuse(ask, 'the browser blocked the new window');
      }
    };
  }

  answerClipboardRead(ask) {
    if (!navigator.clipboard || typeof navigator.clipboard.readText !== 'function') {
      this.refuse(ask, 'this browser has no clipboard to read');
      return;
    }
    const prompt = this.showPrompt('The app asks to read what you copied.', 'Paste', []);
    prompt.onNo = () => this.decline(ask);
    prompt.onYes = () => {
      navigator.clipboard.readText().then(text => this.give(ask, { text: text }),
          problem => this.declineOrRefuse(ask, problem));
    };
  }

  answerClipboardWrite(ask) {
    if (!navigator.clipboard || typeof navigator.clipboard.writeText !== 'function') {
      this.refuse(ask, 'this browser has no clipboard to write');
      return;
    }
    navigator.clipboard.writeText(ask.text).then(() => this.give(ask), () => {
      const prompt = this.showPrompt('The app asks to put text where you can paste it.', 'Copy', []);
      prompt.onNo = () => this.decline(ask);
      prompt.onYes = () => {
        navigator.clipboard.writeText(ask.text).then(() => this.give(ask),
            problem => this.declineOrRefuse(ask, problem));
      };
    });
  }

  declineOrRefuse(ask, problem) {
    if (problem && (problem.name === 'NotAllowedError' || problem.name === 'SecurityError')) {
      this.decline(ask);
    } else {
      this.refuse(ask, String(problem && problem.message || problem));
    }
  }

  async notifyingRegistration(ask) {
    if (!('serviceWorker' in navigator) || typeof Notification === 'undefined') {
      this.refuse(ask, 'this browser has no notifications');
      return null;
    }
    return navigator.serviceWorker.ready;
  }

  askToNotify() {
    return new Promise(answered => {
      const prompt = this.showPrompt('The app asks to show you notifications.', 'Allow…', []);
      prompt.onYes = () => Notification.requestPermission().then(answered, () => answered('denied'));
      prompt.onNo = () => answered('denied');
      prompt.onCancel = () => answered('denied');
    });
  }

  async answerNotificationShow(ask) {
    const registration = await this.notifyingRegistration(ask);
    if (!registration) {
      return;
    }
    const permission = Notification.permission === 'default' ? await this.askToNotify() : Notification.permission;
    if (permission !== 'granted') {
      this.decline(ask);
      return;
    }
    const shown = { tag: ask.key, data: { jebolKey: ask.key } };
    if (typeof ask.body === 'string') {
      shown.body = ask.body;
    }
    await registration.showNotification(ask.title, shown);
    this.give(ask);
  }

  async answerNotificationClose(ask) {
    const registration = await this.notifyingRegistration(ask);
    if (!registration) {
      return;
    }
    (await registration.getNotifications({ tag: ask.key })).forEach(shown => shown.close());
    this.give(ask);
  }

  positionFields(position) {
    const fields = {
      latitude: String(position.coords.latitude),
      longitude: String(position.coords.longitude),
      accuracy: String(position.coords.accuracy),
      time: String(position.timestamp)
    };
    if (typeof position.coords.altitude === 'number') {
      fields.altitude = String(position.coords.altitude);
    }
    return fields;
  }

  answerLocationFailure(ask, failure) {
    if (failure.code === failure.PERMISSION_DENIED) {
      this.decline(ask);
    } else if (failure.code === failure.TIMEOUT) {
      this.give(ask, { timedOut: 'yes' });
    } else {
      this.refuse(ask, 'location is off');
    }
  }

  answerLocationRead(ask) {
    if (!navigator.geolocation) {
      this.refuse(ask, 'this browser has no location');
      return;
    }
    navigator.geolocation.getCurrentPosition(
        position => this.give(ask, this.positionFields(position)),
        failure => this.answerLocationFailure(ask, failure),
        { enableHighAccuracy: ask.fine === true, timeout: ask.timeout, maximumAge: 0 });
  }

  answerLocationWatch(ask) {
    if (!navigator.geolocation) {
      this.refuse(ask, 'this browser has no location');
      return;
    }
    let answered = false;
    const watch = navigator.geolocation.watchPosition(
        position => {
          if (!answered) {
            answered = true;
            this.give(ask, Object.assign({ watch: watch }, this.positionFields(position)));
          } else {
            this.page.tell(Object.assign({ type: 'location-moved', watch: watch }, this.positionFields(position)));
          }
        },
        failure => {
          if (!answered) {
            answered = true;
            navigator.geolocation.clearWatch(watch);
            this.answerLocationFailure(ask, failure);
          } else if (failure.code === failure.PERMISSION_DENIED) {
            navigator.geolocation.clearWatch(watch);
            this.page.tell({ type: 'location-lost', watch: watch });
          }
        },
        { enableHighAccuracy: ask.fine === true, maximumAge: 0 });
  }

  answerLocationStop(ask) {
    navigator.geolocation.clearWatch(ask.watch);
    this.give(ask);
  }

  hasCameras() {
    return !!(navigator.mediaDevices && navigator.mediaDevices.getUserMedia);
  }

  async listCameraInputs() {
    const devices = await navigator.mediaDevices.enumerateDevices();
    return devices.filter(device => device.kind === 'videoinput');
  }

  cameraFacing(facingModes) {
    const modes = facingModes || [];
    if (modes.includes('user')) {
      return 'front';
    }
    if (modes.includes('environment')) {
      return 'back';
    }
    return 'external';
  }

  inputFacing(input) {
    const capabilities = typeof input.getCapabilities === 'function' ? input.getCapabilities() : {};
    return this.cameraFacing(capabilities.facingMode);
  }

  async answerCameraList(ask) {
    if (!this.hasCameras()) {
      this.refuse(ask, 'this browser has no camera');
      return;
    }
    const inputs = await this.listCameraInputs();
    this.give(ask, {
      cameras: inputs.map((input, at) => ({ name: input.label || 'camera ' + (at + 1), facing: this.inputFacing(input) }))
    });
  }

  async cameraInputsWithIds() {
    const inputs = await this.listCameraInputs();
    if (inputs.length === 0 || inputs.every(input => input.deviceId)) {
      return inputs;
    }
    const asking = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
    asking.getTracks().forEach(track => track.stop());
    return this.listCameraInputs();
  }

  async cameraConstraints(ask) {
    const video = { width: { ideal: ask.width }, height: { ideal: ask.height }, frameRate: { ideal: ask.rate } };
    if (ask.choice === 'front') {
      video.facingMode = { exact: 'user' };
    } else if (ask.choice === 'back') {
      video.facingMode = { exact: 'environment' };
    } else if (ask.choice === 'numbered') {
      const inputs = await this.cameraInputsWithIds();
      if (ask.number > inputs.length) {
        throw Object.assign(new Error('there is no such camera'), { name: 'NotFoundError' });
      }
      video.deviceId = { exact: inputs[ask.number - 1].deviceId };
    }
    return { video: video, audio: false };
  }

  async answerCameraFailure(ask, failure) {
    const name = failure && failure.name;
    if (name === 'NotAllowedError' || name === 'SecurityError') {
      this.decline(ask);
    } else if (name === 'NotReadableError' || name === 'AbortError') {
      this.refuse(ask, 'the camera is in use');
    } else if (name === 'NotFoundError' || name === 'OverconstrainedError') {
      const inputs = await this.listCameraInputs();
      this.refuse(ask, inputs.length === 0 ? 'there is no camera' : 'there is no such camera');
    } else {
      this.refuse(ask, String(failure && failure.message || failure));
    }
  }

  async openCamera(ask) {
    if (!this.hasCameras()) {
      this.refuse(ask, 'this browser has no camera');
      return null;
    }
    try {
      const media = await navigator.mediaDevices.getUserMedia(await this.cameraConstraints(ask));
      const video = document.createElement('video');
      video.muted = true;
      video.playsInline = true;
      video.srcObject = media;
      await video.play();
      return { media: media, video: video, track: media.getVideoTracks()[0] };
    } catch (failure) {
      await this.answerCameraFailure(ask, failure);
      return null;
    }
  }

  closeCamera(opened) {
    opened.media.getTracks().forEach(track => track.stop());
    opened.video.srcObject = null;
  }

  awaitVideoFrame(video, until) {
    return new Promise(resolve => {
      const giveUp = setTimeout(resolve, Math.max(0, until - performance.now()));
      if (typeof video.requestVideoFrameCallback === 'function') {
        video.requestVideoFrameCallback(() => {
          clearTimeout(giveUp);
          resolve();
        });
      }
    });
  }

  cameraFrame(video) {
    const width = video.videoWidth;
    const height = video.videoHeight;
    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    const drawing = canvas.getContext('2d', { willReadFrequently: true });
    drawing.drawImage(video, 0, 0, width, height);
    return { width: width, height: height, octets: this.asBase64(drawing.getImageData(0, 0, width, height).data) };
  }

  async answerCameraStill(ask) {
    const opened = await this.openCamera(ask);
    if (!opened) {
      return;
    }
    try {
      const deadline = performance.now() + ask.timeout;
      while (opened.video.videoWidth === 0 && performance.now() < deadline) {
        await this.awaitVideoFrame(opened.video, deadline);
      }
      const settled = performance.now() + ask.settling;
      while (performance.now() < Math.min(settled, deadline)) {
        await this.awaitVideoFrame(opened.video, Math.min(settled, deadline));
      }
      this.give(ask, opened.video.videoWidth === 0 ? { timedOut: 'yes' } : this.cameraFrame(opened.video));
    } finally {
      this.closeCamera(opened);
    }
  }

  async answerCameraOpen(ask) {
    const opened = await this.openCamera(ask);
    if (!opened) {
      return;
    }
    const frameInterval = 1000 / ask.rate;
    const firstFrameDeadline = performance.now() + CAMERA_FIRST_FRAME_WAIT;
    while (opened.video.videoWidth === 0 && performance.now() < firstFrameDeadline) {
      await this.awaitVideoFrame(opened.video, performance.now() + frameInterval);
    }
    if (opened.video.videoWidth === 0) {
      this.closeCamera(opened);
      this.refuse(ask, 'the camera sent no picture');
      return;
    }
    const stream = ++this.cameraStreamsOpened;
    const held = { opened: opened, pending: false, stopped: false, frameInterval: frameInterval };
    this.cameraStreams.set(stream, held);
    opened.track.addEventListener('ended', () => {
      if (!held.stopped) {
        held.stopped = true;
        this.cameraStreams.delete(stream);
        this.closeCamera(opened);
        this.page.tell({ type: 'camera-lost', stream: stream, why: 'the camera was lost' });
      }
    });
    const settings = opened.track.getSettings();
    const inputs = await this.listCameraInputs();
    const at = inputs.findIndex(input => input.deviceId === settings.deviceId);
    this.give(ask, Object.assign({
      stream: stream,
      id: at + 1 || 1,
      name: (at >= 0 && inputs[at].label) || opened.track.label || 'camera 1',
      facing: settings.facingMode ? this.cameraFacing([settings.facingMode])
          : at >= 0 ? this.inputFacing(inputs[at]) : 'external',
      rate: String(settings.frameRate || ask.rate)
    }, this.cameraFrame(opened.video)));
    this.streamCameraFrames(stream, held);
  }

  async streamCameraFrames(stream, held) {
    while (!held.stopped) {
      await this.awaitVideoFrame(held.opened.video, performance.now() + held.frameInterval);
      if (!held.stopped && !held.pending) {
        held.pending = true;
        this.page.tell(Object.assign({ type: 'camera-frame', stream: stream }, this.cameraFrame(held.opened.video)));
      }
    }
  }

  answerCameraNext(ask) {
    const held = this.cameraStreams.get(ask.stream);
    if (held) {
      held.pending = false;
    }
    this.give(ask);
  }

  answerCameraStop(ask) {
    const held = this.cameraStreams.get(ask.stream);
    if (held) {
      held.stopped = true;
      this.cameraStreams.delete(ask.stream);
      this.closeCamera(held.opened);
    }
    this.give(ask);
  }

  async answerMidiPorts(ask) {
    const access = await this.reachMidi(ask);
    if (!access) {
      return;
    }
    this.give(ask, {
      inputs: [...access.inputs.values()].map(port => port.name),
      outputs: [...access.outputs.values()].map(port => port.name)
    });
  }

  async answerMidiOpen(ask) {
    const access = await this.reachMidi(ask);
    if (!access) {
      return;
    }
    const input = ask.input > 0 ? [...access.inputs.values()][ask.input - 1] : null;
    const output = ask.output > 0 ? [...access.outputs.values()][ask.output - 1] : null;
    if ((ask.input > 0 && !input) || (ask.output > 0 && !output)) {
      this.refuse(ask, 'the browser lists no such MIDI device');
      return;
    }
    const connection = ++this.midiConnectionsMade;
    if (input) {
      input.onmidimessage = message => this.page.tell({
        type: 'midi-arrived', connection: connection, octets: this.asBase64(message.data) });
      await input.open();
    }
    if (output) {
      await output.open();
    }
    this.midiConnections.set(connection, { input: input, output: output });
    this.give(ask, { connection: connection });
  }

  answerMidiSend(ask) {
    const held = this.midiConnections.get(ask.connection);
    if (!held || !held.output) {
      this.refuse(ask, 'that MIDI connection has no output');
      return;
    }
    held.output.send(this.fromBase64(ask.octets || ''));
    this.give(ask);
  }

  async answerMidiClose(ask) {
    const held = this.midiConnections.get(ask.connection);
    this.midiConnections.delete(ask.connection);
    if (held && held.input) {
      held.input.onmidimessage = null;
      await held.input.close();
    }
    if (held && held.output) {
      await held.output.close();
    }
    this.give(ask);
  }

  async reachMidi(ask) {
    if (typeof navigator.requestMIDIAccess !== 'function') {
      this.refuse(ask, 'this browser has no Web MIDI');
      return null;
    }
    if (!this.midiAccess) {
      try {
        this.midiAccess = await navigator.requestMIDIAccess({ sysex: false });
      } catch (problem) {
        this.decline(ask);
        return null;
      }
    }
    return this.midiAccess;
  }

  showPrompt(sentence, yesLabel, controls) {
    const prompt = this.promptElements();
    prompt.text.textContent = sentence;
    prompt.yes.textContent = yesLabel;
    for (const name of ['colour', 'hex', 'file', 'folder', 'name']) {
      prompt.rows[name].style.display = controls.includes(name) ? '' : 'none';
    }
    prompt.onYes = () => {};
    prompt.onNo = () => {};
    prompt.onCancel = () => {};
    prompt.onFiles = () => {};
    prompt.box.style.display = 'block';
    return prompt;
  }

  hidePrompt() {
    if (this.prompt) {
      this.prompt.box.style.display = 'none';
    }
  }

  promptElements() {
    if (this.prompt) {
      return this.prompt;
    }
    const box = document.createElement('div');
    box.id = 'jebol-ask';
    box.setAttribute('role', 'dialog');
    box.style.cssText = 'display:none;position:fixed;z-index:10;top:16px;left:50%;transform:translateX(-50%);'
        + 'max-width:min(440px,calc(100vw - 32px));padding:16px;border-radius:8px;background:#f4f5f7;color:#16181d;'
        + 'font:14px system-ui,sans-serif;box-shadow:0 8px 24px rgba(0,0,0,.35)';
    const text = document.createElement('p');
    text.id = 'jebol-ask-text';
    text.style.cssText = 'margin:0 0 12px';
    box.appendChild(text);
    const rows = {};
    const colour = this.addControl(box, rows, 'colour', 'input', { type: 'color' });
    const hex = this.addControl(box, rows, 'hex', 'input', { type: 'text', spellcheck: false, autocomplete: 'off' });
    const file = this.addControl(box, rows, 'file', 'input', { type: 'file' });
    const folder = this.addControl(box, rows, 'folder', 'input', { type: 'file' });
    folder.webkitdirectory = true;
    folder.setAttribute('webkitdirectory', '');
    file.style.display = 'none';
    folder.style.display = 'none';
    const name = this.addControl(box, rows, 'name', 'input', { type: 'text', spellcheck: false, autocomplete: 'off' });
    const buttons = document.createElement('div');
    buttons.style.cssText = 'display:flex;gap:8px;justify-content:flex-end;margin-top:12px';
    const no = document.createElement('button');
    no.id = 'jebol-ask-no';
    no.textContent = 'Not now';
    const yes = document.createElement('button');
    yes.id = 'jebol-ask-yes';
    buttons.appendChild(no);
    buttons.appendChild(yes);
    box.appendChild(buttons);
    document.body.appendChild(box);
    const prompt = { box, text, rows, colour, hex, file, folder, name, yes, no };
    colour.addEventListener('input', () => { hex.value = colour.value; });
    hex.addEventListener('input', () => {
      if (/^#[0-9a-fA-F]{6}$/.test(hex.value.trim())) {
        colour.value = hex.value.trim().toLowerCase();
      }
    });
    yes.addEventListener('click', () => {
      if (prompt.onYes() !== 'stay') {
        this.hidePrompt();
      }
    });
    no.addEventListener('click', () => { this.hidePrompt(); prompt.onNo(); });
    for (const chooser of [file, folder]) {
      chooser.addEventListener('change', () => {
        const chosen = [...chooser.files];
        this.hidePrompt();
        if (chosen.length === 0) {
          prompt.onCancel();
        } else {
          prompt.onFiles(chosen);
        }
      });
      chooser.addEventListener('cancel', () => { this.hidePrompt(); prompt.onCancel(); });
    }
    this.prompt = prompt;
    return prompt;
  }

  addControl(box, rows, name, tag, attributes) {
    const row = document.createElement('div');
    row.style.cssText = 'margin:6px 0';
    const control = document.createElement(tag);
    control.id = 'jebol-ask-' + name;
    for (const [attribute, value] of Object.entries(attributes)) {
      control.setAttribute(attribute, value);
    }
    row.appendChild(control);
    box.appendChild(row);
    rows[name] = row;
    return control;
  }

  typingInput() {
    if (this.typing) {
      return this.typing;
    }
    const typing = document.createElement('input');
    typing.id = 'jebol-typing';
    JebolAsks.hideInput(typing);
    typing.setAttribute('autocapitalize', 'off');
    typing.setAttribute('spellcheck', 'false');
    typing.setAttribute('aria-label', 'Type into the form on the screen');
    typing.addEventListener('keydown', pressed => {
      if (pressed.isComposing || JebolInput.typesText(pressed)) {
        pressed.stopPropagation();
      } else if (!(pressed.key in JebolInput.namedKeys)) {
        pressed.preventDefault();
      }
    });
    typing.addEventListener('keyup', pressed => {
      if (pressed.isComposing || JebolInput.typesText(pressed)) {
        pressed.stopPropagation();
      }
    });
    typing.addEventListener('input', changed => {
      if (!changed.isComposing) {
        if (typing.value && JebolAsks.isFilledByPasswordManager(typing, changed)) {
          this.page.key({ type: 'key', code: SELECT_ALL });
        }
        this.sendTyped(typing);
      }
    });
    typing.addEventListener('compositionend', () => this.sendTyped(typing));
    typing.addEventListener('blur', () => {
      if (this.typingHeld) {
        setTimeout(() => typing.focus({ preventScroll: true }), 0);
      }
    });
    document.body.appendChild(typing);
    this.typing = typing;
    return typing;
  }

  sendTyped(typing) {
    for (const character of typing.value) {
      this.page.key({ type: 'key', code: character.codePointAt(0) });
    }
    typing.value = '';
  }

  mediaTypeFor(name) {
    const suffix = String(name || '').toLowerCase().split('.').pop();
    return { html: 'text/html', htm: 'text/html', txt: 'text/plain', svg: 'image/svg+xml', png: 'image/png',
      jpg: 'image/jpeg', jpeg: 'image/jpeg', gif: 'image/gif', pdf: 'application/pdf', json: 'application/json'
    }[suffix] || 'application/octet-stream';
  }

  asBase64(octets) {
    let binary = '';
    for (let at = 0; at < octets.length; at += 0x8000) {
      binary += String.fromCharCode.apply(null, octets.subarray(at, at + 0x8000));
    }
    return btoa(binary);
  }

  fromBase64(written) {
    const binary = atob(written);
    const octets = new Uint8Array(binary.length);
    for (let at = 0; at < binary.length; at++) {
      octets[at] = binary.charCodeAt(at);
    }
    return octets;
  }
}
