package dev.jebol.adapter.host;

import dev.jebol.application.DefaultFont;
import dev.jebol.domain.host.HeldKeys;
import dev.jebol.domain.host.WindowHistory;
import dev.jebol.domain.host.ColourScheme;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.PointerButton;
import dev.jebol.domain.host.PointerFlag;
import dev.jebol.domain.host.PointerPresses;
import dev.jebol.domain.host.ScreenEvent;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.host.GobScreen;
import dev.jebol.domain.host.ImagePort;
import dev.jebol.domain.host.ScreenCursor;
import dev.jebol.domain.host.ScreenPort;
import dev.jebol.domain.host.ShownWindow;
import dev.jebol.domain.host.WindowArrangement;
import dev.jebol.domain.render.PaintList;
import dev.jebol.domain.render.TextMeasurement;
import dev.jebol.domain.host.ScreenMetric;
import dev.jebol.domain.value.GobStorage;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.PairValue;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.InvocationTargetException;
import java.util.*;
import java.util.List;
import java.util.function.IntFunction;

public final class DesktopScreen extends GobScreen {

    private static final String LETTERS_THAT_EDIT = "acvx";
    private static final char BEFORE_A = 'a' - 1;
    private static final String MACOS_APP_NAME_PROPERTY = "apple.awt.application.name";
    private static final List<Integer> ICON_SIZES = List.of(16, 32, 64, 128, 256, 512);

    private static final String UNTITLED = "REBOL: untitled";
    private static final String OPERATING_SYSTEM_PROPERTY = "os.name";
    private static final long NANOSECONDS_IN_A_MILLISECOND = 1_000_000;

    private IntFunction<BufferedImage> icon = new JebolIcon()::drawAt;
    private Optional<String> identity = Optional.empty();
    private final boolean present;
    private final DefaultFont font;
    private final CarriedFaces faces;
    private static final int MILLISECONDS_A_REMAP_TAKES_TO_SETTLE = 750;

    private final Map<GobValue, JFrame> windows = new IdentityHashMap<>();
    private final Map<JFrame, WindowStateReports> stateReports = new IdentityHashMap<>();
    private final Map<GobStorage, Double> shownScales = Collections.synchronizedMap(new IdentityHashMap<>());
    private final Map<GobStorage, PaintList> newestPaintings = Collections.synchronizedMap(new IdentityHashMap<>());
    private final List<GobValue> openedInOrder = new ArrayList<>();
    private final LeavingConfirmation leaving;
    private final BackForwardChords chords;
    private final DesktopSystem system;
    private Optional<Cursor> chosenCursor = Optional.empty();
    private final Map<JFrame, FrameListeners> frameListeners = new IdentityHashMap<>();
    private StandingWindows standing = StandingWindows.none();

    private record FrameListeners(WindowListener closing, WindowStateListener states, ComponentListener moves,
                                  KeyListener keys) {

        private void attachTo(JFrame frame) {
            frame.addWindowListener(closing);
            frame.addWindowStateListener(states);
            frame.addComponentListener(moves);
            frame.addKeyListener(keys);
        }

        private void detachFrom(JFrame frame) {
            frame.removeWindowListener(closing);
            frame.removeWindowStateListener(states);
            frame.removeComponentListener(moves);
            frame.removeKeyListener(keys);
        }
    }

    private DesktopScreen(FilePort files, boolean present, LeavingConfirmation leaving, DesktopSystem system) {
        super(() -> System.nanoTime() / NANOSECONDS_IN_A_MILLISECOND, new WindowHistory());
        this.present = present;
        this.font = DefaultFont.readFrom(files);
        this.faces = new CarriedFaces(font);
        this.leaving = leaving;
        this.chords = new BackForwardChords(system);
        this.system = system;
    }

    public static DesktopScreen onThisMachine(FilePort files) {
        if (System.getProperty(MACOS_APP_NAME_PROPERTY) == null) {
            System.setProperty(MACOS_APP_NAME_PROPERTY, JebolIcon.APPLICATION_NAME);
        }
        DesktopSystem system = DesktopSystem.named(System.getProperty(OPERATING_SYSTEM_PROPERTY, ""));
        return confirmingWith(files, new SwingLeavingConfirmation(), system);
    }

