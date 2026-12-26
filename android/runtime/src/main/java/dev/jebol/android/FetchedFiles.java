package dev.jebol.android;

import android.content.Context;

import dev.jebol.domain.host.FilePort;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class FetchedFiles {

    private static final String SERVERS_LIST = "jebol-dev/files";
    private static final String LIST = "list";
    private static final Pattern LISTED = Pattern.compile("([0-9a-f]{64}) (\\S+)");
    private static final String HEX = "0123456789abcdef";

    private final Path folder;
    private final SortedMap<String, String> checksums;

    private FetchedFiles(Path folder, SortedMap<String, String> checksums) {
        this.folder = folder;
        this.checksums = Collections.unmodifiableSortedMap(checksums);
    }

    public static Path folder(Context context) {
        return context.getCodeCacheDir().toPath().resolve("dev-server");
    }

    public static Optional<FetchedFiles> fetch(int port, Path folder) {
        DevServerConnection server = new DevServerConnection(port);
        try {
            Optional<byte[]> list = server.read(SERVERS_LIST);
            if (list.isEmpty()) {
                return Optional.empty();
            }
            Files.createDirectories(folder);
            SortedMap<String, String> held = new TreeMap<>();
            for (Map.Entry<String, String> listed : parse(list.get()).entrySet()) {
                if (Files.exists(folder.resolve(listed.getValue()))) {
                    held.put(listed.getKey(), listed.getValue());
                    continue;
                }
                Optional<byte[]> contents = server.read(encode(listed.getKey()));
                if (contents.isPresent()) {
                    held.put(listed.getKey(), keep(contents.get(), folder));
                }
            }
            replace(folder.resolve(LIST), write(held));
            deleteUnlisted(folder, held.values());
            return Optional.of(new FetchedFiles(folder, held));
        } catch (IOException noDevServer) {
            return Optional.empty();
        }
    }

    static Optional<FetchedFiles> lastFetched(Context context) {
        return DebugBuild.isRunning(context) ? lastFetched(folder(context)) : Optional.empty();
    }

    public static Optional<FetchedFiles> lastFetched(Path folder) {
        try {
            return Optional.of(new FetchedFiles(folder, parse(Files.readAllBytes(folder.resolve(LIST)))));
        } catch (IOException nothingFetched) {
            return Optional.empty();
        }
    }

    public static void forget(Path folder) {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> held = Files.list(folder)) {
            for (Path file : held.collect(Collectors.toList())) {
                Files.delete(file);
            }
            Files.delete(folder);
        } catch (IOException undeleted) {
            throw new UncheckedIOException(undeleted);
        }
    }

    public List<String> names() {
        return List.copyOf(checksums.keySet());
    }

    public byte[] read(String name) {
        try {
            return Files.readAllBytes(folder.resolve(checksums.get(name)));
        } catch (IOException sinceDeleted) {
            throw new FilePort.Denied("cannot-open", "cannot read " + name, name);
        }
    }

    private static void deleteUnlisted(Path folder, Collection<String> listed) throws IOException {
        try (Stream<Path> held = Files.list(folder)) {
            for (Path file : held.collect(Collectors.toList())) {
                String name = file.getFileName().toString();
                if (!name.equals(LIST) && !listed.contains(name)) {
                    Files.delete(file);
                }
            }
        }
    }

    private static SortedMap<String, String> parse(byte[] list) throws IOException {
        SortedMap<String, String> named = new TreeMap<>();
        for (String line : new String(list, StandardCharsets.UTF_8).split("\n")) {
            Matcher listed = LISTED.matcher(line);
            if (!listed.matches()) {
                throw new IOException("not a dev server's list: " + line);
            }
            named.put(decode(listed.group(2)), listed.group(1));
        }
        return named;
    }

    private static byte[] write(SortedMap<String, String> checksums) {
        StringBuilder list = new StringBuilder();
        checksums.forEach((name, checksum) ->
                list.append(checksum).append(' ').append(encode(name)).append('\n'));
        return list.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String keep(byte[] contents, Path folder) throws IOException {
        String checksum = checksum(contents);
        replace(folder.resolve(checksum), contents);
        return checksum;
    }

    private static void replace(Path file, byte[] contents) throws IOException {
        Path partial = Files.createTempFile(file.getParent(), "partial", "");
        Files.write(partial, contents);
        Files.move(partial, file, StandardCopyOption.ATOMIC_MOVE);
    }

    private static String decode(String address) throws IOException {
        try {
            return URI.create("/" + address).getPath().substring(1);
        } catch (IllegalArgumentException malformed) {
            throw new IOException("not a file's address: " + address, malformed);
        }
    }

    private static String encode(String name) {
        try {
            return new URI(null, null, "/" + name, null).toASCIIString().substring(1);
        } catch (URISyntaxException impossible) {
            throw new IllegalArgumentException(impossible);
        }
    }

    private static String checksum(byte[] contents) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte each : MessageDigest.getInstance("SHA-256").digest(contents)) {
                hex.append(HEX.charAt(each >> 4 & 15)).append(HEX.charAt(each & 15));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
