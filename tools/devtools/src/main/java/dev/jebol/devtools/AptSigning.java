package dev.jebol.devtools;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

record AptSigning(String key) {

    static final String FILE = "apt-signing.properties";
    static final String KEY_VARIABLE = "JEBOL_APT_KEY";

    private static final String GPG = "gpg";

    static AptSigning require(Workshop workshop, AppDeclaration declaration, Map<String, String> environment) {
        String key = given(environment.get(KEY_VARIABLE)).or(() -> readKey(workshop.app().resolve(FILE)))
                .orElseThrow(() -> new PackagingRefused("""
                        a package for APT is signed with a key of yours, and none is named, so nothing was made.
                        Name it in %s as key=%s, or in %s. To make one:
                          gpg --quick-generate-key "%s" ed25519 sign never"""
                        .formatted(FILE, declaration.contact(), KEY_VARIABLE, maintainer(declaration))));
        AptSigning signing = new AptSigning(key);
        signing.requireSecretKey(workshop);
        return signing;
    }

    static String maintainer(AppDeclaration declaration) {
        return declaration.publisher().replaceAll("[\\s<>]+", " ").strip() + " <" + declaration.contact() + ">";
    }

    private void requireSecretKey(Workshop workshop) {
        try {
            workshop.run(List.of(GPG, "--batch", "--list-secret-keys", "--", key), workshop.app(), Map.of(),
                    "gpg has no secret key for " + key + ", so nothing was made");
        } catch (UncheckedIOException noProgram) {
            throw new PackagingRefused("a package for APT is signed with gpg, which is not on this machine, so nothing was made");
        }
    }

    void sign(Workshop workshop, Path release, Path signed) {
        workshop.run(List.of(GPG, "--batch", "--yes", "--local-user", key, "--output", signed.toString(),
                "--clear-sign", release.toString()), workshop.app(), Map.of(), "gpg could not sign the repository");
    }

    void exportPublicKey(Workshop workshop, Path target) {
        workshop.run(List.of(GPG, "--batch", "--yes", "--armor", "--output", target.toString(), "--export", "--", key),
                workshop.app(), Map.of(), "gpg could not write the public key");
    }

    private static Optional<String> readKey(Path file) {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        Properties written = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            written.load(reader);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        return given(written.getProperty("key"));
    }

    private static Optional<String> given(String value) {
        return Optional.ofNullable(value).map(String::strip).filter(text -> !text.isEmpty());
    }
}
