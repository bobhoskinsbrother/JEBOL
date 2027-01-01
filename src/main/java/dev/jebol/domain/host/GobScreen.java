package dev.jebol.domain.host;

import dev.jebol.domain.render.PaintList;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.GobStorage;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.LongSupplier;

public abstract class GobScreen implements ScreenPort {

    protected final ScreenEventQueue queued = new ScreenEventQueue();
    private final Queue<ScreenEvent> postedFromAnotherThread = new ConcurrentLinkedQueue<>();
    private final Navigation navigation;
    protected GobValue root;
    protected ObjectValue drawDialect;
    private boolean openedWindow;

    protected GobScreen(LongSupplier millisecondsNow, NavigationPort keptBy) {
        this.navigation = new Navigation(keptBy, new History(millisecondsNow), queued);
    }

    @Override
    public Navigation navigation() {
        return navigation;
    }

    @Override
    public void acceptPendingReports() {
        navigation.takeReports();
    }

    @Override
    public void useDrawDialect(Value dialect) {
        this.drawDialect = dialect instanceof ObjectValue given
                ? given
                : null;
    }

    @Override
    public void acceptRootGob(GobValue given) {
        this.root = given;
    }

    @Override
    public Optional<ImagePort.Pixels> paintGob(GobValue gob) {
        int wide = (int) Math.round(gob.storage().size().x());
        int high = (int) Math.round(gob.storage().size().y());
        return paintOffscreen(PaintList.of(gob, drawDialect), Math.max(0, wide), Math.max(0, high));
    }

    protected Optional<ImagePort.Pixels> paintOffscreen(PaintList painting, int wide, int high) {
        return Optional.empty();
    }

    /**
     * Leaves an event where a toolkit's own thread may put it, to be moved
     * into the interpreter's queue when the interpreter asks for one.
     */
    protected final void post(ScreenEventType kind, GobValue window) {
        postedFromAnotherThread.add(new ScreenEvent(kind, window));
    }

    /** The same, for an event that carries where it happened or which key. */
    protected final void post(ScreenEventType kind, GobValue window, ScreenEventDetail detail) {
        postedFromAnotherThread.add(new ScreenEvent(kind, window, detail));
    }

    @Override
    public Optional<ScreenEvent> acceptNextEvent() {
        moveEverythingPostedFromAnotherThread();
        navigation.takeReports();
        return queued.takeOldest();
    }

    protected Optional<String> readTitle(GobValue window) {
        return window.storage().readContentIfKind(GobStorage.Content.STRING) instanceof AnyStringValue title
                && !title.text().isEmpty()
                ? Optional.of(title.text())
                : Optional.empty();
    }

    private void moveEverythingPostedFromAnotherThread() {
        for (ScreenEvent next = postedFromAnotherThread.poll();
                next != null;
                next = postedFromAnotherThread.poll()) {
            followWindowWithGob(next);
            queued.add(next.type(), next.window(), next.detail());
        }
    }

    private static void followWindowWithGob(ScreenEvent posted) {
        if (posted.window() == null
                || !(posted.detail() instanceof ScreenEventDetail.At(int across, int down))) {
            return;
        }
        switch (posted.type()) {
            case RESIZE -> posted.window().storage().size(PairValue.of(across, down));
            case OFFSET -> posted.window().storage().setOffset(PairValue.of(across, down));
            default -> {
            }
        }
    }

    @Override
    public void show(GobValue gob) {
        if (!hasDisplay() && !onlyClosesWindows(gob) && !awaitDisplay()) {
            throw refuseWithNoService();
        }
        if (root == null) {
            return;
        }
        if (gob.sharesStorageWith(root)) {
            synchroniseWindowsWithPane();
            return;
        }
        if (isInRootsPane(gob)) {
            openOrRepaint(gob);
            return;
        }
        if (hasWindow(gob)) {
            closeWindowFor(gob);
            return;
        }
        findWindowHolding(gob).filter(this::hasWindow).ifPresent(this::repaintWindowFor);
    }

    @Override
    public boolean isShowingWindow(GobValue gob) {
        return root != null && isInRootsPane(gob) && hasWindow(gob);
    }

    @Override
    public void arrangeWindow(GobValue window, WindowArrangement arrangement) {
        if (!hasDisplay()) {
            throw refuseWithNoService();
        }
        if (isShowingWindow(window)) {
            arrangeOpenWindow(window, arrangement);
        }
    }

    protected abstract void arrangeOpenWindow(GobValue window, WindowArrangement arrangement);

    private boolean onlyClosesWindows(GobValue gob) {
        if (root == null) {
            return false;
        }
        return gob.sharesStorageWith(root)
                ? rootPaneChildren().isEmpty() && !gobWithWindow().isEmpty()
                : !isInRootsPane(gob) && hasWindow(gob);
    }

    protected boolean awaitDisplay() {
        return hasDisplay();
    }

    protected abstract Denied refuseWithNoService();

    protected abstract List<GobValue> gobWithWindow();

    protected abstract void openWindowFor(GobValue gob);

    protected abstract void repaintWindowFor(GobValue gob);

    protected abstract void closeWindowFor(GobValue gob);

    protected boolean hasWindow(GobValue gob) {
        return gobWithWindow().stream().anyMatch(gob::sharesStorageWith);
    }

    private void synchroniseWindowsWithPane() {
        for (GobValue standing : List.copyOf(gobWithWindow())) {
            if (!isInRootsPane(standing)) {
                closeWindowFor(standing);
            }
        }
        for (GobValue child : rootPaneChildren()) {
            openOrRepaint(child);
        }
    }

    private void openOrRepaint(GobValue gob) {
        if (hasWindow(gob)) {
            repaintWindowFor(gob);
            return;
        }
        openedWindow = true;
        openWindowFor(gob);
    }

    public final boolean hasOpenedWindow() {
        return openedWindow;
    }

    private Optional<GobValue> findWindowHolding(GobValue gob) {
        GobStorage outermost = gob.storage();
        while (outermost.parent() != null && outermost.parent() != root.storage()) {
            outermost = outermost.parent();
        }
        if (outermost.parent() == null) {
            return Optional.empty();
        }
        GobStorage inRootsPane = outermost;
        return rootPaneChildren().stream()
                .filter(child -> child.storage() == inRootsPane)
                .findFirst();
    }

    protected List<GobValue> rootPaneChildren() {
        List<GobValue> children = new ArrayList<>();
        for (Value child : root.storage().pane()) {
            if (child instanceof GobValue held) {
                children.add(held);
            }
        }
        return List.copyOf(children);
    }

    protected boolean isInRootsPane(GobValue gob) {
        return rootPaneChildren().stream().anyMatch(gob::sharesStorageWith);
    }
}