    static DesktopScreen confirmingWith(FilePort files, LeavingConfirmation asking, DesktopSystem system) {
        return new DesktopScreen(files, !GraphicsEnvironment.isHeadless(), asking, system);
    }

    void requestClose(GobValue gob) {
        if (navigation().isGuarding() && !leaving.operatorLeaves()) {
            return;
        }
        post(ScreenEventType.CLOSE, gob);
    }

    void pressKey(int keyCode, int modifiers, char typed, GobValue window) {
        queueKey(keyCode, applyCommandKey(typed, modifiers), keysHeld(modifiers), ScreenEventType.KEY, ScreenEventType.CONTROL, window);
        chords.keyDirection(keyCode, modifiers).ifPresent(navigation()::reportMoveRequest);
    }

    void pressButton(int button, int across, int down, int modifiersEx, int clickCount, GobValue window) {
        if (chords.isSidewaysTurn(button)) {
            return;
        }
        Set<PointerFlag> flags = flagsHeld(modifiersEx);
        if (isDoubleClick(clickCount)) {
            flags.add(PointerFlag.DOUBLE);
        }
        post(PointerPresses.pressType(pointerButton(button)), window, new ScreenEventDetail.Pointer(across, down, flags));
        chords.buttonDirection(button).ifPresent(navigation()::reportMoveRequest);
    }

    void releaseButton(int button, int across, int down, int modifiersEx, GobValue window) {
        if (chords.isSidewaysTurn(button)) {
            return;
        }
        post(PointerPresses.liftType(pointerButton(button)), window,
                new ScreenEventDetail.Pointer(across, down, flagsHeld(modifiersEx)));
    }

    void movePointer(int across, int down, int modifiersEx, GobValue window) {
        post(ScreenEventType.MOVE, window, new ScreenEventDetail.Pointer(across, down, flagsHeld(modifiersEx)));
    }

    private static boolean isDoubleClick(int clickCount) {
        return clickCount > 0 && clickCount % 2 == 0;
    }

    private static PointerButton pointerButton(int button) {
        return switch (button) {
            case MouseEvent.BUTTON2 -> PointerButton.MIDDLE;
            case MouseEvent.BUTTON3 -> PointerButton.SECONDARY;
            default -> PointerButton.MAIN;
        };
    }

    private char applyCommandKey(char typed, int modifiersEx) {
        if (system != DesktopSystem.MACOS || (modifiersEx & InputEvent.META_DOWN_MASK) == 0 || typed < ' ') {
            return typed;
        }
        char letter = Character.toLowerCase(typed);
        return LETTERS_THAT_EDIT.indexOf(letter) < 0
                ? KeyEvent.CHAR_UNDEFINED : (char) (letter - BEFORE_A);
    }

    private static HeldKeys keysHeld(int modifiersEx) {
        return new HeldKeys((modifiersEx & InputEvent.CTRL_DOWN_MASK) != 0,
                (modifiersEx & InputEvent.SHIFT_DOWN_MASK) != 0);
    }

    private static Set<PointerFlag> flagsHeld(int modifiersEx) {
        Set<PointerFlag> flags = EnumSet.noneOf(PointerFlag.class);
        if ((modifiersEx & InputEvent.CTRL_DOWN_MASK) != 0) {
            flags.add(PointerFlag.CONTROL);
        }
        if ((modifiersEx & InputEvent.SHIFT_DOWN_MASK) != 0) {
            flags.add(PointerFlag.SHIFT);
        }
        return flags;
    }

    public DesktopScreen wearing(AppIcon appsOwn) {
        icon = appsOwn::drawAt;
        return this;
    }

    public DesktopScreen belongingTo(String appIdentity) {
        identity = Optional.of(appIdentity);
        return this;
    }

    public DesktopScreen showingIn(StandingWindows left) {
        standing = left;
        return this;
    }

    public StandingWindows leaveWindows() {
        List<JFrame> left = new ArrayList<>();
        if (present) {
            onToolkitThreadAndWaitedFor(() -> {
                openedInOrder.forEach(gob -> findWindowFor(gob).ifPresent(left::add));
                for (Optional<JFrame> next = standing.takeOldest(); next.isPresent(); next = standing.takeOldest()) {
                    left.add(next.get());
                }
                frameListeners.forEach((frame, listeners) -> listeners.detachFrom(frame));
                frameListeners.clear();
                windows.clear();
                stateReports.clear();
            });
            openedInOrder.clear();
            shownScales.clear();
        }
        return new StandingWindows(left);
    }

