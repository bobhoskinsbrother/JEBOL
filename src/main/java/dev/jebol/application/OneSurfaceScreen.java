package dev.jebol.application;

import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.ImagePort;
import dev.jebol.domain.host.NavigationPort;
import dev.jebol.domain.host.PasswordInput;
import dev.jebol.domain.host.PressRule;
import dev.jebol.domain.host.PointerChange;
import dev.jebol.domain.host.PointerFlag;
import dev.jebol.domain.host.PointerPresses;
import dev.jebol.domain.host.PointerReport;
import dev.jebol.domain.host.ScreenReport;
import dev.jebol.domain.host.ScreenCursor;
import dev.jebol.domain.host.ScreenEvent;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenPort;
import dev.jebol.domain.host.ShownWindow;
import dev.jebol.domain.host.ColourScheme;
import dev.jebol.domain.host.TouchTarget;
import dev.jebol.domain.host.WindowArrangement;
import dev.jebol.domain.host.WindowZoom;
import dev.jebol.domain.host.WindowsOnOneSurface;
import dev.jebol.domain.render.TextMeasurement;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.host.GobScreen;
import dev.jebol.domain.host.ScreenMetric;
import dev.jebol.domain.render.PaintList;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.Transform;
import dev.jebol.domain.value.GobStorage;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.PairValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.LongSupplier;

public final class OneSurfaceScreen extends GobScreen {

    private static final long NANOSECONDS_IN_A_MILLISECOND = 1_000_000;
    private static final long MILLISECONDS_FOR_PAGE_TO_RETURN = 5_000;

    public static final int CSS_PIXELS_PER_INCH = 96;

    private final Viewer viewer;
    private final DefaultFont font;
    private final List<GobValue> gobValues = new ArrayList<>();
    private final WindowsOnOneSurface surface = new WindowsOnOneSurface();
    private final Queue<ScreenPost> posts = new ConcurrentLinkedQueue<>();
    private final PointerPresses presses;
    private final LongSupplier millisecondsNow;
    private final Queue<ScreenMeasurement> measurements = new ConcurrentLinkedQueue<>();
    private final Map<GobStorage, PlaceBeforeMaximising> maximised = new IdentityHashMap<>();
    private final Set<GobStorage> minimised = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<GobStorage> minimisedByThePlatform = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Queue<SurfaceVisibility> visibilityChanges = new ConcurrentLinkedQueue<>();
    private final Queue<Integer> keyboardMeasurements = new ConcurrentLinkedQueue<>();
    private volatile ColourScheme colourScheme = ColourScheme.LIGHT;
    private PairValue viewport = PairValue.of(0, 0);
    private boolean isPictureRequired;
    private Optional<String> titleShown = Optional.empty();
    private OptionalLong pageLeftAt = OptionalLong.empty();
    private Optional<GobValue> keptAboveTheKeyboard = Optional.empty();
    private Optional<PasswordInput> typedPassword = Optional.empty();
    private int keyboardHigh;
    private final Map<GobStorage, WindowZoom> zooms = new IdentityHashMap<>();
    private Optional<int[]> zoomedFrom = Optional.empty();

    private OneSurfaceScreen(Viewer viewer, NavigationPort navigation, DefaultFont font, LongSupplier millisecondsNow) {
        super(millisecondsNow, navigation);
        this.viewer = viewer;
        this.font = font;
        this.millisecondsNow = millisecondsNow;
        this.presses = new PointerPresses(viewer.pressRule());
    }

    public static OneSurfaceScreen showTo(Viewer viewer, NavigationPort navigation, FilePort files) {
        return showTo(viewer, navigation, files, () -> System.nanoTime() / NANOSECONDS_IN_A_MILLISECOND);
    }

    public static OneSurfaceScreen showTo(Viewer viewer, NavigationPort navigation, FilePort files,
                                          LongSupplier millisecondsNow) {
        return new OneSurfaceScreen(viewer, navigation, DefaultFont.readFrom(files), millisecondsNow);
    }


    @Override
    public boolean hasDisplay() {
        return viewer.isConnected();
    }

    @Override
    public int displayCount() {
        return hasDisplay() ? 1 : 0;
    }

    public PairValue viewport() {
        return viewport;
    }

