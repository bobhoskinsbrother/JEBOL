package dev.jebol.devtools.gradle;

import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.options.Option;
import dev.jebol.devtools.AppRun;
import dev.jebol.devtools.PlaceToRun;
import dev.jebol.devtools.Platform;

import java.util.Optional;

public abstract class RunApp extends AppTask {

    @Internal
    @Option(option = "web", description = "Run the app in the browser itself, on the page packageWeb makes for it")
    public abstract Property<Boolean> getWeb();

    @Internal
    @Option(option = "screen", description = "window, which it is when none is named, or web to show the app that runs here on a page in a browser")
    public abstract Property<String> getScreen();

    @Internal
    @Option(option = "port", description = "Serve the app on this port, where any free one is used")
    public abstract Property<String> getPort();

    @Internal
    @Option(option = "debug-port", description = "Let an editor on this machine debug the app through this port, 0 for any free one")
    public abstract Property<String> getDebugPort();

    @Internal
    @Option(option = "android", description = "Run the app on an Android phone or emulator, from the package packageAndroid makes")
    public abstract Property<Boolean> getAndroid();

    @Internal
    @Option(option = "ios", description = "Run the app in the iOS simulator, from the app packageIos makes, on a Mac")
    public abstract Property<Boolean> getIos();

    @Internal
    @Option(option = "device", description = "The serial number of the phone for --android, or the name of the simulator for --ios")
    public abstract Property<String> getDevice();

    Platform choosePlace() {
        return where().choose(getRelease().get());
    }

    private PlaceToRun where() {
        return new PlaceToRun(getWeb().getOrElse(false), getAndroid().getOrElse(false), getIos().getOrElse(false),
                Optional.ofNullable(getScreen().getOrNull()), Optional.ofNullable(getPort().getOrNull()),
                Optional.ofNullable(getDebugPort().getOrNull()), false, Optional.ofNullable(getDevice().getOrNull()));
    }

    @TaskAction
    public void run() {
        new AppRun(workshop(), where()).runUntilStopped();
    }
}
