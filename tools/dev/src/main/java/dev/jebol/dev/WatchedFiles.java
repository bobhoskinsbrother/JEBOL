package dev.jebol.dev;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_DELETE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY;

final class WatchedFiles implements AutoCloseable {

    private static final String NOT_THERE = "";
    private static final Duration PAUSE_AFTER_A_SAVE = Duration.ofMillis(50);
    private static final Duration BETWEEN_LOOKS = Duration.ofSeconds(1);

    private final ServedFolder served;
    private final FolderRegistration registration;
    private final WatchService folders;
    private final Object reporting = new Object();
    private volatile boolean isFolderUnwatched;
    private final Map<Path, String> checksums = new LinkedHashMap<>();
    private final Set<Path> writtenByApp = new HashSet<>();
    private Optional<Set<Path>> listed = Optional.empty();
    private volatile Consumer<List<String>> reportChanges = names -> {
    };

    WatchedFiles(ServedFolder served) throws IOException {
        this(served, (folder, changes) -> folder.register(changes, ENTRY_CREATE, ENTRY_MODIFY, ENTRY_DELETE));
    }

    WatchedFiles(ServedFolder served, FolderRegistration registration) throws IOException {
        this.served = served;
        this.registration = registration;
        this.folders = served.folder().getFileSystem().newWatchService();
        Thread watching = new Thread(this::watch, "watched-files");
        watching.setDaemon(true);
        watching.start();
    }

    void reportTo(Consumer<List<String>> report) {
        reportChanges = report;
    }

    synchronized void beginRun() {
        checksums.clear();
        writtenByApp.clear();
    }

    synchronized Optional<byte[]> read(Path file) throws IOException {
        watchFoldersAbove(file);
        if (!served.isServed(file)) {
            remember(file, NOT_THERE);
            return Optional.empty();
        }
        byte[] contents = Files.readAllBytes(file);
        remember(file, checksum(contents));
        return Optional.of(contents);
    }

    synchronized Set<String> listGiven() throws IOException {
        SortedMap<String, Path> files = served.listGiven(this::watchFolder);
        listed = Optional.of(new HashSet<>(files.values()));
        return files.keySet();
    }

    synchronized SortedMap<String, String> checksumGiven() throws IOException {
        SortedMap<String, String> found = new TreeMap<>();
        for (String name : listGiven()) {
            readGiven(name).ifPresent(contents -> found.put(name, checksum(contents)));
        }
        return found;
    }

    Optional<byte[]> readGiven(String name) throws IOException {
        Optional<Path> file = served.locateGiven(name);
        return file.isPresent() ? read(file.get()) : Optional.empty();
    }

    synchronized void wasRead(Path hostPath, byte[] contents) {
        served.findInFolder(hostPath).filter(served::isServed).ifPresent(file -> {
            watchFoldersAbove(file);
            remember(file, checksum(contents));
        });
    }

    synchronized void willChange(Path hostPath) {
        served.findInFolder(hostPath).ifPresent(file -> {
            writtenByApp.add(file);
            checksums.remove(file);
        });
    }

    @Override
    public void close() throws IOException {
        folders.close();
    }

    private void remember(Path file, String checksum) {
        if (!writtenByApp.contains(file) && !served.isOfAppsTests(file)) {
            checksums.putIfAbsent(file, checksum);
        }
    }

    private void watch() {
        try {
            while (true) {
                waitUntilDisturbed();
                waitUntilWritingPauses();
                lookNow();
            }
        } catch (InterruptedException | ClosedWatchServiceException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    void lookNow() {
        synchronized (reporting) {
            List<String> changed = findChanged();
            if (!changed.isEmpty()) {
                reportChanges.accept(changed);
            }
        }
    }

    private void waitUntilDisturbed() throws InterruptedException {
        Optional<WatchKey> disturbed;
        do {
            disturbed = Optional.ofNullable(folders.poll(BETWEEN_LOOKS.toMillis(), TimeUnit.MILLISECONDS));
        } while (disturbed.isEmpty() && !isFolderUnwatched);
        disturbed.ifPresent(WatchedFiles::forgetEvents);
    }

    private void waitUntilWritingPauses() throws InterruptedException {
        WatchKey more = folders.poll(PAUSE_AFTER_A_SAVE.toMillis(), TimeUnit.MILLISECONDS);
        while (more != null) {
            forgetEvents(more);
            more = folders.poll(PAUSE_AFTER_A_SAVE.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    private static void forgetEvents(WatchKey disturbed) {
        disturbed.pollEvents();
        disturbed.reset();
    }

    private synchronized List<String> findChanged() {
        Set<String> changed = new LinkedHashSet<>();
        checksums.replaceAll((file, before) -> {
            watchFoldersAbove(file);
            String now = checksumNow(file).orElse(before);
            if (!now.equals(before)) {
                changed.add(served.name(file));
            }
            return now;
        });
        listed.ifPresent(before -> changed.addAll(findAdded(before)));
        return List.copyOf(changed);
    }

    private List<String> findAdded(Set<Path> before) {
        try {
            return served.listGiven(this::watchFolder).values().stream()
                    .filter(before::add).filter(added -> !served.isOfAppsTests(added)).map(served::name).toList();
        } catch (IOException beingWritten) {
            return List.of();
        }
    }

    private void watchFoldersAbove(Path file) {
        for (Path above = file.getParent(); above != null && above.startsWith(served.folder()); above = above.getParent()) {
            watchFolder(above);
        }
    }

    private void watchFolder(Path folder) {
        if (!Files.isDirectory(folder)) {
            return;
        }
        try {
            registration.register(folder, folders);
        } catch (IOException refused) {
            isFolderUnwatched |= Files.isDirectory(folder);
        }
    }

    private Optional<String> checksumNow(Path file) {
        try {
            return served.isServed(file) ? Optional.of(checksum(Files.readAllBytes(file))) : Optional.empty();
        } catch (IOException beingWritten) {
            return Optional.empty();
        }
    }

    private static String checksum(byte[] contents) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contents));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