    public void measure(int width, int height) {
        if (width < 0 || height < 0) {
            return;
        }
        measurements.add(new ScreenMeasurement(width, height));
    }

    public void reportColourScheme(ColourScheme reported) {
        colourScheme = reported;
    }

    @Override
    public ColourScheme colourScheme() {
        return colourScheme;
    }

    public void measureKeyboard(int high) {
        keyboardMeasurements.add(Math.max(0, high));
    }

    @Override
    public PairValue measure(ScreenMetric metric, int display) {
        if (!hasDisplay()) {
            return PairValue.of(0, 0);
        }
        return switch (metric) {
            case SCREEN_SIZE, WORK_SIZE -> viewport;
            case LOG_SIZE, PHYS_SIZE -> PairValue.of(1, 1);
            case SCREEN_DPI -> PairValue.of(viewer.screenDpi(), viewer.screenDpi());
            case SCREEN_ORIGIN, WORK_ORIGIN, TITLE_SIZE, BORDER_SIZE,
                    BORDER_FIXED, WINDOW_MIN_SIZE -> PairValue.of(0, 0);
            case SCREENS -> PairValue.of(displayCount(), displayCount());
        };
    }

    @Override
    public void acceptRootGob(GobValue gobValue) {
        super.acceptRootGob(gobValue);
        if (!viewport.equals(PairValue.of(0, 0))) {
            gobValue.storage().size(viewport);
        }
    }

    @Override
    public void show(GobValue gob) {
        super.show(gob);
        if (root != null) {
            isPictureRequired = true;
            fitResizableWindows();
        }
    }

    private void fitResizableWindows() {
        if (viewport.x() <= 0 || viewport.y() <= 0) {
            return;
        }
        for (GobValue window : List.copyOf(gobValues)) {
            GobStorage held = window.storage();
            if (held.listRaisedFlags().contains(GobStorage.Flag.RESIZE) && !maximised.containsKey(held)) {
                fitInsideViewport(window);
            }
        }
    }

    private void fitInsideViewport(GobValue window) {
        GobStorage held = window.storage();
        boolean tooWide = held.size().x() > viewport.x();
        boolean tooHigh = held.size().y() > viewport.y();
        if (!tooWide && !tooHigh) {
            return;
        }
        double wide = Math.min(held.size().x(), viewport.x());
        double high = Math.min(held.size().y(), viewport.y());
        held.size(PairValue.of(wide, high));
        held.setOffset(PairValue.of(tooWide ? 0 : held.offset().x(), tooHigh ? 0 : held.offset().y()));
        queued.add(ScreenEventType.RESIZE, window,
                new ScreenEventDetail.At((int) Math.round(wide), (int) Math.round(high)));
        isPictureRequired = true;
    }

    @Override
    public void offerShown() {
        if (!isPictureRequired || root == null) {
            return;
        }
        isPictureRequired = false;
        viewer.paint(paintPage());
        moveTypedPassword();
        showTitleIfChanged();
    }

    private void showTitleIfChanged() {
        Optional<String> title = gobValues.stream().findFirst().flatMap(this::readTitle);
        if (title.isPresent() && !title.equals(titleShown)) {
            titleShown = title;
            viewer.showTitle(title.get());
        }
    }


    @Override
    public TextMeasurement textMeasurement() {
        return hasDisplay() ? viewer.textMeasurement(font) : ScreenPort.none().textMeasurement();
    }

    public void report(ScreenEventType kind, ScreenEventDetail detail) {
        posts.add(new ScreenPost.Reported(new ScreenReport(kind, detail)));
    }

    public void reportPointer(PointerReport report) {
        posts.add(new ScreenPost.Pointed(report, millisecondsNow.getAsLong()));
    }

    public void pageLeft() {
        posts.add(new ScreenPost.PageLeft(millisecondsNow.getAsLong()));
    }

    public void pageArrived() {
        posts.add(new ScreenPost.PageArrived());
    }

    public void hideSurface() {
        visibilityChanges.add(SurfaceVisibility.HIDDEN);
    }

    public void showSurface() {
        visibilityChanges.add(SurfaceVisibility.SHOWN);
    }

    @Override
    public void acceptPendingReports() {
        viewer.takePostedLines();
        acceptMeasurements();
        acceptKeyboardMeasurements();
        acceptVisibilityChanges();
        super.acceptPendingReports();
    }

