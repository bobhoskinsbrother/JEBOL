package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

record JebolContents(AppDeclaration declaration, Path command) implements CommandContents {

    private static final String LAUNCHER = "dev.jebol.devtools.JebolCommandLauncher";

    @Override
    public Launched launched() {
        return new Launched(LAUNCHER, List.of("--enable-native-access=ALL-UNNAMED"),
                List.of(PackageMac.MAC_GESTURES_EXPORTED, "-Xdock:name=" + declaration.title()), List.of());
    }

    @Override
    public String packagesNeededFromApt() {
        return "openjdk-" + JavaRequired.VERSION + "-jdk, fakeroot";
    }

    @Override
    public long changedAt() throws IOException {
        return Files.getLastModifiedTime(declaration.directory().resolve(AppReb.FILE)).toMillis() / 1000;
    }

    @Override
    public void copyInto(Path folder, Platform platform) {
        try (Stream<Path> walked = Files.walk(command)) {
            for (Path each : walked.filter(Files::isRegularFile).toList()) {
                Path target = folder.resolve(command.relativize(each).toString());
                Files.createDirectories(target.getParent());
                Files.copy(each, target);
            }
        } catch (IOException uncopied) {
            throw new UncheckedIOException(uncopied);
        }
    }

    @Override
    public List<Path> addToLinuxDesktop(Path root, String installed) {
        return List.of();
    }
}
