package dev.jebol.devtools;

import dev.jebol.application.PackagedApp;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class AppFiles {

    public static final String LIST = "app.json";

    private final Path target;
    private final Set<String> namesOfThePackagesOwn;
    private final Optional<Path> signingKey;
    private final Set<String> carried = new TreeSet<>();
    private final Set<String> leftOut = new TreeSet<>();

    private AppFiles(Path target, Set<String> namesOfThePackagesOwn, Optional<Path> signingKey) {
        this.target = target;
        this.namesOfThePackagesOwn = namesOfThePackagesOwn;
        this.signingKey = signingKey;
    }

    public static AppFiles copy(AppDeclaration declaration, Platform platform, Path target,
                                Set<String> namesOfThePackagesOwn) {
        Path app = declaration.directory();
        AppFiles files = new AppFiles(target, namesOfThePackagesOwn, SigningKey.findStoreFile(app, System.getenv()));
        files.copyEach(app, PackagedApp::carries);
        Path overlay = Projects.folderFor(app, platform).resolve(Projects.OVERLAY_FOLDER);
        if (Files.isDirectory(overlay)) {
            files.copyEach(overlay, name -> true);
        }
        return files;
    }

    public List<String> names() {
        return List.copyOf(carried);
    }

    public Optional<String> describeLeftOut() {
        return leftOut.isEmpty() ? Optional.empty() : Optional.of("left out " + String.join(" and ", leftOut)
                + ": the package has files of its own by those names");
    }

    private void copyEach(Path folder, Predicate<String> isWanted) {
        try (Stream<Path> top = Files.list(folder)) {
            for (Path entry : top.toList()) {
                String name = entry.getFileName().toString();
                if (isWanted.test(name)) {
                    copyTree(entry, target.resolve(name));
                }
            }
        } catch (IOException unlisted) {
            throw new UncheckedIOException(unlisted);
        }
    }

    private void copyTree(Path source, Path destination) throws IOException {
        try (Stream<Path> walked = Files.walk(source)) {
            for (Path each : walked.toList()) {
                Path landing = destination.resolve(source.relativize(each).toString());
                if (Files.isDirectory(each)) {
                    Files.createDirectories(landing);
                } else if (!isSecret(each)) {
                    copyFile(each, landing);
                }
            }
        }
    }

    private void copyFile(Path source, Path landing) throws IOException {
        String name = target.relativize(landing).toString().replace('\\', '/');
        if (namesOfThePackagesOwn.contains(name)) {
            leftOut.add(name);
            return;
        }
        Files.createDirectories(landing.getParent());
        Files.copy(source, landing, StandardCopyOption.REPLACE_EXISTING);
        carried.add(name);
    }

    private boolean isSecret(Path file) {
        return PackagedApp.isSecret(file.getFileName().toString())
                || signingKey.filter(key -> key.toAbsolutePath().equals(file.toAbsolutePath().normalize())).isPresent();
    }

    public static Set<String> listIn(Path folder) {
        try (Stream<Path> walked = Files.walk(folder)) {
            return walked.filter(Files::isRegularFile)
                    .map(file -> folder.relativize(file).toString().replace('\\', '/'))
                    .collect(Collectors.toCollection(TreeSet::new));
        } catch (IOException unlisted) {
            throw new UncheckedIOException(unlisted);
        }
    }

    static Path writeText(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }

    public static void deleteRecursively(Path target) {
        if (!Files.exists(target)) {
            return;
        }
        try (Stream<Path> walked = Files.walk(target)) {
            for (Path each : walked.sorted(Comparator.reverseOrder()).toList()) {
                deleteEvenIfReadOnly(each);
            }
        } catch (IOException undeleted) {
            throw new UncheckedIOException(undeleted);
        }
    }

    private static void deleteEvenIfReadOnly(Path file) throws IOException {
        try {
            Files.delete(file);
        } catch (AccessDeniedException refused) {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || !file.toFile().setWritable(true)) {
                throw refused;
            }
            Files.delete(file);
        }
    }

    public void writeList(AppDeclaration declaration) {
        try {
            Files.createDirectories(target);
            Files.writeString(target.resolve(LIST), Json.appJson(names(), declaration.declaredColour().map(Colour::tuple),
                    declaration.look().word(), declaration.requires(), declaration.entry()));
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }
}