    private void acceptKeyboardMeasurements() {
        for (Integer next = keyboardMeasurements.poll(); next != null; next = keyboardMeasurements.poll()) {
            keyboardHigh = next;
            isPictureRequired = true;
        }
    }

    private void acceptVisibilityChanges() {
        for (SurfaceVisibility next = visibilityChanges.poll(); next != null; next = visibilityChanges.poll()) {
            switch (next) {
                case HIDDEN -> minimiseEveryWindow();
                case SHOWN -> restorePlatformMinimisedWindows();
            }
            isPictureRequired = true;
        }
    }

    private void minimiseEveryWindow() {
        for (GobValue window : List.copyOf(gobValues)) {
            if (minimised.add(window.storage())) {
                minimisedByThePlatform.add(window.storage());
                queued.add(ScreenEventType.MINIMIZE, window, new ScreenEventDetail.NothingMore());
            }
        }
    }

    private void restorePlatformMinimisedWindows() {
        for (GobValue window : List.copyOf(gobValues)) {
            if (minimisedByThePlatform.remove(window.storage())) {
                minimised.remove(window.storage());
                queued.add(ScreenEventType.RESTORE, window, new ScreenEventDetail.NothingMore());
            }
        }
    }

    @Override
    public Optional<ScreenEvent> acceptNextEvent() {
        acceptPendingReports();
        addressAllEvents();
        Optional<ScreenEvent> next = super.acceptNextEvent();
        if (next.isEmpty()) {
            offerShown();
        }
        return next;
    }

    @Override
    protected Optional<ImagePort.Pixels> paintOffscreen(PaintList painting, int wide, int high) {
        return viewer.paintOffscreen(painting.calls(viewer.textMeasurement(font)), wide, high);
    }

    @Override
    protected boolean awaitDisplay() {
        return viewer.awaitConnection();
    }

    @Override
    protected Denied refuseWithNoService() {
        return new Denied("no-service", "no browser is attached to this screen");
    }

    @Override
    protected List<GobValue> gobWithWindow() {
        return List.copyOf(gobValues);
    }

    @Override
    protected void openWindowFor(GobValue gob) {
        gobValues.add(gob);
    }

    @Override
    protected void repaintWindowFor(GobValue gob) {
    }

    @Override
    protected void closeWindowFor(GobValue gob) {
        if (keptAboveTheKeyboard.map(attached -> windowHolding(attached).sharesStorageWith(gob)).orElse(false)) {
            lowerKeyboard();
        }
        gobValues.removeIf(gob::sharesStorageWith);
        maximised.remove(gob.storage());
        minimised.remove(gob.storage());
        minimisedByThePlatform.remove(gob.storage());
    }

    @Override
    protected void arrangeOpenWindow(GobValue window, WindowArrangement arrangement) {
        switch (arrangement) {
            case MAXIMIZE -> maximise(window);
            case MINIMIZE -> minimise(window);
            case RESTORE -> restore(window);
            case ACTIVATE -> activate(window);
        }
        isPictureRequired = true;
    }

    private void maximise(GobValue window) {
        GobStorage held = window.storage();
        if (maximised.containsKey(held) && !minimised.contains(held)) {
            return;
        }
        minimised.remove(held);
        maximised.putIfAbsent(held, new PlaceBeforeMaximising(held.size(), held.offset()));
        fitToViewport(window);
        queued.add(ScreenEventType.MAXIMIZE, window, new ScreenEventDetail.NothingMore());
    }

    private void fitToViewport(GobValue window) {
        window.storage().setOffset(PairValue.of(0, 0));
        window.storage().size(viewport);
        queued.add(ScreenEventType.RESIZE, window,
                new ScreenEventDetail.At((int) Math.round(viewport.x()), (int) Math.round(viewport.y())));
    }

    private void minimise(GobValue window) {
        if (minimised.add(window.storage())) {
            queued.add(ScreenEventType.MINIMIZE, window, new ScreenEventDetail.NothingMore());
        }
    }

