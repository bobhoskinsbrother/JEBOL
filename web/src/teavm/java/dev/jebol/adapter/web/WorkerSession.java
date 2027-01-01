package dev.jebol.adapter.web;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.adapter.host.DrawingJson;
import dev.jebol.adapter.host.PropertiesMachine;
import dev.jebol.application.Bounds;
import dev.jebol.application.DefaultFont;
import dev.jebol.application.Extension;
import dev.jebol.application.Interpreter;
import dev.jebol.application.LayeredFiles;
import dev.jebol.application.MemoryFiles;
import dev.jebol.application.OneSurfaceScreen;
import dev.jebol.application.ScriptOutcome;
import dev.jebol.application.ThreadPause;
import dev.jebol.application.WebExtensionProvider;
import dev.jebol.domain.host.PasswordInput;
import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.Fired;
import dev.jebol.domain.host.Firing;
import dev.jebol.domain.host.HistoryEntry;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.ImagePort;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.TextMeasurement;
import dev.jebol.domain.value.StringValue;
import org.teavm.jso.JSBody;
import org.teavm.jso.core.JSPromise;
import org.teavm.jso.function.JSConsumer;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ServiceLoader;

final class WorkerSession implements PageViewer {

    private static final String TOP_OF_FILES = "/";
    private static final String PICK_FOLDER = "/picked/";

    private final PickedFiles files;
    private final PageMidiDevices midi;
    private final WebBackground background;
    private final PageNotifications notifications;
    private final PageLocation location;
    private final PageCamera camera;
    private final OneSurfaceScreen screen;
    private final Interpreter interpreter;
    private final Optional<PageDebugger> debugger;
    private final HistoryMessage history = new HistoryMessage();
    private final TextMeasurement measuredAsDrawn = new BrowserTextMeasurement();
    private final WebConsole console = new WebConsole();
    private Optional<ScriptHandOver> waitingForScript = Optional.empty();
    private Optional<String> nameOfApp = Optional.empty();
    private Optional<Fired> firingToHear = Optional.empty();
    private boolean pageHasSpoken;

    WorkerSession(SiteExtensions allowed, Optional<PageDebugger> debugger) {
        this.debugger = debugger;
        WorkerRoundTrip page = new WorkerRoundTrip();
        files = new PickedFiles(new LayeredFiles(new MemoryFiles(BrowserStore.openForPage()),
                CarriedAppFiles.fetchedByWorker()), PICK_FOLDER, page);
        midi = new PageMidiDevices(page, this::takePostedLines);
        background = new WebBackground(page);
        notifications = new PageNotifications(page);
        location = new PageLocation(page);
        camera = new PageCamera(page);
        HostPorts ports = HostPorts.none()
                .withCarriedFiles(new ClasspathFiles())
                .withMachine(new PropertiesMachine())
                .withPause(new PageListeningPause(new ThreadPause(), this::takePostedLines))
                .withDigests(new BrowserDigests())
                .withConsole(console)
                .withFiles(files)
                .withHttp(new WebHttp())
                .withWindows(new PageWindows(page, files))
                .withClipboard(new PageClipboard(page))
                .withMidiDevices(midi)
                .withImages(new BrowserImageCodec(new BrowserImages()))
                .withBackground(background)
                .withNotifications(notifications)
                .withLocation(location)
                .withCamera(camera);
        screen = PageScreen.showTo(this, ports.carriedFiles());
        Bounds bounds = addSiteExtensions(new ShippedPageBounds().bounds(), allowed);
        interpreter = Interpreter.createOn(ports.withScreen(screen), this::relayPrinted,
                debugger.map(PageDebugger::breakpointWord).map(bounds::add).orElse(bounds));
        interpreter.setSystemValue("page-origin", StringValue.of(pageOrigin()));
        debugger.ifPresent(watching -> watching.watch(interpreter));
    }

    @JSBody(script = "return self.location.origin;")
    private static native String pageOrigin();

    private static Bounds addSiteExtensions(Bounds bounds, SiteExtensions allowed) {
        Bounds added = bounds;
        for (WebExtensionProvider provider : ServiceLoader.load(WebExtensionProvider.class)) {
            Extension extension = provider.provide();
            if (allowed.allows(extension.name())) {
                added = added.add(extension);
            }
        }
        return added;
    }

    void serve() {
        say("booted", "");
        while (true) {
            String source = awaitScript().await();
            hearHandedFiring();
            ScriptOutcome outcome = run(source);
            debugger.ifPresent(watching -> watching.tellEnded(outcome));
            say("finished", interpreter.display(outcome));
        }
    }

    private ScriptOutcome run(String source) {
        Optional<String> name = nameOfApp;
        nameOfApp = Optional.empty();
        return name.map(app -> interpreter.runScript(source, TOP_OF_FILES + app))
                .orElseGet(() -> interpreter.run(source));
    }

    void hearEditor(String message) {
        debugger.ifPresent(listening -> listening.take(message));
    }

    void handOverApp(String source, String name, String colour, String look) {
        interpreter.declareApp(DeclaredApp.fromWritten(colour, look));
        nameOfApp = Optional.of(name);
        handOver(source);
    }

