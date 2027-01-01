class JebolInput {
  constructor(canvas, report) {
    this.report = report;
    this.functionKeys = new Set();
    this.turned = 0;
    this.keyboardHigh = 0;
    this.darkness = window.matchMedia('(prefers-color-scheme: dark)');
    this.darkness.addEventListener('change', () => this.reportViewportSize());
    window.addEventListener('resize', () => this.reportViewportSize());
    canvas.style.touchAction = 'none';
    canvas.addEventListener('pointerdown', pointer => {
      canvas.setPointerCapture(pointer.pointerId);
      this.reportPointer('down', pointer);
    });
    canvas.addEventListener('pointerup', pointer => this.reportPointer('up', pointer));
    canvas.addEventListener('pointercancel', pointer => this.reportPointer('cancel', pointer));
    canvas.addEventListener('pointermove', pointer => this.reportPointer('move', pointer));
    canvas.addEventListener('contextmenu', menu => menu.preventDefault());
    if (window.visualViewport) {
      window.visualViewport.addEventListener('resize', () => this.reportKeyboard());
    }
    canvas.addEventListener('wheel', wheel => this.reportWheel(wheel), { passive: false });
    window.addEventListener('keydown', pressed => this.reportKey(pressed, 'key', 'control'));
    window.addEventListener('keyup', pressed => this.reportKey(pressed, 'key-up', 'control-up'));
  }

  reportViewportSize() {
    this.report({
      type: 'measure',
      wide: window.innerWidth,
      high: window.innerHeight,
      dark: this.darkness.matches ? 1 : 0
    });
  }

  reportPointer(change, pointer) {
    this.report({
      type: 'pointer',
      change: change,
      id: pointer.pointerId,
      at: Math.round(pointer.timeStamp),
      across: Math.round(pointer.offsetX),
      down: Math.round(pointer.offsetY),
      button: JebolInput.nameButton(pointer.button),
      pointer: JebolInput.isTouch(pointer) ? 'touch' : 'mouse',
      control: pointer.ctrlKey ? 1 : 0,
      shift: pointer.shiftKey ? 1 : 0
    });
  }

  static nameButton(button) {
    if (button === 2) {
      return 'secondary';
    }
    if (button === 1) {
      return 'middle';
    }
    return 'main';
  }

  static isTouch(pointer) {
    return pointer.pointerType === 'touch' || pointer.pointerType === 'pen';
  }

  reportKeyboard() {
    const seen = window.visualViewport;
    const high = Math.max(0, Math.round(window.innerHeight - seen.height - seen.offsetTop));
    if (high !== this.keyboardHigh) {
      this.keyboardHigh = high;
      this.report({ type: 'keyboard', high: high });
    }
  }

  static countNotches(wheel) {
    if (wheel.deltaMode === 1) {
      return wheel.deltaY / JebolInput.linesPerNotch;
    }
    if (wheel.deltaMode === 2) {
      return wheel.deltaY;
    }
    return wheel.deltaY / JebolInput.pixelsPerNotch;
  }

  reportWheel(wheel) {
    wheel.preventDefault();
    if (wheel.ctrlKey && !wheel.shiftKey) {
      this.report({
        type: 'zoom',
        across: Math.round(wheel.offsetX),
        down: Math.round(wheel.offsetY),
        amount: Math.pow(JebolInput.zoomANotch, -JebolInput.countNotches(wheel)),
        control: 1
      });
      return;
    }
    this.turned += JebolInput.countNotches(wheel);
    const whole = Math.trunc(this.turned);
    if (whole === 0) {
      return;
    }
    this.turned -= whole;
    const wholePages = wheel.ctrlKey || wheel.deltaMode === 2;
    this.report({
      type: wholePages ? 'scroll-page' : 'scroll-line',
      across: Math.round(wheel.offsetX),
      down: Math.round(wheel.offsetY),
      amount: -whole * (wholePages ? JebolInput.pageScroll : JebolInput.lineScroll)
    });
  }

  static typesText(pressed) {
    return !(pressed.key in JebolInput.namedKeys) && !(pressed.key in JebolInput.controlCharacters)
        && !JebolInput.editingKeys.has(JebolInput.typedCodePoint(pressed));
  }

  static typedCodePoint(pressed) {
    const letters = pressed.ctrlKey ? /^[a-z]$/i : pressed.metaKey ? /^[acvx]$/i : null;
    if (letters && !pressed.altKey && letters.test(pressed.key)) {
      return pressed.key.toUpperCase().codePointAt(0) - JebolInput.beforeControlA;
    }
    if (pressed.key in JebolInput.controlCharacters) {
      return JebolInput.controlCharacters[pressed.key];
    }
    return [...pressed.key].length === 1 ? pressed.key.codePointAt(0) : null;
  }

  static keysHeld(pressed) {
    return { control: pressed.ctrlKey ? 1 : 0, shift: pressed.shiftKey ? 1 : 0 };
  }

  reportKey(pressed, typing, naming) {
    if (pressed.key in JebolInput.namedKeys) {
      const named = JebolInput.namedKeys[pressed.key];
      if (this.functionKeys.has(named)) {
        if (pressed.altKey || pressed.ctrlKey || pressed.metaKey || pressed.shiftKey) {
          return;
        }
        pressed.preventDefault();
        if (pressed.repeat) {
          return;
        }
      }
      this.report({ type: naming, named: named, ...JebolInput.keysHeld(pressed) });
      return;
    }
    const typed = JebolInput.typedCodePoint(pressed);
    if (typed !== null) {
      this.report({ type: typing, code: typed, ...JebolInput.keysHeld(pressed) });
    }
  }

  captureFunctionKeys(keys) {
    this.functionKeys = new Set(keys);
  }
}

JebolInput.namedKeys = {
  PageUp: 'page-up', PageDown: 'page-down', End: 'end', Home: 'home',
  ArrowLeft: 'left', ArrowUp: 'up', ArrowRight: 'right', ArrowDown: 'down',
  Insert: 'insert', Delete: 'delete',
  F1: 'f1', F2: 'f2', F3: 'f3', F4: 'f4', F5: 'f5', F6: 'f6',
  F7: 'f7', F8: 'f8', F9: 'f9', F10: 'f10', F11: 'f11', F12: 'f12',
  Shift: 'shift', Control: 'control', Alt: 'alt', Pause: 'pause', CapsLock: 'capital'
};
JebolInput.controlCharacters = { Backspace: 8, Tab: 9, Enter: 13, Escape: 27 };
JebolInput.beforeControlA = 64;
JebolInput.editingKeys = new Set([1, 3, 24]);
JebolInput.pixelsPerNotch = 100;
JebolInput.linesPerNotch = 3;
JebolInput.lineScroll = 30;
JebolInput.pageScroll = 10;
JebolInput.zoomANotch = 1.25;