    private void restore(GobValue window) {
        GobStorage held = window.storage();
        boolean wasMinimised = minimised.remove(held);
        PlaceBeforeMaximising before = maximised.remove(held);
        if (!wasMinimised && before == null) {
            return;
        }
        if (before != null) {
            held.size(before.size());
            held.setOffset(before.offset());
        }
        queued.add(ScreenEventType.RESIZE, window, new ScreenEventDetail.At(
                (int) Math.round(held.size().x()), (int) Math.round(held.size().y())));
        queued.add(ScreenEventType.RESTORE, window, new ScreenEventDetail.NothingMore());
    }

    private void activate(GobValue window) {
        gobValues.removeIf(window::sharesStorageWith);
        gobValues.add(window);
        surface.giveKeyboardTo(window);
    }

    private List<DrawingCommand> paintPage() {
        List<GobValue> windows = listWindowsFromBottomToTop();
        List<GobValue> shownElsewhere = windows.stream().filter(this::isShownElsewhere).collect(Lists.snapshot());
        List<GobValue> painted = new ArrayList<>(rootPaneChildren().stream()
                .filter(child -> !hasWindow(child)).collect(Lists.snapshot()));
        painted.addAll(windows.stream().filter(window -> !isShownElsewhere(window)).collect(Lists.snapshot()));
        List<DrawingCommand> page = new ArrayList<>(PaintList.ofScreen(root, painted,
                (int) Math.round(viewport.x()), (int) Math.round(viewport.y()),
                drawDialect).calls(textMeasurement()));
        int raisedBy = raisedForKeyboard();
        if (raisedBy > 0) {
            page.replaceAll(command -> DrawingCommand.placeUnder(command, Transform.moveBy(0, -raisedBy)));
        }
        for (GobValue window : shownElsewhere) {
            ShownWindow shown = whereShown(window);
            Transform outer = shown.asTransform();
            PaintList.ofWindow(window, drawDialect).calls(textMeasurement())
                    .forEach(command -> page.add(DrawingCommand.confineTo(
                            DrawingCommand.placeUnder(command, outer), shown.frame())));
        }
        return page;
    }

    private boolean isShownElsewhere(GobValue window) {
        ShownWindow shown = whereShown(window);
        return shown.scale() != 1.0
                || shown.zoom().isZoomed()
                || shown.across() != (int) Math.round(window.storage().offset().x())
                || shown.down() + raisedForKeyboard() != (int) Math.round(window.storage().offset().y());
    }

    private ShownWindow whereShown(GobValue window) {
        GobStorage held = window.storage();
        WindowZoom zoom = zooms.getOrDefault(held, WindowZoom.NONE);
        if (viewport.x() <= 0 || viewport.y() <= 0) {
            return ShownWindow.of(PairValue.of(Double.MAX_VALUE, Double.MAX_VALUE), held.size(), held.offset(), 0)
                    .withZoom(zoom);
        }
        return ShownWindow.of(viewport, held.size(), held.offset(), raisedForKeyboard()).withZoom(zoom);
    }

    @Override
    public void zoomWindow(GobValue window, double factor, PairValue centre) {
        ShownWindow shown = whereShown(window);
        int[] to = shown.mapForward(centre.x(), centre.y());
        int[] from = zoomedFrom.orElse(to);
        WindowZoom next = shown.zoom().zoomedBy(factor, from[0], from[1], to[0], to[1], shown);
        if (next.isZoomed()) {
            zooms.put(window.storage(), next);
        } else {
            zooms.remove(window.storage());
        }
        zoomedFrom = Optional.of(to);
        isPictureRequired = true;
    }

    private int raisedForKeyboard() {
        if (keyboardHigh <= 0 || keptAboveTheKeyboard.isEmpty()) {
            return 0;
        }
        GobValue attached = keptAboveTheKeyboard.get();
        GobValue window = windowHolding(attached);
        if (gobValues.stream().noneMatch(window::sharesStorageWith)) {
            return 0;
        }
        GobStorage held = window.storage();
        ShownWindow shown = ShownWindow.of(viewport, held.size(), held.offset(), 0);
        double bottomInWindow = offsetWithinWindow(attached.storage(), held) + attached.storage().size().y();
        double bottomOnScreen = shown.down() + bottomInWindow * shown.scale();
        return (int) Math.max(0, Math.round(bottomOnScreen - (viewport.y() - keyboardHigh)));
    }

    private static double offsetWithinWindow(GobStorage gob, GobStorage window) {
        double down = 0;
        for (GobStorage at = gob; at != null && at != window; at = at.parent()) {
            down += at.offset().y();
        }
        return down;
    }

