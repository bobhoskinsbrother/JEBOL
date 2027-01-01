package dev.jebol.dev;

import dev.jebol.application.PackagedApp;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

final class ServedFolder {

    private static final String SEPARATOR = "/";
    private static final String HIDDEN = ".";

    private final Path folder;
    private final Optional<String> systemsOwn;

    private ServedFolder(Path folder, Optional<String> systemsOwn) {
        this.folder = folder;
        this.systemsOwn = systemsOwn;
    }

    static ServedFolder at(Path folder) throws IOException {
        return new ServedFolder(folder.toRealPath(), Optional.empty());
    }

    static ServedFolder givenTo(String system, Path folder) throws IOException {
        return new ServedFolder(folder.toRealPath(), Optional.of(system + "/files"));
    }

    Path folder() {
        return folder;
    }

    Optional<Path> locate(String pathInUrl) {
        String relative = pathInUrl.startsWith(SEPARATOR) ? pathInUrl.substring(1) : pathInUrl;
        if (relative.isEmpty() || !List.of(relative.split(SEPARATOR, -1)).stream().allMatch(ServedFolder::isServedName)) {
            return Optional.empty();
        }
        try {
            return Optional.of(folder.resolve(relative));
        } catch (InvalidPathException unnameable) {
            return Optional.empty();
        }
    }

    Optional<Path> findInFolder(Path hostPath) {
        try {
            Path real = Files.exists(hostPath)
                    ? hostPath.toRealPath()
                    : hostPath.toAbsolutePath().getParent().toRealPath().resolve(hostPath.getFileName());
            return real.startsWith(folder) ? Optional.of(real) : Optional.empty();
        } catch (IOException nowhere) {
            return Optional.empty();
        }
    }

    boolean isServed(Path located) {
        try {
            Path real = located.toRealPath();
            return Files.isRegularFile(real) && real.startsWith(folder) && isServedInFolder(folder.relativize(real));
        } catch (IOException absent) {
            return false;
        }
    }

    String name(Path located) {
        return nameIn(folder, located);
    }

    Optional<Path> locateGiven(String name) {
        if (isEditorsCopy(name)) {
            return Optional.empty();
        }
        Optional<Path> systemsCopy = systemsOwn.flatMap(own -> locate(own + SEPARATOR + name)).filter(this::isServed);
        return systemsCopy.isPresent() || !isGiven(name) ? systemsCopy : locate(name);
    }

    private static boolean isGiven(String name) {
        return PackagedApp.carries(name) || PackagedApp.isOfTests(name);
    }

    boolean isOfAppsTests(Path located) {
        return PackagedApp.isOfTests(name(located)) && Files.isRegularFile(folder.resolve(PackagedApp.DECLARATION));
    }

    SortedMap<String, Path> listGiven(Consumer<Path> entering) throws IOException {
        SortedMap<String, Path> files = new TreeMap<>();
        collect(folder, ServedFolder::isGiven, entering, files);
        if (systemsOwn.isPresent()) {
            Path systemsCopies = folder.resolve(systemsOwn.get());
            if (Files.isDirectory(systemsCopies.getParent())) {
                entering.accept(systemsCopies.getParent());
            }
            collect(systemsCopies, name -> true, entering, files);
        }
        return files;
    }

    private void collect(Path top, Predicate<String> isWanted, Consumer<Path> entering, Map<String, Path> files)
            throws IOException {
        Files.walkFileTree(top, new SimpleFileVisitor<>() {

            private boolean isListed(Path visited) {
                return isServedName(visited.getFileName().toString()) && isWanted.test(nameIn(top, visited));
            }

            @Override
            public FileVisitResult preVisitDirectory(Path visited, BasicFileAttributes attributes) {
                if (!visited.equals(top) && !isListed(visited)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                entering.accept(visited);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path visited, BasicFileAttributes attributes) {
                String name = nameIn(top, visited);
                if (isListed(visited) && !isEditorsCopy(name) && isServed(visited)) {
                    files.put(name, visited);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path gone, IOException why) {
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path visited, IOException goneMeanwhile) {
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static String nameIn(Path top, Path located) {
        return top.relativize(located).toString().replace('\\', '/');
    }

    private static boolean isEditorsCopy(String name) {
        String file = name.substring(name.lastIndexOf(SEPARATOR) + 1);
        return file.endsWith("~") || (file.startsWith("#") && file.endsWith("#"));
    }

    private static boolean isServedInFolder(Path relative) {
        for (Path segment : relative) {
            if (!isServedName(segment.toString())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isServedName(String name) {
        return !name.isEmpty() && !name.startsWith(HIDDEN) && name.indexOf('\\') < 0 && !PackagedApp.isSecret(name);
    }
}
