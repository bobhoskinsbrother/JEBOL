package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class AppRun {

    private static final String DEV_JAR = "jebol-dev.jar";
    private static final String WINDOW = "window";
    private static final String PAGE = "web";

    private final Workshop workshop;
    private final PlaceToRun where;

    public AppRun(Workshop workshop, PlaceToRun where) {
        this.workshop = workshop;
        this.where = where;
    }

    public void runUntilStopped() {
        runUntilStopped(0, null);
    }

    void runUntilStopped(int pagePort, Path announceTo) {
        Platform place = where.choose(workshop.release());
        Path run = workshop.work().resolve("run");
        AppDeclaration declaration = workshop.readDeclarationFor(place);
        Path jars = run.resolve("jars");
        gatherJars(declaration, jars);
        List<String> command = new ArrayList<>(List.of(workshop.findJavaTool("java"), "-Djebol.icon=" + declaration.icon()));
        if (announceTo != null && where.debugPort().isPresent()) {
            command.add("-Djebol.devtools.announce=" + announceTo);
        }
        String screen = where.screen().orElse(WINDOW);
        if (PAGE.equals(screen)) {
            command.addAll(List.of("-Djebol.screen.port=" + pagePort, "-Djebol.screen.ssh=true"));
        }
        command.addAll(List.of("-jar", jars.resolve(DEV_JAR).toString()));
        where.port().ifPresent(port -> command.addAll(List.of("--port", port)));
        where.debugPort().ifPresent(port -> command.addAll(List.of("--debug-port", port)));
        where.device().ifPresent(device -> command.addAll(List.of("--device", device)));
        switch (place) {
            case WEB -> {
                workshop.generate(Platform.WEB);
                Path site = run.resolve("site");
                workshop.warnOfLeftOut(AppSite.make(declaration, site));
                command.addAll(List.of("--site", site.toString()));
            }
            case ANDROID -> command.addAll(List.of("--android",
                    PackageAndroid.debugPackage(workshop, declaration).toString()));
            case IOS -> command.addAll(List.of("--ios", PackageIos.simulatorApp(workshop, declaration).toString()));
            default -> {
                if (where.withEditor()) {
                    command.add("--with-editor");
                }
                command.add("--screen=" + screen);
            }
        }
        command.add(workshop.app().toString());
        int status = workshop.programs().runAttached(command, makeFolder(run.resolve("files")));
        if (status != 0) {
            throw new PackagingRefused("the app ended with status " + status);
        }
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

    private static Path makeFolder(Path folder) {
        try {
            return Files.createDirectories(folder);
        } catch (IOException unmade) {
            throw new UncheckedIOException(unmade);
        }
    }
}