    private GobValue windowHolding(GobValue gob) {
        for (GobValue window : gobValues) {
            for (GobStorage at = gob.storage(); at != null; at = at.parent()) {
                if (at == window.storage()) {
                    return window;
                }
            }
        }
        return gob;
    }

    private boolean isOnAttachedGob(ScreenEventDetail detail) {
        int[] at = switch (detail) {
            case ScreenEventDetail.At(int across, int down) -> new int[] {across, down};
            case ScreenEventDetail.Pointer(int across, int down, Set<PointerFlag> flags) -> new int[] {across, down};
            default -> null;
        };
        if (at == null || keptAboveTheKeyboard.isEmpty()) {
            return true;
        }
        GobValue attached = keptAboveTheKeyboard.get();
        GobValue window = windowHolding(attached);
        int[] within = whereShown(window).mapBack(at[0], at[1]);
        PairValue corner = cornerWithin(window, attached);
        PairValue size = attached.storage().size();
        return within[0] >= corner.x() && within[0] < corner.x() + size.x()
                && within[1] >= corner.y() && within[1] < corner.y() + size.y();
    }

    private static PairValue cornerWithin(GobValue window, GobValue attached) {
        double left = 0;
        double top = 0;
        for (GobStorage step = attached.storage(); step != null && step != window.storage(); step = step.parent()) {
            left += step.offset().x();
            top += step.offset().y();
        }
        return PairValue.of(left, top);
    }

    private void moveTypedPassword() {
        if (typedPassword.isEmpty() || keptAboveTheKeyboard.isEmpty()) {
            return;
        }
        PasswordInput known = typedPassword.get();
        PasswordInput placed = placePasswordInput(keptAboveTheKeyboard.get(), known.holdsText());
        if (!placed.equals(known)) {
            typedPassword = Optional.of(placed);
            viewer.movePassword(placed);
        }
    }

    private PasswordInput placePasswordInput(GobValue attached, boolean holdsText) {
        GobValue window = windowHolding(attached);
        ShownWindow shown = whereShown(window);
        PairValue corner = cornerWithin(window, attached);
        PairValue size = attached.storage().size();
        int[] from = shown.mapForward(corner.x(), corner.y());
        int[] to = shown.mapForward(corner.x() + size.x(), corner.y() + size.y());
        return new PasswordInput(from[0], from[1], to[0] - from[0], to[1] - from[1], holdsText);
    }

    private void lowerKeyboard() {
        keptAboveTheKeyboard = Optional.empty();
        typedPassword = Optional.empty();
        isPictureRequired = true;
        viewer.releaseTyping();
    }

    private void acceptMeasurements() {
        for (ScreenMeasurement next = measurements.poll(); next != null; next = measurements.poll()) {
            dispatchToInterpreter(next.width(), next.height());
        }
    }

    private void addressAllEvents() {
        for (ScreenPost next = posts.poll(); next != null; next = posts.poll()) {
            List<ScreenReport> reports = switch (next) {
                case ScreenPost.Reported(ScreenReport report) -> List.of(report);
                case ScreenPost.Pointed(PointerReport report, long receivedAt) -> {
                    if (report.change() == PointerChange.DOWN) {
                        zoomedFrom = Optional.empty();
                    }
                    yield presses.take(report, receivedAt);
                }
                case ScreenPost.PageLeft(long leftAt) -> {
                    pageLeftAt = OptionalLong.of(leftAt);
                    yield List.of();
                }
                case ScreenPost.PageArrived() -> {
                    pageLeftAt = OptionalLong.empty();
                    requirePictureAndTitle();
                    yield List.of();
                }
            };
            reports.forEach(this::address);
        }
        presses.passTime(millisecondsNow.getAsLong()).forEach(this::address);
        closeWindowsOfDepartedPage();
    }

    private void requirePictureAndTitle() {
        isPictureRequired = true;
        titleShown = Optional.empty();
    }

    private void closeWindowsOfDepartedPage() {
        if (pageLeftAt.isPresent()
                && millisecondsNow.getAsLong() - pageLeftAt.getAsLong() >= MILLISECONDS_FOR_PAGE_TO_RETURN) {
            pageLeftAt = OptionalLong.empty();
            address(new ScreenReport(ScreenEventType.CLOSE, new ScreenEventDetail.NothingMore()));
        }
    }