    @Override
    public Optional<ScreenEvent> acceptNextEvent() {
        if (!openedInOrder.isEmpty()) {
            standing.closeAll();
        }
        return super.acceptNextEvent();
    }

    BufferedImage iconAt(int size) {
        return icon.apply(size);
    }

    private void showIcon(JFrame frame) {
        List<Image> everySize = ICON_SIZES.stream().<Image>map(icon::apply).toList();
        frame.setIconImages(everySize);
        if (Taskbar.isTaskbarSupported()
                && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
            Taskbar.getTaskbar().setIconImage(everySize.getLast());
        }
    }

    @Override
    public boolean hasDisplay() {
        return present;
    }

    @Override
    public ColourScheme colourScheme() {
        return present ? SystemColourScheme.read(system, System.getenv()) : ColourScheme.LIGHT;
    }

    @Override
    public int displayCount() {
        if (!present) {
            return 0;
        }
        return GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getScreenDevices().length;
    }

    @Override
    public PairValue measure(ScreenMetric metric, int display) {
        if (!present) {
            return PairValue.of(0, 0);
        }
        try {
            return measureMetric(metric, display);
        } catch (HeadlessException noScreen) {
            return PairValue.of(0, 0);
        }
    }

    private PairValue measureMetric(ScreenMetric metric, int display) {
        Rectangle whole = displayDimensions(display);
        Rectangle usable = workAreaOfDisplay(display);
        Insets furniture = resizableWindowInsets();
        return switch (metric) {
            case SCREEN_SIZE -> PairValue.of(whole.width, whole.height);
            case SCREEN_ORIGIN -> PairValue.of(whole.x, whole.y);
            case SCREEN_DPI -> measureDotsPerInch();
            case WORK_ORIGIN -> PairValue.of(usable.x, usable.y);
            case WORK_SIZE -> PairValue.of(usable.width, usable.height);
            case TITLE_SIZE -> PairValue.of(0, furniture.top);
            case BORDER_SIZE -> PairValue.of(furniture.left, furniture.bottom);
            case BORDER_FIXED -> PairValue.of(
                    fixedWindowInsets().left, fixedWindowInsets().bottom);
            case WINDOW_MIN_SIZE -> measureSmallestWindowSwingLaysOut();
            case LOG_SIZE, PHYS_SIZE -> PairValue.of(1, 1);
            case SCREENS -> PairValue.of(displayCount(), displayCount());
        };
    }

    private GraphicsDevice findDeviceAt(int display) {
        GraphicsDevice[] all = GraphicsEnvironment
                .getLocalGraphicsEnvironment().getScreenDevices();
        return all[Math.min(Math.max(0, display), all.length - 1)];
    }

    private Rectangle displayDimensions(int display) {
        return findDeviceAt(display).getDefaultConfiguration().getBounds();
    }

    private Rectangle workAreaOfDisplay(int display) {
        GraphicsConfiguration where = findDeviceAt(display).getDefaultConfiguration();
        Rectangle whole = where.getBounds();
        Insets taken = Toolkit.getDefaultToolkit().getScreenInsets(where);
        return new Rectangle(
                whole.x + taken.left, whole.y + taken.top,
                whole.width - taken.left - taken.right,
                whole.height - taken.top - taken.bottom);
    }

    private PairValue measureDotsPerInch() {
        int resolution = Toolkit.getDefaultToolkit().getScreenResolution();
        return PairValue.of(resolution, resolution);
    }

    private Insets resizableWindowInsets() {
        return measureWindowInsets(true);
    }

    private Insets fixedWindowInsets() {
        return measureWindowInsets(false);
    }

    private Insets measureWindowInsets(
            boolean resizable) {
        JFrame measured = new JFrame();
        try {
            measured.setResizable(resizable);
            measured.pack();
            return measured.getInsets();
        } finally {
            measured.dispose();
        }
    }

    private PairValue measureSmallestWindowSwingLaysOut() {
        JFrame measured = new JFrame();
        try {
            measured.pack();
            Dimension smallest = measured.getMinimumSize();
            return PairValue.of(smallest.width, smallest.height);
        } finally {
            measured.dispose();
        }
    }