    void handOver(String source) {
        Optional<ScriptHandOver> waiting = waitingForScript;
        waitingForScript = Optional.empty();
        waiting.ifPresentOrElse(
                handOver -> handOver.resolve().accept(source),
                () -> say("failed", "a script is already running in this worker"));
    }

    void runFiring(String kind, String name, String script) {
        firingToHear = Optional.of(new Fired(Firing.Kind.valueOf(kind.toUpperCase(Locale.ROOT)), name, true));
        handOver("do %/" + script.replaceFirst("^/+", ""));
    }

    private void hearHandedFiring() {
        Optional<Fired> handed = firingToHear;
        firingToHear = Optional.empty();
        handed.ifPresent(fired -> {
            takePostedLines();
            background.hear(fired);
        });
    }

    @Override
    public boolean isConnected() {
        takePostedLines();
        return pageHasSpoken;
    }

    @Override
    public TextMeasurement textMeasurement(DefaultFont carried) {
        return measuredAsDrawn;
    }

    @Override
    public void paint(List<DrawingCommand> painting) {
        postToPage("{" + field("type", "paint") + ","
                + DrawingJson.asString("picture") + ":"
                + DrawingJson.write(painting,
                        (int) Math.round(screen.viewport().x()),
                        (int) Math.round(screen.viewport().y()))
                + "}");
    }

    @Override
    public Optional<ImagePort.Pixels> paintOffscreen(List<DrawingCommand> painting, int wide, int high) {
        return BrowserPainting.paintOnWhite(painting, wide, high);
    }

    @Override
    public void takeTyping(String heading) {
        postToPage(TypingMessage.takeTyping(heading).write());
    }

    @Override
    public void takePassword(PasswordInput input) {
        postToPage(TypingMessage.takePassword(input).write());
    }

    @Override
    public void movePassword(PasswordInput input) {
        postToPage(TypingMessage.movePassword(input).write());
    }

    @Override
    public void releaseTyping() {
        postToPage(TypingMessage.releaseTyping().write());
    }

    @Override
    public void useCursor(String message) {
        postToPage(message);
    }

    @Override
    public void captureFunctionKeys(List<String> keys) {
        postToPage(new FunctionKeysMessage(keys).write());
    }

    @Override
    public void takePostedLines() {
        for (String posted = takeInbox(); posted != null; posted = takeInbox()) {
            pageHasSpoken = true;
            route(new PageEvent(posted));
        }
    }

    private JSPromise<String> awaitScript() {
        return new JSPromise<>((handedOver, refused) ->
                waitingForScript = Optional.of(new ScriptHandOver(handedOver)));
    }

    private record ScriptHandOver(JSConsumer<String> resolve) {
    }

    private void route(PageEvent said) {
        if (said.isMeasurement()) {
            if (said.isWholeMeasurement()) {
                screen.reportColourScheme(said.readColourScheme());
                screen.measure(said.width(), said.height());
            }
        } else if (said.isKeyboardMeasurement()) {
            screen.measureKeyboard(said.height());
        } else if (said.isNotificationAnswer()) {
            notifications.take(said);
        } else if (said.isLocationMove() || said.isLocationLoss()) {
            location.take(said);
        } else if (said.isCameraFrame() || said.isCameraLoss()) {
            camera.take(said);
        } else if (said.isFiring()) {
            said.readFiring().ifPresent(background::hear);
        } else if (said.isArrival() || said.isMove()) {
            said.reportHistory(screen.navigation());
        } else if (said.isPointer()) {
            said.readPointer().ifPresent(screen::reportPointer);
        } else if (said.isMidiArrival()) {
            said.readConnection().ifPresent(connection ->
                    said.readOctets().ifPresent(octets -> midi.takeArrival(connection, octets)));
        } else {
            said.asEvent().ifPresent(kind -> said.readDetails(kind).ifPresent(detail -> screen.report(kind, detail)));
        }
    }

    @Override
    public void changeHistory(String move, HistoryEntry entry) {
        postToPage(history.navigate(move, entry));
    }

    @Override
    public void guardLeaving(boolean unsavedWork) {
        postToPage(history.guard(unsavedWork));
    }

    @Override
    public void showTitle(String title) {
        postToPage(history.title(title));
    }

    private void relayPrinted(String text) {
        debugger.ifPresent(watching -> watching.tellPrinted(text));
        postToPage("{" + field("type", "printed") + "," + field("text", text) + ","
                + field("stream", console.printsToErrors() ? "error" : "output") + "}");
    }

    private void say(String kind, String text) {
        postToPage("{" + field("type", kind) + "," + field("text", text) + "}");
    }

    private String field(String name, String value) {
        return DrawingJson.asString(name) + ":" + DrawingJson.asString(value);
    }

    @JSBody(params = "message", script = "self.postMessage(message);")
    private static native void postToPage(String message);

    @JSBody(script = "return inbox.length > 0 ? inbox.shift() : null;")
    private static native String takeInbox();
}
