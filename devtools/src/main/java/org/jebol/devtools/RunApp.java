package org.jebol.devtools;

import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.options.Option;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.process.ExecOperations;

import javax.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public abstract class RunApp extends AppTask {

    private static final String DEV_JAR = "jebol-dev.jar";

    @Inject
    protected abstract ExecOperations getExec();

    @Internal
    public abstract DirectoryProperty getWorkDirectory();

    @Internal
    public abstract Property<JavaLauncher> getJdk();

    @Internal
    @Option(option = "web", description = "Run the app in the browser itself, on the page packageWeb makes for it")
    public abstract Property<Boolean> getWeb();

    @Internal
    @Option(option = "screen", description = "window, or web to show the app that runs here on a page in a browser")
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

    @Internal
    public abstract DirectoryProperty getAndroidWorkDirectory();

    @Internal
    public abstract DirectoryProperty getIosWorkDirectory();

    @Internal
    public abstract Property<Boolean> getRelease();

    Platform choosePlace() {
        Map<String, Platform> places = new LinkedHashMap<>();
        if (getWeb().getOrElse(false)) {
            places.put("--web", Platform.WEB);
        }
        if (getAndroid().getOrElse(false)) {
            places.put("--android", Platform.ANDROID);
        }
        if (getIos().getOrElse(false)) {
            places.put("--ios", Platform.IOS);
        }
        if (getScreen().isPresent()) {
            places.put("--screen", Platform.runningHere());
        }
        if (places.size() > 1) {
            throw new GradleException("the app runs in one place at a time, and "
                    + String.join(" and ", places.keySet()) + " each name one");
        }
        Platform place = places.values().stream().findFirst().orElseGet(Platform::runningHere);
        boolean onDevice = place == Platform.ANDROID || place == Platform.IOS;
        if (getDevice().isPresent() && !onDevice) {
            throw new GradleException("--device names a phone for --android or a simulator for --ios, and neither was given");
        }
        if (getDebugPort().isPresent() && (place == Platform.WEB || place == Platform.IOS)) {
            throw new GradleException("--debug-port is for an app that runs here or on an Android phone");
        }
        if (onDevice && getRelease().get()) {
            throw new GradleException("a release build takes no files from here, so "
                    + String.join("", places.keySet()) + " goes without jebol.release");
        }
        return place;
    }

    @TaskAction
    public void run() {
        Platform place = choosePlace();
        Path work = getWorkDirectory().get().getAsFile().toPath();
        AppDeclaration declaration = declarationFor(place);
        Path jars = work.resolve("jars");
        gatherJars(declaration, jars);
        List<String> arguments = new ArrayList<>(List.of("-Djebol.icon=" + declaration.icon(), "-jar",
                jars.resolve(DEV_JAR).toString()));
        if (getPort().isPresent()) {
            arguments.addAll(List.of("--port", getPort().get()));
        }
        if (getDebugPort().isPresent()) {
            arguments.addAll(List.of("--debug-port", getDebugPort().get()));
        }
        if (getDevice().isPresent()) {
            arguments.addAll(List.of("--device", getDevice().get()));
        }
        switch (place) {
            case WEB -> {
                generate(Platform.WEB);
                Path site = work.resolve("site");
                warnOfLeftOut(AppSite.make(declaration, site));
                arguments.addAll(List.of("--site", site.toString()));
            }
            case ANDROID -> arguments.addAll(List.of("--android", PackageAndroid.debugPackage(
                    getAndroidWorkDirectory().get().getAsFile().toPath(), declaration).toString()));
            case IOS -> arguments.addAll(List.of("--ios", PackageIos.simulatorApp(
                    getIosWorkDirectory().get().getAsFile().toPath(), declaration).toString()));
            default -> {
                if (getScreen().isPresent()) {
                    arguments.add("--screen=" + getScreen().get());
                }
            }
        }
        arguments.add(appDirectory().toString());
        runUntilStopped(arguments, makeFolder(work.resolve("files")));
    }

    private static void gatherJars(AppDeclaration declaration, Path jars) {
        AppFiles.deleteRecursively(jars);
        Carried.copy("runtime/desktop/" + DEV_JAR, jars.resolve(DEV_JAR));
        Carried.copy("runtime/desktop/jebol-" + declaration.product().word() + ".jar",
                jars.resolve(DesktopPackage.MAIN_JAR));
        for (String extension : declaration.requires()) {
            Carried.copyFolder("runtime/extensions/" + extension + "/jvm", jars);
        }
    }

    private void runUntilStopped(List<String> arguments, Path whatItWrites) {
        int status = getExec().exec(spec -> {
            spec.setExecutable(getJdk().get().getExecutablePath().getAsFile().getPath());
            spec.setArgs(arguments);
            spec.setWorkingDir(whatItWrites.toFile());
            spec.setStandardInput(System.in);
            spec.setIgnoreExitValue(true);
        }).getExitValue();
        if (status != 0) {
            throw new GradleException("the app ended with status " + status);
        }
    }

    private static Path makeFolder(Path folder) {
        try {
            return Files.createDirectories(folder);
        } catch (IOException unmade) {
            throw new UncheckedIOException(unmade);
        }
    }
}