    private void address(ScreenReport report) {
        if (isPress(report.type()) && keptAboveTheKeyboard.isPresent() && !isOnAttachedGob(report.detail())) {
            lowerKeyboard();
        }
        List<ScreenEvent> events = surface.address(report.type(), report.detail(), listWindowsFromBottomToTop(),
                this::whereShown);
        for (ScreenEvent event : events) {
            queued.add(event.type(), event.window(), event.detail());
        }
    }

    private static boolean isPress(ScreenEventType type) {
        return type == ScreenEventType.DOWN || type == ScreenEventType.ALT_DOWN || type == ScreenEventType.AUX_DOWN;
    }

    private void dispatchToInterpreter(int wide, int high) {
        this.viewport = PairValue.of(wide, high);
        if (root != null) {
            root.storage().size(viewport);
        }
        refitMaximisedWindows();
        fitResizableWindows();
    }

    private void refitMaximisedWindows() {
        for (GobValue window : List.copyOf(gobValues)) {
            if (maximised.containsKey(window.storage()) && !window.storage().size().equals(viewport)) {
                fitToViewport(window);
                isPictureRequired = true;
            }
        }
    }

    private List<GobValue> listWindowsFromBottomToTop() {
        if (root == null) {
            return List.of();
        }
        return gobValues.stream()
                .filter(this::isInRootsPane)
                .filter(window -> !minimised.contains(window.storage())).collect(Lists.snapshot());
    }

    private record PlaceBeforeMaximising(PairValue size, PairValue offset) {
    }


    @Override
    public void takeTyping(String heading) {
        viewer.takeTyping(heading);
    }

    @Override
    public void releaseTyping() {
        viewer.releaseTyping();
    }

    @Override
    public void showSoftKeyboard(Optional<GobValue> attached) {
        keptAboveTheKeyboard = attached;
        typedPassword = Optional.empty();
        isPictureRequired = true;
        viewer.takeTyping("");
    }

    @Override
    public void showPasswordKeyboard(GobValue attached, boolean holdsText) {
        keptAboveTheKeyboard = Optional.of(attached);
        isPictureRequired = true;
        PasswordInput placed = placePasswordInput(attached, holdsText);
        typedPassword = Optional.of(placed);
        viewer.takePassword(placed);
    }

    @Override
    public void useCursor(ScreenCursor cursor) {
        viewer.useCursor(cursor);
    }

    @Override
    public void captureFunctionKeys(List<String> keys) {
        viewer.captureFunctionKeys(keys);
    }

    @Override
    public TouchTarget touchTarget() {
        return viewer.touchTarget();
    }

    public interface Viewer {
        boolean isConnected();
        default boolean awaitConnection() {
            return isConnected();
        }
        void paint(List<DrawingCommand> painting);
        TextMeasurement textMeasurement(DefaultFont carried);
        default void takePostedLines() {
        }
        default void takeTyping(String heading) {
        }
        default void takePassword(PasswordInput input) {
            takeTyping("");
        }
        default void movePassword(PasswordInput input) {
        }
        default void releaseTyping() {
        }
        default void useCursor(ScreenCursor cursor) {
        }
        default void captureFunctionKeys(List<String> keys) {
        }
        default TouchTarget touchTarget() {
            return TouchTarget.REACH;
        }
        default PressRule pressRule() {
            return PressRule.onThePage();
        }
        default int screenDpi() {
            return CSS_PIXELS_PER_INCH;
        }
        default void showTitle(String title) {
        }
        default Optional<ImagePort.Pixels> paintOffscreen(List<DrawingCommand> painting, int wide, int high) {
            return Optional.empty();
        }
    }

    private sealed interface ScreenPost {

        record Reported(ScreenReport report) implements ScreenPost {
        }

        record Pointed(PointerReport report, long receivedAt) implements ScreenPost {
        }

        record PageLeft(long leftAt) implements ScreenPost {
        }

        record PageArrived() implements ScreenPost {
        }
    }

    private record ScreenMeasurement(int width, int height) {
    }

    private enum SurfaceVisibility {
        HIDDEN,
        SHOWN
    }

}
