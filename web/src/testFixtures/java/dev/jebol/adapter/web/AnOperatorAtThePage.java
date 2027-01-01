package dev.jebol.adapter.web;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptException;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.Keys;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.WindowType;
import org.openqa.selenium.bidi.browsingcontext.BrowsingContext;
import org.openqa.selenium.bidi.browsingcontext.CreateContextParameters;
import org.openqa.selenium.bidi.browsingcontext.UserPromptOpened;
import org.openqa.selenium.bidi.browsingcontext.UserPromptType;
import org.openqa.selenium.bidi.module.Browser;
import org.openqa.selenium.bidi.module.BrowsingContextInspector;
import org.openqa.selenium.bidi.module.Script;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.firefox.FirefoxCommandContext;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.interactions.Actions;
import org.openqa.selenium.logging.LogEntry;
import org.openqa.selenium.logging.LogType;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.openqa.selenium.json.Json;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class AnOperatorAtThePage implements AutoCloseable {

    private static final Duration PATIENCE = Duration.ofSeconds(60);
    private static final Duration TO_DELIVER_A_SYNC = Duration.ofSeconds(10);
    private static final int TIMES_TO_OFFER_A_SYNC = 6;
    private static final String SYNC_DELIVERED = "Dispatched periodicsync event";

    private static final List<String> PERMISSIONS_EVERY_PAGE_IS_GRANTED =
            List.of("clipboardReadWrite", "clipboardSanitizedWrite", "midi", "midiSysex", "periodicBackgroundSync",
                    "notifications", "geolocation", "videoCapture");

    private final PageBrowsers browsers;
    private final String browserName;
    private final String origin;
    private final List<String> deniedPermissions = new ArrayList<>();
    private final List<String> askedPermissions = new ArrayList<>();
    private Optional<Map<String, Object>> browsersPosition = Optional.empty();
    private Optional<String> systemsPreference = Optional.empty();
    private Optional<String> browsersZone = Optional.empty();
    private final BlockingQueue<UserPromptOpened> leavePrompts = new LinkedBlockingQueue<>();
    private Optional<UserPromptOpened> openLeavePrompt = Optional.empty();
    private Optional<ChromesDevToolsSocket> serviceWorkersConsole = Optional.empty();
    private final List<String> serviceWorkerSaid = new CopyOnWriteArrayList<>();
    private Optional<BrowsingContextInspector> watchingForLeavePrompts = Optional.empty();
    private Optional<String> consoleRecorder = Optional.empty();

    private static final String RECORD_THE_CONSOLE = """
            () => {
              const kept = [];
              window.jebolConsoleRecord = kept;
              for (const method of ['log', 'error']) {
                const original = console[method].bind(console);
                console[method] = (...said) => {
                  kept.push({ method: method, text: said.map(String).join(' ') });
                  original(...said);
                };
              }
            }""";

    private static final String READ_THE_CONSOLE = """
            return (window.jebolConsoleRecord || [])
                .filter(each => each.method === arguments[0]).map(each => each.text);""";

    private static final String DESCRIBE_THE_PAGE = """
            const loading = document.getElementById('loading');
            return 'the page at ' + location.href + ' is ' + document.readyState
                + (window.jebolConsoleRecord ? '' : ', its console is not recorded')
                + (loading ? ', and it still shows: ' + loading.innerText.trim() : '')
                + '; it fetched ' + performance.getEntriesByType('resource')
                    .map(each => each.name.split('/').pop() + ' ' + each.responseStatus).join(', ');""";

    private static final String SAVE_LOGIN = """
            const [origin, password, done] = arguments;
            const login = Cc['@mozilla.org/login-manager/loginInfo;1'].createInstance(Ci.nsILoginInfo);
            login.init(origin, origin, null, 'somebody', password, '', '');
            Services.logins.initializationPromise
                .then(() => Services.logins.addLoginAsync(login))
                .then(() => done(''), refused => done(String(refused)));""";

    private static final String FORGET_LOGINS = """
            const done = arguments[0];
            Services.logins.removeAllLoginsAsync()
                .then(() => done(''), refused => done(String(refused)));""";

    private Optional<String> savedPassword = Optional.empty();
    private boolean everyPopupBlocked;
    private boolean leavingWatched;
    private PageBrowsers.AStartedBrowser started;
    private String userContext;
    private WebDriver browser;
    private Path downloads;
    private Supplier<String> describesRequests = () -> "not known here";

    public AnOperatorAtThePage(PageBrowsers browsers, String browserName, String address) {
        this.browsers = browsers;
        this.browserName = browserName;
        this.origin = address.endsWith("/") ? address.substring(0, address.length() - 1) : address;
    }

    AnOperatorAtThePage(PageBrowsers browsers, String browserName, ShippedRunner runner) {
        this(browsers, browserName, runner.origin());
        describesRequests = runner::describeRequests;
    }

    public AnOperatorAtThePage whoseBrowserBlocksEveryPopup() {
        everyPopupBlocked = true;
        return this;
    }

    public AnOperatorAtThePage whoseBrowserDenies(String permission) {
        deniedPermissions.add(permission);
        return this;
    }

    public AnOperatorAtThePage whoseBrowserAsksFor(String permission) {
        askedPermissions.add(permission);
        return this;
    }

    public AnOperatorAtThePage whoseBrowserIsAt(double latitude, double longitude, double accuracy) {
        browsersPosition = Optional.of(Map.of("latitude", latitude, "longitude", longitude, "accuracy", accuracy));
        return this;
    }

    public AnOperatorAtThePage whoseBrowserHasNoPosition() {
        browsersPosition = Optional.of(Map.of());
        return this;
    }

    public AnOperatorAtThePage whoseSystemPrefers(String scheme) {
        systemsPreference = Optional.of(scheme);
        return this;
    }

    public AnOperatorAtThePage whoseClockIsIn(String zone) {
        browsersZone = Optional.of(zone);
        return this;
    }

    public void movesTheBrowserTo(double latitude, double longitude, double accuracy) {
        ((ChromeDriver) browser).executeCdpCommand("Emulation.setGeolocationOverride",
                Map.of("latitude", latitude, "longitude", longitude, "accuracy", accuracy));
    }

    public AnOperatorAtThePage whoseLeavingIsWatched() {
        leavingWatched = true;
        return this;
    }

    public AnOperatorAtThePage whoseFirefoxSavedThePassword(String password) {
        savedPassword = Optional.of(password);
        return this;
    }

    public AnOperatorAtThePage opensThePage() {
        return opensThePageAt("");
    }

    public AnOperatorAtThePage opensThePageAt(String hash) {
        started = browsers.browserFor(
                new PageBrowsers.Configuration(browserName, everyPopupBlocked, leavingWatched));
        started.inUse().lock();
        browser = started.driver();
        downloads = started.downloads();
        try {
            openInAContextOfItsOwn(hash);
        } catch (RuntimeException couldNotOpen) {
            close();
            throw couldNotOpen;
        }
        return this;
    }

    private void openInAContextOfItsOwn(String hash) {
        startReadingTheConsole();
        userContext = new Browser(browser).createUserContext();
        if (leavingWatched) {
            watchForLeavePrompts();
        }
        if (isFirefox()) {
            openFirefoxTabAt(hash);
        } else {
            settleChromesDownloadsAndPermissions();
            openChromeTabAt(hash);
        }
    }

    private void askFirefoxItself(String script, Object... given) {
        FirefoxDriver firefox = (FirefoxDriver) browser;
        firefox.setContext(FirefoxCommandContext.CHROME);
        try {
            Object refused = firefox.executeAsyncScript(script, given);
            if (!"".equals(refused)) {
                throw new IllegalStateException("Firefox's password manager said " + refused);
            }
        } finally {
            firefox.setContext(FirefoxCommandContext.CONTENT);
        }
    }

    private void openFirefoxTabAt(String hash) {
        savedPassword.ifPresent(password -> askFirefoxItself(SAVE_LOGIN, origin, password));
        BrowsingContext tab = new BrowsingContext(browser,
                new CreateContextParameters(WindowType.TAB).userContext(userContext));
        browser.switchTo().window(tab.getId());
        browser.get(origin + "/" + hash);
    }

    private void openChromeTabAt(String hash) {
        ChromeDriver chrome = (ChromeDriver) browser;
        Map<String, Object> created = chrome.executeCdpCommand("Target.createTarget", Map.of(
                "url", "about:blank",
                "browserContextId", userContext));
        browser.switchTo().window((String) created.get("targetId"));
        browsersPosition.ifPresent(position ->
                chrome.executeCdpCommand("Emulation.setGeolocationOverride", position));
        systemsPreference.ifPresent(scheme -> chrome.executeCdpCommand("Emulation.setEmulatedMedia",
                Map.of("features", List.of(Map.of("name", "prefers-color-scheme", "value", scheme)))));
        browsersZone.ifPresent(zone ->
                chrome.executeCdpCommand("Emulation.setTimezoneOverride", Map.of("timezoneId", zone)));
        chrome.executeCdpCommand("Page.navigate", Map.of("url", origin + "/" + hash));
        chrome.executeCdpCommand("Page.resetNavigationHistory", Map.of());
    }

    private void settleChromesDownloadsAndPermissions() {
        ChromeDriver chrome = (ChromeDriver) browser;
        chrome.executeCdpCommand("Browser.setDownloadBehavior", Map.of(
                "behavior", "allow", "downloadPath", downloads.toString(),
                "browserContextId", userContext));
        chrome.executeCdpCommand("Browser.grantPermissions", Map.of(
                "origin", origin,
                "permissions", PERMISSIONS_EVERY_PAGE_IS_GRANTED,
                "browserContextId", userContext));
        for (String permission : deniedPermissions) {
            setChromesPermission(chrome, permission, "denied");
        }
        for (String permission : askedPermissions) {
            setChromesPermission(chrome, permission, "prompt");
        }
    }

    private void setChromesPermission(ChromeDriver chrome, String permission, String setting) {
        chrome.executeCdpCommand("Browser.setPermission", Map.of(
                "permission", Map.of("name", permission),
                "setting", setting,
                "origin", origin,
                "browserContextId", userContext));
    }

    private void watchForLeavePrompts() {
        BrowsingContextInspector inspector = new BrowsingContextInspector(browser);
        inspector.onUserPromptOpened(asked -> {
            if (asked.getType() == UserPromptType.BEFORE_UNLOAD) {
                leavePrompts.add(asked);
            }
        });
        watchingForLeavePrompts = Optional.of(inspector);
    }

    public WebDriver browser() {
        return browser;
    }

    Object runsInThePage(String script) {
        return ((JavascriptExecutor) browser).executeScript(script);
    }

    void opensAnotherTab() {
        new BrowsingContext(browser,
                new CreateContextParameters(WindowType.TAB).userContext(userContext));
    }

    public List<Path> listDownloads() {
        try (var listed = Files.list(downloads)) {
            return listed.toList();
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    public void reloadsThePage() {
        browser.navigate().refresh();
    }

    public void pressesReload() {
        ((JavascriptExecutor) browser).executeScript("setTimeout(() => location.reload(), 0);");
    }

    public void pressesBack() {
        browser.navigate().back();
    }

    public void pressesForward() {
        browser.navigate().forward();
    }

    public void typesTheAddress(String hash) {
        browser.get(origin + "/" + hash);
    }

    public void goesElsewhere(String path) {
        browser.get(origin + path);
    }

    public void leavesTheOrigin() {
        browser.get("about:blank");
    }

    public void opens(String path) {
        browser.get(origin + path);
    }

    public void returnsToThePage() {
        browser.get(origin + "/");
    }

    @SuppressWarnings("unchecked")
    public List<String> readThePeriodicSyncTags() {
        return (List<String>) ((JavascriptExecutor) browser).executeAsyncScript("""
                const answered = arguments[arguments.length - 1];
                navigator.serviceWorker.ready
                    .then(registration => registration.periodicSync.getTags())
                    .then(answered, problem => answered([String(problem)]));
                """);
    }

    public void firesThePeriodicSync(String tag) {
        for (int offered = 0; offered < TIMES_TO_OFFER_A_SYNC; offered++) {
            if (offersThePeriodicSync(tag, TO_DELIVER_A_SYNC)) {
                return;
            }
        }
        throw new AssertionError("Chrome delivered no periodic sync in " + TIMES_TO_OFFER_A_SYNC + " tries of "
                + TO_DELIVER_A_SYNC.toSeconds() + " s each, as when the machine is offline; " + describeServiceWorker());
    }

    @SuppressWarnings("unchecked")
    public boolean offersThePeriodicSync(String tag, Duration toDeliverIt) {
        CompletableFuture<String> registration = new CompletableFuture<>();
        CountDownLatch delivered = new CountDownLatch(1);
        try (ChromesDevToolsSocket devTools = ChromesDevToolsSocket.openOn((ChromeDriver) browser)) {
            devTools.listen("BackgroundService.backgroundServiceEventReceived", received -> {
                Map<String, Object> event = (Map<String, Object>) received.get("backgroundServiceEvent");
                if (SYNC_DELIVERED.equals(event.get("eventName")) && tag.equals(event.get("instanceId"))
                        && String.valueOf(event.get("origin")).startsWith(origin)) {
                    delivered.countDown();
                }
            });
            devTools.send("BackgroundService.setRecording", Map.of("shouldRecord", true, "service", "periodicBackgroundSync"));
            devTools.listen("ServiceWorker.workerRegistrationUpdated", updated ->
                    ((List<Map<String, Object>>) updated.get("registrations")).stream()
                            .filter(each -> !Boolean.TRUE.equals(each.get("isDeleted")))
                            .filter(each -> String.valueOf(each.get("scopeURL")).startsWith(origin))
                            .findFirst()
                            .ifPresent(each -> registration.complete(String.valueOf(each.get("registrationId")))));
            devTools.send("ServiceWorker.enable", Map.of());
            String registered = registration.orTimeout(30, TimeUnit.SECONDS).join();
            listenToTheServiceWorker();
            devTools.send("BackgroundService.startObserving", Map.of("service", "periodicBackgroundSync"));
            devTools.send("ServiceWorker.dispatchPeriodicSyncEvent", Map.of(
                    "origin", origin,
                    "registrationId", registered,
                    "tag", tag));
            boolean isDelivered = delivered.await(toDeliverIt.toMillis(), TimeUnit.MILLISECONDS);
            devTools.send("ServiceWorker.disable", Map.of());
            return isDelivered;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    public void takesTheServiceWorkerOffline() {
        setServiceWorkerOffline(true);
    }

    public void bringsTheServiceWorkerOnline() {
        setServiceWorkerOffline(false);
    }

    private void setServiceWorkerOffline(boolean isOffline) {
        listenToTheServiceWorker();
        ChromesDevToolsSocket worker = serviceWorkersConsole.orElseThrow();
        worker.send("Network.enable", Map.of());
        worker.send("Network.emulateNetworkConditions", Map.of(
                "offline", isOffline, "latency", 0, "downloadThroughput", -1, "uploadThroughput", -1));
    }

    @SuppressWarnings("unchecked")
    private void listenToTheServiceWorker() {
        if (serviceWorkersConsole.isPresent()) {
            return;
        }
        ChromesDevToolsSocket worker = ChromesDevToolsSocket.openOnServiceWorker((ChromeDriver) browser,
                origin + "/jebol-service-worker.js");
        worker.listen("Runtime.consoleAPICalled", called -> serviceWorkerSaid.add(called.get("type") + " "
                + ((List<Map<String, Object>>) called.get("args")).stream()
                        .map(argument -> String.valueOf(argument.getOrDefault("value", argument.get("description"))))
                        .collect(Collectors.joining(" "))));
        worker.listen("Runtime.exceptionThrown", thrown -> serviceWorkerSaid.add("thrown " + thrown.get("exceptionDetails")));
        worker.send("Runtime.enable", Map.of());
        serviceWorkersConsole = Optional.of(worker);
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> readTheNotificationsShown() {
        Object shown = evaluateInTheServiceWorker("""
                self.registration.getNotifications().then(shown => JSON.stringify(shown.map(each =>
                    ({ title: each.title, body: each.body, tag: each.tag }))))""");
        return new Json().toType(String.valueOf(shown), Json.LIST_OF_MAPS_TYPE);
    }

    public void clicksTheNotificationTagged(String tag) {
        answerTheNotificationTagged(tag, "notificationclick");
    }

    public void dismissesTheNotificationTagged(String tag) {
        answerTheNotificationTagged(tag, "notificationclose");
    }

    private void answerTheNotificationTagged(String tag, String eventName) {
        Object answered = evaluateInTheServiceWorker("""
                self.registration.getNotifications({ tag: %s }).then(shown => {
                  if (shown.length === 0) {
                    return 'none';
                  }
                  try {
                    self.dispatchEvent(new NotificationEvent(%s, { notification: shown[0] }));
                  } catch (extendingAnUntrustedEvent) {
                  }
                  return 'answered';
                })""".formatted(new Json().toJson(tag), new Json().toJson(eventName)));
        if (!"answered".equals(answered)) {
            throw new IllegalStateException("no notification tagged " + tag + " was showing: " + answered);
        }
    }

    @SuppressWarnings("unchecked")
    private Object evaluateInTheServiceWorker(String expression) {
        listenToTheServiceWorker();
        Map<String, Object> evaluated = serviceWorkersConsole.orElseThrow().send("Runtime.evaluate", Map.of(
                "expression", expression, "awaitPromise", true, "returnByValue", true));
        Map<String, Object> result = (Map<String, Object>) ((Map<String, Object>) evaluated.get("result")).get("result");
        return result.get("value");
    }

    public List<String> readTheServiceWorkersConsole() {
        return List.copyOf(serviceWorkerSaid);
    }

    public String describeServiceWorker() {
        return "the service worker said " + readTheServiceWorkersConsole()
                + "; the server was asked for: " + describesRequests.get();
    }

    public void waitUntilTheAddressIs(String hash) {
        waitUntil("the address became " + hash, () -> hash.equals(readTheAddressHash()));
    }

    public String readTheAddressHash() {
        return (String) ((JavascriptExecutor) browser).executeScript("return location.hash;");
    }

    public void waitUntilTheTitleIs(String title) {
        waitUntil("the tab's title became " + title, () -> title.equals(browser.getTitle()));
    }

    public void clicksTheScreen() {
        new Actions(browser).moveToElement(browser.findElement(By.id("screen")), 0, 0).click().perform();
    }

    public void waitForTheLeavePrompt() throws InterruptedException {
        UserPromptOpened asked = leavePrompts.poll(PATIENCE.toMillis(), TimeUnit.MILLISECONDS);
        if (asked == null) {
            throw new AssertionError("in " + browserName + " the browser never asked before leaving");
        }
        openLeavePrompt = Optional.of(asked);
    }

    public boolean isAskedBeforeLeaving() {
        return !leavePrompts.isEmpty();
    }

    public void staysOnThePage() {
        answerTheLeavePrompt(false);
    }

    public void leavesThePage() {
        answerTheLeavePrompt(true);
    }

    private void answerTheLeavePrompt(boolean leaving) {
        UserPromptOpened asked = openLeavePrompt.orElseThrow(() ->
                new AssertionError("in " + browserName + " there is no leave prompt to answer"));
        openLeavePrompt = Optional.empty();
        new BrowsingContext(browser, asked.getBrowsingContextId()).handleUserPrompt(leaving);
    }

    public long countOutputLinesSaying(String line) {
        return readOutput().stream().filter(line::equals).count();
    }

    public List<String> readOutput() {
        return readConsoleLines("log");
    }

    public List<String> readErrorOutput() {
        return readConsoleLines("error");
    }

    public boolean showsAnOutputPanel() {
        return !browser.findElements(By.id("out")).isEmpty();
    }

    private List<String> readConsoleLines(String method) {
        try {
            Object read = ((JavascriptExecutor) browser).executeScript(READ_THE_CONSOLE, method);
            return read instanceof List<?> lines ? lines.stream().map(String::valueOf).toList() : List.of();
        } catch (JavascriptException | StaleElementReferenceException pageWasReplaced) {
            return List.of();
        }
    }

    private void startReadingTheConsole() {
        consoleRecorder = Optional.of(new Script(browser).addPreloadScript(RECORD_THE_CONSOLE));
    }

    public void waitUntilOutputContains(String line) {
        waitUntil("the page said " + line, () -> readOutput().contains(line));
    }

    public void waitUntilOutputHas(String fragment) {
        waitUntil("the page said something with " + fragment,
                () -> readOutput().stream().anyMatch(each -> each.contains(fragment)));
    }

    public void waitUntilErrorOutputHas(String fragment) {
        waitUntil("the page reported " + fragment,
                () -> readErrorOutput().stream().anyMatch(each -> each.contains(fragment)));
    }

    public void waitUntilTypingIsNamed(String heading) {
        waitUntil("the form's typing was named " + heading, () -> !browser.findElements(By.id("jebol-typing")).isEmpty()
                && heading.equals(browser.findElement(By.id("jebol-typing")).getDomAttribute("aria-label")));
    }

    public void waitUntilTypingIs(String type) {
        waitUntil("the hidden input was of type " + type,
                () -> type.equals(readTheAttributeOf("jebol-typing", "type")));
    }

    public void waitForThePromptSaying(String fragment) {
        waitUntil("the prompt asked " + fragment, () -> !browser.findElements(By.id("jebol-ask")).isEmpty()
                && browser.findElement(By.id("jebol-ask")).isDisplayed()
                && browser.findElement(By.id("jebol-ask-text")).getText().contains(fragment));
    }

    public String readTheAttributeOf(String elementId, String attribute) {
        return browser.findElement(By.id(elementId)).getDomAttribute(attribute);
    }

    public String readTheValueOf(String elementId) {
        return browser.findElement(By.id(elementId)).getDomProperty("value");
    }

    public void accepts() {
        browser.findElement(By.id("jebol-ask-yes")).click();
    }

    public void declines() {
        browser.findElement(By.id("jebol-ask-no")).click();
    }

    public void choosesColour(String hex) {
        if (isFirefox()) {
            WebElement typed = browser.findElement(By.id("jebol-ask-hex"));
            typed.clear();
            typed.sendKeys(hex);
        } else {
            browser.findElement(By.id("jebol-ask-colour")).sendKeys(hex);
        }
        accepts();
    }

    public void choosesFiles(Path... files) {
        browser.findElement(By.id("jebol-ask-file")).sendKeys(Arrays.stream(files)
                .map(Path::toString)
                .collect(Collectors.joining("\n")));
    }

    public void choosesFolder(Path folder) {
        browser.findElement(By.id("jebol-ask-folder")).sendKeys(folder.toString());
    }

    public void types(CharSequence... keys) {
        waitUntil("the form took the keyboard", () ->
                "jebol-typing".equals(browser.switchTo().activeElement().getDomAttribute("id")));
        new Actions(browser).sendKeys(keys).perform();
    }

    public void composes(String text) {
        ((ChromeDriver) browser).executeCdpCommand("Input.imeSetComposition", Map.of(
                "text", text, "selectionStart", text.length(), "selectionEnd", text.length()));
        ((ChromeDriver) browser).executeCdpCommand("Input.insertText", Map.of("text", text));
    }

    public void pressesEnter() {
        types(Keys.ENTER);
    }

    public void pressesEscape() {
        types(Keys.ESCAPE);
    }

    public int countTabs() {
        return (int) browser.getWindowHandles().stream()
                .filter(tab -> !tab.equals(started.homeTab()))
                .count();
    }

    public void waitForTabs(int count) {
        waitUntil(count + " tabs open", () -> countTabs() == count);
    }

    public Path waitForDownload(String name) {
        Path landed = downloads.resolve(name);
        waitUntil(name + " downloaded", () -> Files.isRegularFile(landed) && !isStillDownloading());
        return landed;
    }

    @Override
    public void close() {
        if (browser == null) {
            return;
        }
        try {
            savedPassword.ifPresent(password -> askFirefoxItself(FORGET_LOGINS));
            watchingForLeavePrompts.ifPresent(BrowsingContextInspector::close);
            serviceWorkersConsole.ifPresent(ChromesDevToolsSocket::close);
            consoleRecorder.ifPresent(new Script(browser)::removePreloadScript);
            if (userContext != null) {
                new Browser(browser).removeUserContext(userContext);
            }
            browser.switchTo().window(started.homeTab());
            browser.manage().window().maximize();
            listDownloads().forEach(this::deleteDownload);
        } finally {
            browser = null;
            started.inUse().unlock();
        }
    }

    private void deleteDownload(Path landed) {
        try {
            Files.deleteIfExists(landed);
        } catch (IOException undeletable) {
            throw new UncheckedIOException(undeletable);
        }
    }

    private boolean isFirefox() {
        return browserName.equals("firefox");
    }

    private boolean isStillDownloading() {
        try (var listed = Files.list(downloads)) {
            return listed.anyMatch(file -> file.toString().endsWith(".part")
                    || file.toString().endsWith(".crdownload"));
        } catch (IOException unreadable) {
            return true;
        }
    }

    private void waitUntil(String hoped, Supplier<Boolean> condition) {
        try {
            new PageWait(browser, PATIENCE).until(anything -> hasGivenUp() || condition.get());
        } catch (TimeoutException late) {
            throw new AssertionError("in " + browserName + " " + hoped + " never happened; the page said: "
                    + readOutput() + " and complained: " + readErrorOutput() + "; " + describePage()
                    + "; the server was asked for: " + describesRequests.get(), late);
        }
        if (hasGivenUp()) {
            throw new AssertionError("in " + browserName + " the worker gave up before " + hoped
                    + "; the page complained: " + readErrorOutput());
        }
    }

    private String describePage() {
        try {
            return ((JavascriptExecutor) browser).executeScript(DESCRIBE_THE_PAGE)
                    + "; the browser's console said: " + readBrowsersConsole();
        } catch (WebDriverException unanswered) {
            return "the page does not answer: " + unanswered.getRawMessage();
        }
    }

    private List<String> readBrowsersConsole() {
        return isFirefox() ? List.of("Firefox gives no console to read")
                : browser.manage().logs().get(LogType.BROWSER).getAll().stream().map(LogEntry::toString).toList();
    }

    private boolean hasGivenUp() {
        return readErrorOutput().stream().anyMatch(line ->
                line.startsWith("failed ") || line.startsWith("worker error"));
    }

}
