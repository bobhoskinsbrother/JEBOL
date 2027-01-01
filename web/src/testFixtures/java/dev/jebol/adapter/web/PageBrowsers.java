package dev.jebol.adapter.web;

import org.junit.jupiter.api.extension.ExtensionContext;
import org.openqa.selenium.MutableCapabilities;
import org.openqa.selenium.SessionNotCreatedException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeDriverService;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.firefox.FirefoxProfile;
import org.openqa.selenium.firefox.GeckoDriverService;
import org.openqa.selenium.logging.LogType;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.StandardOpenOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;

public final class PageBrowsers implements ExtensionContext.Store.CloseableResource {

    private static final String PROMPT_HANDLING = "unhandledPromptBehavior";

    private static final Map<String, String> LEAVE_EVERY_PROMPT_TO_THE_TEST =
            Map.of("default", "ignore", "beforeUnload", "ignore");

    private static final String BIDI = "webSocketUrl";

    private static final String CHROMES_LOGS = "goog:loggingPrefs";

    private static final String FIREFOX_NAMED_BY_MACHINE = "JEBOL_FIREFOX";

    private static final int ATTEMPTS_TO_START = 3;

    private static final Path STARTING_LOCK =
            Path.of(System.getProperty("java.io.tmpdir"), "jebol-page-browsers-starting.lock");

    record Configuration(String browserName, boolean everyPopupBlocked, boolean leavingWatched) {

        boolean isFirefox() {
            return browserName.equals("firefox");
        }
    }

    record AStartedBrowser(WebDriver driver, Path downloads, String homeTab, ReentrantLock inUse) {

        boolean isAlive() {
            try {
                driver.getWindowHandles();
                return true;
            } catch (WebDriverException gone) {
                return false;
            }
        }
    }

    private final Map<Configuration, AStartedBrowser> started = new LinkedHashMap<>();

    static PageBrowsers withDriversHere() {
        DriverAlreadyHere.fetchIfMissing("chrome", Optional.empty());
        DriverAlreadyHere.fetchIfMissing("firefox", firefoxNamedByMachine());
        return new PageBrowsers();
    }

    synchronized AStartedBrowser browserFor(Configuration wanted) {
        AStartedBrowser known = started.get(wanted);
        if (known != null && known.isAlive()) {
            return known;
        }
        if (known != null) {
            stopQuietly(known);
        }
        AStartedBrowser fresh = start(wanted);
        started.put(wanted, fresh);
        return fresh;
    }

    @Override
    public synchronized void close() {
        started.values().forEach(this::stop);
        started.clear();
    }

    private AStartedBrowser start(Configuration wanted) {
        Path downloads = makeDownloadsFolder();
        WebDriver driver = openOneAtATime(wanted, downloads);
        driver.manage().window().maximize();
        return new AStartedBrowser(driver, downloads, driver.getWindowHandle(), new ReentrantLock());
    }

