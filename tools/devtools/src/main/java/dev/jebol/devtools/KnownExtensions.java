package dev.jebol.devtools;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public final class KnownExtensions {

    private static final String LISTING = "known-extensions.txt";

    private KnownExtensions() {
    }

    public static Set<String> names() {
        return readListing().keySet();
    }

    public static Optional<String> describe(String name) {
        return names().contains(name)
                ? Optional.of(name + " is an extension of JEBOL, for " + listPlatforms(name)
                        + ". A script uses it with import '" + name + ", and app.reb lists it in requires: [" + name
                        + "] for the app's packages. Where it is missing, import names the jar to add."
                        + " Its page of the manual is jebol://manual/extensions/" + name + ".")
                : Optional.empty();
    }

    static boolean isAvailable(String extension, Platform platform) {
        return readListing().getOrDefault(extension, Set.of()).contains(platform);
    }

    static List<String> explainMissing(List<String> required, Platform platform) {
        return required.stream()
                .filter(extension -> !isAvailable(extension, platform))
                .map(extension -> "requires: " + extension + " is not available on " + platform.named()
                        + ", only on " + listPlatforms(extension))
                .toList();
    }

    private static String listPlatforms(String extension) {
        Set<Platform> available = readListing().getOrDefault(extension, Set.of());
        List<String> named = Arrays.stream(Platform.values()).filter(available::contains).map(Platform::named).toList();
        int last = named.size() - 1;
        return String.join(", ", named.subList(0, last)) + " and " + named.get(last);
    }

    private static Map<String, Set<Platform>> readListing() {
        try (InputStream listing = KnownExtensions.class.getResourceAsStream(LISTING)) {
            if (listing == null) {
                return Map.of();
            }
            return new String(listing.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .map(line -> line.strip().split(" "))
                    .collect(Collectors.toMap(words -> words[0], KnownExtensions::readPlatforms));
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    private static Set<Platform> readPlatforms(String[] words) {
        return Arrays.stream(words).skip(1).map(Platform::inFolder).collect(Collectors.toSet());
    }
}