    @Override
    public TextMeasurement textMeasurement() {
        if (!present) {
            return ScreenPort.none().textMeasurement();
        }
        return font.measurement();
    }

    @Override
    protected Optional<ImagePort.Pixels> paintOffscreen(PaintList painting, int wide, int high) {
        return Optional.of(Java2DSurface.paintOnWhite(painting.calls(font.measurement()), wide, high, faces));
    }

    @Override
    protected Denied refuseWithNoService() {
        return new Denied("no-service", "this machine has no display to put a window on");
    }

    @Override
    protected List<GobValue> gobWithWindow() {
        return List.copyOf(windows.keySet());
    }

    @Override
    protected void openWindowFor(GobValue gob) {
        keepNewestPainting(gob);
        onToolkitThreadAndWaitedFor(() -> windows.put(gob, showWindow(gob)));
        openedInOrder.add(gob);
    }

    private void keepNewestPainting(GobValue gob) {
        newestPaintings.put(gob.storage(), PaintList.ofWindow(gob, drawDialect));
    }

    @Override
    protected void repaintWindowFor(GobValue gob) {
        keepNewestPainting(gob);
        findWindowFor(gob).ifPresent(standing -> onToolkitThreadAndWaitedFor(() -> {
            if (isFirstOpenWindow(gob)) {
                standing.setTitle(windowTitle(gob));
            }
            standing.repaint();
        }));
    }

    @Override
    protected void closeWindowFor(GobValue gob) {
        openedInOrder.removeIf(gob::sharesStorageWith);
        shownScales.remove(gob.storage());
        newestPaintings.remove(gob.storage());
        findWindowFor(gob).ifPresent(standing -> {
            windows.entrySet().removeIf(each -> each.getValue() == standing);
            onToolkitThreadAndWaitedFor(() -> {
                stateReports.remove(standing);
                frameListeners.remove(standing);
                standing.dispose();
            });
        });
    }

    @Override
    protected void arrangeOpenWindow(GobValue window, WindowArrangement arrangement) {
        findWindowFor(window).ifPresent(frame -> onToolkitThreadAndWaitedFor(() -> {
            switch (arrangement) {
                case MINIMIZE -> frame.setExtendedState(frame.getExtendedState() | Frame.ICONIFIED);
                case MAXIMIZE -> showInState(frame, window, Frame.MAXIMIZED_BOTH);
                case RESTORE -> showInState(frame, window, Frame.NORMAL);
                case ACTIVATE -> {
                    frame.toFront();
                    frame.requestFocus();
                }
            }
        }));
    }

    private void showInState(JFrame frame, GobValue window, int state) {
        if ((frame.getExtendedState() & Frame.ICONIFIED) == 0) {
            frame.setExtendedState(state);
            return;
        }
        if (system.bringsMinimisedWindowBackInPlace()) {
            bringBackFromDock(frame, window, state);
            return;
        }
        WindowStateReports reports = stateReports.get(frame);
        reports.beginRemap();
        frame.setVisible(false);
        frame.setExtendedState(Frame.NORMAL);
        frame.setVisible(true);
        afterRemapSettles(() -> {
            if (state == Frame.NORMAL) {
                endRemap(frame, window, reports);
                return;
            }
            frame.setExtendedState(state);
            afterRemapSettles(() -> endRemap(frame, window, reports));
        });
    }

    private void bringBackFromDock(JFrame frame, GobValue window, int state) {
        if (state == Frame.NORMAL) {
            frame.setExtendedState(Frame.NORMAL);
            return;
        }
        WindowStateReports reports = stateReports.get(frame);
        reports.beginRemap();
        onceStateReaches(frame, Frame.NORMAL, () -> {
            frame.setExtendedState(state);
            onceStateReaches(frame, state, () -> afterRemapSettles(() -> endRemap(frame, window, reports)));
        });
        frame.setExtendedState(Frame.NORMAL);
    }

    private static void onceStateReaches(JFrame frame, int wanted, Runnable next) {
        frame.addWindowStateListener(new WindowStateListener() {

            @Override
            public void windowStateChanged(WindowEvent changed) {
                if (changed.getNewState() == wanted) {
                    frame.removeWindowStateListener(this);
                    next.run();
                }
            }
        });
    }