    private WebDriver openOneAtATime(Configuration wanted, Path downloads) {
        SessionNotCreatedException refused = null;
        for (int attempt = 1; attempt <= ATTEMPTS_TO_START; attempt++) {
            try (FileChannel lockFile = FileChannel.open(STARTING_LOCK, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                FileLock held = lockFile.lock();
                try {
                    Optional<DriverAlreadyHere> here = attempt == 1 ? findDriver(wanted) : Optional.empty();
                    return wanted.isFirefox() ? openFirefox(wanted, downloads, here) : openChrome(wanted, here);
                } finally {
                    held.release();
                }
            } catch (SessionNotCreatedException startFailed) {
                if (refused == null) {
                    refused = startFailed;
                } else {
                    refused.addSuppressed(startFailed);
                }
            } catch (IOException noLock) {
                throw new UncheckedIOException(noLock);
            }
        }
        throw refused;
    }

    private static Optional<DriverAlreadyHere> findDriver(Configuration wanted) {
        return DriverAlreadyHere.find(wanted.browserName(),
                wanted.isFirefox() ? firefoxNamedByMachine() : Optional.empty());
    }

    private void stopQuietly(AStartedBrowser browser) {
        try {
            stop(browser);
        } catch (WebDriverException alreadyGone) {
            deleteFolder(browser.downloads());
        }
    }

    private void stop(AStartedBrowser browser) {
        try {
            browser.driver().quit();
        } finally {
            deleteFolder(browser.downloads());
        }
    }

    private Path makeDownloadsFolder() {
        try {
            return Files.createTempDirectory("jebol-page-downloads");
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
    }

    private void deleteFolder(Path folder) {
        try (Stream<Path> inside = Files.walk(folder)) {
            inside.sorted(Comparator.reverseOrder()).forEach(this::deleteOne);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    private void deleteOne(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException undeletable) {
            throw new UncheckedIOException(undeletable);
        }
    }

    private WebDriver openChrome(Configuration wanted, Optional<DriverAlreadyHere> here) {
        ChromeOptions asked = new ChromeOptions();
        asked.addArguments("--headless=new", "--no-sandbox", "--window-size=1000,700",
                "--force-device-scale-factor=1", "--hide-scrollbars",
                "--use-fake-device-for-media-stream",
                "--use-file-for-fake-video-capture=" + ChromesFakeCamera.writeBarsVideo());
        asked.setExperimentalOption("prefs", Map.of("download.prompt_for_download", false));
        asked.setCapability(CHROMES_LOGS, Map.of(LogType.BROWSER, "ALL"));
        speakBidi(asked, wanted);
        ChromeDriverService.Builder service = new ChromeDriverService.Builder();
        here.ifPresent(found -> {
            asked.setBinary(found.browser());
            service.usingDriverExecutable(found.driver());
        });
        return new ChromeDriver(service.build(), asked);
    }

    private WebDriver openFirefox(Configuration wanted, Path downloads, Optional<DriverAlreadyHere> here) {
        FirefoxProfile profile = new FirefoxProfile();
        profile.setPreference("browser.download.folderList", 2);
        profile.setPreference("browser.download.dir", downloads.toString());
        profile.setPreference("browser.download.useDownloadDir", true);
        profile.setPreference("browser.download.always_ask_before_handling_new_types", false);
        profile.setPreference("dom.events.testing.asyncClipboard", true);
        profile.setPreference("dom.webmidi.enabled", true);
        profile.setPreference("midi.testing", true);
        profile.setPreference("midi.prompt.testing", true);
        profile.setPreference("media.navigator.permission.disabled", true);
        profile.setPreference("media.navigator.streams.fake", true);
        profile.setPreference("dom.webmidi.gated", false);
        profile.setPreference("dom.disable_beforeunload", false);
        profile.setPreference("signon.rememberSignons", true);
        profile.setPreference("signon.autofillForms", true);
        if (wanted.everyPopupBlocked()) {
            profile.setPreference("dom.popup_allowed_events", "");
            profile.setPreference("dom.popup_maximum", 0);
            profile.setPreference("dom.disable_open_click_delay", 0);
        }
        FirefoxOptions asked = new FirefoxOptions();
        firefoxNamedByMachine().ifPresent(asked::setBinary);
        asked.addArguments("-headless", "-width=1000", "-height=700");
        asked.setProfile(profile);
        speakBidi(asked, wanted);
        GeckoDriverService.Builder service = new GeckoDriverService.Builder().withAllowSystemAccess(true);
        here.ifPresent(found -> {
            asked.setBinary(found.browser());
            service.usingDriverExecutable(found.driver());
        });
        return new FirefoxDriver(service.build(), asked);
    }

    private static Optional<String> firefoxNamedByMachine() {
        return Optional.ofNullable(System.getenv(FIREFOX_NAMED_BY_MACHINE)).filter(path -> !path.isBlank());
    }

    private void speakBidi(MutableCapabilities asked, Configuration wanted) {
        asked.setCapability(BIDI, true);
        if (wanted.leavingWatched()) {
            asked.setCapability(PROMPT_HANDLING, LEAVE_EVERY_PROMPT_TO_THE_TEST);
        }
    }
}
