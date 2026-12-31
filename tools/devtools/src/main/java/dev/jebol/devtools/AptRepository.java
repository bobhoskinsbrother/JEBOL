package dev.jebol.devtools;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.zip.GZIPOutputStream;

record AptRepository(Path folder) {

    private static final String INDEX = "Packages";
    private static final String COMPRESSED_INDEX = "Packages.gz";
    private static final String SIGNED_RELEASE = "InRelease";
    private static final DateTimeFormatter RELEASE_DATE =
            DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'UTC'", Locale.ROOT).withZone(ZoneOffset.UTC);

    void writeIndex(String control, Path deb) throws IOException {
        String index = control + """
                Filename: %s
                Size: %d
                SHA256: %s

                """.formatted(deb.getFileName(), Files.size(deb), Checksum.sha256(deb));
        Files.writeString(folder.resolve(INDEX), index);
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(folder.resolve(COMPRESSED_INDEX)))) {
            Files.copy(folder.resolve(INDEX), out);
        }
    }

    void writeSignedRelease(AppDeclaration declaration, Instant now, AptSigning signing, Workshop workshop, Path unsigned)
            throws IOException {
        Files.writeString(unsigned, """
                Origin: %s
                Label: %s
                Date: %s
                SHA256:
                 %s
                 %s
                """.formatted(onOneLine(declaration.publisher()), onOneLine(declaration.title()),
                RELEASE_DATE.format(now), listed(INDEX), listed(COMPRESSED_INDEX)));
        signing.sign(workshop, unsigned, folder.resolve(SIGNED_RELEASE));
    }

    Path writeSources(String command, String address, List<String> publicKey) throws IOException {
        String key = publicKey.stream().map(line -> line.isBlank() ? " ." : " " + line)
                .collect(Collectors.joining("\n"));
        return Files.writeString(folder.resolve(command + ".sources"), """
                Types: deb
                URIs: %s
                Suites: /
                Signed-By:
                %s
                """.formatted(address, key));
    }

    private String listed(String name) throws IOException {
        Path file = folder.resolve(name);
        return Checksum.sha256(file) + " " + Files.size(file) + " " + name;
    }

    static String onOneLine(String text) {
        return text.replaceAll("\\s+", " ").strip();
    }
}