    private void endRemap(JFrame frame, GobValue window, WindowStateReports reports) {
        Dimension drawable = frame.getContentPane().getSize();
        postEach(reports.endRemap(frame.getExtendedState(), drawable.width, drawable.height), window);
    }

    private static void afterRemapSettles(Runnable next) {
        javax.swing.Timer settled = new javax.swing.Timer(MILLISECONDS_A_REMAP_TAKES_TO_SETTLE, done -> next.run());
        settled.setRepeats(false);
        settled.start();
    }

    private boolean isFirstOpenWindow(GobValue gob) {
        return !openedInOrder.isEmpty() && openedInOrder.getFirst().sharesStorageWith(gob);
    }

    private Optional<JFrame> findWindowFor(GobValue gob) {
        return windows.entrySet().stream()
                .filter(each -> each.getKey().sharesStorageWith(gob))
                .map(Map.Entry::getValue)
                .findFirst();
    }

    @Override
    public void useCursor(ScreenCursor cursor) {
        if (!present) {
            return;
        }
        onToolkitThreadAndWaitedFor(() -> {
            Cursor chosen = AwtCursors.cursorFor(cursor);
            chosenCursor = Optional.of(chosen);
            windows.values().forEach(frame -> frame.setCursor(chosen));
        });
    }

    private JFrame showWindow(GobValue gob) {
        return standing.takeOldest()
                .map(frame -> showInStandingFrame(frame, gob))
                .orElseGet(() -> showInNewFrame(gob));
    }

    private JFrame showInNewFrame(GobValue gob) {
        JFrame frame = new JFrame();
        dressFrame(frame, gob);
        frame.pack();
        identity.ifPresent(appIdentity -> WindowsAppIdentity.declareForWindow(frame.getTitle(), appIdentity));
        frame.setLocationRelativeTo(null);
        attachListenersThatOnlyQueue(frame, gob);
        frame.setVisible(true);
        return frame;
    }

    private JFrame showInStandingFrame(JFrame frame, GobValue gob) {
        dressFrame(frame, gob);
        boolean fillsScreen = (frame.getExtendedState() & Frame.MAXIMIZED_BOTH) != 0;
        if (fillsScreen) {
            frame.validate();
        } else {
            frame.pack();
        }
        attachListenersThatOnlyQueue(frame, gob);
        Dimension drawable = frame.getContentPane().getSize();
        WindowStateReports states = stateReports.get(frame);
        postEach(fillsScreen
                ? states.endRemap(frame.getExtendedState(), drawable.width, drawable.height)
                : states.resized(drawable.width, drawable.height), gob);
        post(ScreenEventType.OFFSET, gob, new ScreenEventDetail.At(frame.getX(), frame.getY()));
        return frame;
    }

    private void dressFrame(JFrame frame, GobValue gob) {
        frame.setTitle(windowTitle(gob));
        frame.setCursor(chosenCursor.orElse(null));
        showIcon(frame);
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.setContentPane(paintSurface(gob));
    }

    private String windowTitle(GobValue gob) {
        return readTitle(gob).orElse(UNTITLED);
    }

    private JPanel paintSurface(GobValue gob) {
        DesktopScreen onThisScreen = this;
        Rectangle workArea = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        PairValue space = PairValue.of(workArea.width, workArea.height);
        PairValue own = gob.storage().size();
        boolean resizable = gob.storage().listRaisedFlags().contains(GobStorage.Flag.RESIZE);
        double scale = resizable ? 1.0 : ShownWindow.of(space, own, PairValue.of(0, 0), 0).scale();
        shownScales.put(gob.storage(), scale);
        JPanel surface = new JPanel() {

            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics onto) {
                super.paintComponent(onto);
                PaintList newest = onThisScreen.newestPaintings.get(gob.storage());
                if (newest == null) {
                    return;
                }
                Graphics2D drawing = (Graphics2D) onto;
                if (scale != 1.0) {
                    drawing.scale(scale, scale);
                }
                Java2DSurface.execute(drawing, newest, onThisScreen.textMeasurement(), onThisScreen.faces);
            }
        };
        double wide = resizable ? Math.min(own.x(), space.x()) : own.x() * scale;
        double high = resizable ? Math.min(own.y(), space.y()) : own.y() * scale;
        surface.setPreferredSize(new Dimension((int) Math.floor(wide), (int) Math.floor(high)));
        return surface;
    }

    private int unscaled(GobValue gob, int pixel) {
        return (int) Math.round(pixel / shownScales.getOrDefault(gob.storage(), 1.0));
    }

    private void postEach(List<WindowStateReports.Report> reports, GobValue gob) {
        reports.forEach(report -> post(report.kind(), gob, report.detail()));
    }

    private void attachListenersThatOnlyQueue(JFrame frame, GobValue gob) {
        WindowStateReports states = new WindowStateReports(
                () -> System.nanoTime() / NANOSECONDS_IN_A_MILLISECOND);
        stateReports.put(frame, states);
        WindowListener closing = new WindowAdapter() {

            @Override
            public void windowClosing(WindowEvent shutting) {
                requestClose(gob);
            }
        };
        WindowStateListener stateChanges = changed -> {
            Dimension drawable = frame.getContentPane().getSize();
            postEach(states.stateChanged(changed.getOldState(), changed.getNewState(),
                    drawable.width, drawable.height), gob);
            javax.swing.Timer overdue = new javax.swing.Timer(
                    (int) WindowStateReports.MILLISECONDS_A_STATE_WAITS_FOR_ITS_RESIZE, late -> {
                        Dimension standing = frame.getContentPane().getSize();
                        postEach(states.takeOverdue(standing.width, standing.height), gob);
                    });
            overdue.setRepeats(false);
            overdue.start();
        };
        ComponentListener moves = new ComponentAdapter() {

            @Override
            public void componentResized(ComponentEvent changed) {
                Dimension drawable = frame.getContentPane().getSize();
                postEach(states.resized(drawable.width, drawable.height), gob);
            }

            @Override
            public void componentMoved(ComponentEvent changed) {
                post(ScreenEventType.OFFSET, gob,
                        new ScreenEventDetail.At(frame.getX(), frame.getY()));
            }
        };
        KeyListener keys = new KeyListener() {

            @Override
            public void keyTyped(KeyEvent typed) {
            }

            @Override
            public void keyPressed(KeyEvent down) {
                pressKey(down.getKeyCode(), down.getModifiersEx(), down.getKeyChar(), gob);
            }

            @Override
            public void keyReleased(KeyEvent up) {
                queueKey(up.getKeyCode(), applyCommandKey(up.getKeyChar(), up.getModifiersEx()), keysHeld(up.getModifiersEx()),
                        ScreenEventType.KEY_UP, ScreenEventType.CONTROL_UP, gob);
            }
        };
        FrameListeners listeners = new FrameListeners(closing, stateChanges, moves, keys);
        listeners.attachTo(frame);
        frame.setFocusTraversalKeysEnabled(false);
        frameListeners.put(frame, listeners);
        frame.getContentPane().addMouseListener(new MouseListener() {

            @Override
            public void mousePressed(MouseEvent down) {
                pressButton(down.getButton(), unscaled(gob, down.getX()), unscaled(gob, down.getY()),
                        down.getModifiersEx(), down.getClickCount(), gob);
            }

            @Override
            public void mouseReleased(MouseEvent up) {
                releaseButton(up.getButton(), unscaled(gob, up.getX()), unscaled(gob, up.getY()),
                        up.getModifiersEx(), gob);
            }

            @Override
            public void mouseClicked(MouseEvent clicked) {
            }

            @Override
            public void mouseEntered(MouseEvent arrived) {
            }

            @Override
            public void mouseExited(MouseEvent left) {
            }
        });
        frame.getContentPane().addMouseMotionListener(new MouseMotionListener() {

            @Override
            public void mouseMoved(MouseEvent moved) {
                movePointer(unscaled(gob, moved.getX()), unscaled(gob, moved.getY()), moved.getModifiersEx(), gob);
            }

            @Override
            public void mouseDragged(MouseEvent dragged) {
                movePointer(unscaled(gob, dragged.getX()), unscaled(gob, dragged.getY()), dragged.getModifiersEx(),
                        gob);
            }
        });
        frame.getContentPane().addMouseWheelListener(new MouseWheelListener() {

            private final WheelScrolling wheel = new WheelScrolling();

            @Override
            public void mouseWheelMoved(MouseWheelEvent turnedBy) {
                if (WheelScrolling.zoomsWith(turnedBy.getModifiersEx())) {
                    post(ScreenEventType.ZOOM, gob, new ScreenEventDetail.Gestured(
                            unscaled(gob, turnedBy.getX()), unscaled(gob, turnedBy.getY()),
                            WheelScrolling.zoomFor(turnedBy.getPreciseWheelRotation()), Set.of(PointerFlag.CONTROL)));
                    return;
                }
                boolean scrollsByBlock = turnedBy.getScrollType() == MouseWheelEvent.WHEEL_BLOCK_SCROLL;
                wheel.take(turnedBy.getPreciseWheelRotation(), turnedBy.getModifiersEx(), scrollsByBlock)
                        .ifPresent(turning -> post(turning.kind(), gob,
                                new ScreenEventDetail.Scrolled(unscaled(gob, turnedBy.getX()),
                                        unscaled(gob, turnedBy.getY()), turning.amount())));
            }
        });
        if (frame.getContentPane() instanceof JComponent pane) {
            MacTrackpad.listenTo(pane, gestured -> post(gestured.type(), gob, gestured.detail()),
                    at -> new Point(unscaled(gob, at.x), unscaled(gob, at.y)), navigation()::reportMoveRequest);
        }
    }

    private static final char RETURN = '\r';

    private void queueKey(int keyCode, char typed, HeldKeys held, ScreenEventType typing,
                          ScreenEventType naming, GobValue window) {

        Optional<String> named = Optional.ofNullable(KEYS_THAT_TYPE_NOTHING.get(keyCode));
        if (named.isPresent()) {
            post(naming, window, new ScreenEventDetail.NamedKey(named.get(), held));
            return;
        }
        if (typed != KeyEvent.CHAR_UNDEFINED) {
            post(typing, window, new ScreenEventDetail.Typed(keyCode == KeyEvent.VK_ENTER ? RETURN : typed, held));
        }
    }

    private static final Map<Integer, String> KEYS_THAT_TYPE_NOTHING = Map.ofEntries(
            Map.entry(KeyEvent.VK_PAGE_UP, "page-up"),
            Map.entry(KeyEvent.VK_PAGE_DOWN, "page-down"),
            Map.entry(KeyEvent.VK_END, "end"),
            Map.entry(KeyEvent.VK_HOME, "home"),
            Map.entry(KeyEvent.VK_LEFT, "left"),
            Map.entry(KeyEvent.VK_UP, "up"),
            Map.entry(KeyEvent.VK_RIGHT, "right"),
            Map.entry(KeyEvent.VK_DOWN, "down"),
            Map.entry(KeyEvent.VK_INSERT, "insert"),
            Map.entry(KeyEvent.VK_DELETE, "delete"),
            Map.entry(KeyEvent.VK_F1, "f1"),
            Map.entry(KeyEvent.VK_F2, "f2"),
            Map.entry(KeyEvent.VK_F3, "f3"),
            Map.entry(KeyEvent.VK_F4, "f4"),
            Map.entry(KeyEvent.VK_F5, "f5"),
            Map.entry(KeyEvent.VK_F6, "f6"),
            Map.entry(KeyEvent.VK_F7, "f7"),
            Map.entry(KeyEvent.VK_F8, "f8"),
            Map.entry(KeyEvent.VK_F9, "f9"),
            Map.entry(KeyEvent.VK_F10, "f10"),
            Map.entry(KeyEvent.VK_F11, "f11"),
            Map.entry(KeyEvent.VK_F12, "f12"),
            Map.entry(KeyEvent.VK_SHIFT, "shift"),
            Map.entry(KeyEvent.VK_CONTROL, "control"),
            Map.entry(KeyEvent.VK_ALT, "alt"),
            Map.entry(KeyEvent.VK_PAUSE, "pause"),
            Map.entry(KeyEvent.VK_CAPS_LOCK, "capital"));

    static void onToolkitThreadAndWaitedFor(Runnable work) {
        if (SwingUtilities.isEventDispatchThread()) {
            work.run();
            return;
        }
        try {
            SwingUtilities.invokeAndWait(work);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (InvocationTargetException failed) {
            throw new Denied("no-service",
                    "the screen could not do that: " + failed.getCause());
        }
    }
}
