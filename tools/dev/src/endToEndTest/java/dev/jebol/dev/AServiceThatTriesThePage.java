package dev.jebol.dev;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

public final class AServiceThatTriesThePage {

    static final String OUTCOME = "while-registering.txt";
    private static final Duration LONG_ENOUGH_TO_BE_ANSWERED = Duration.ofSeconds(3);

    private AServiceThatTriesThePage() {
    }

    public static void main(String... registration) throws IOException, InterruptedException {
        Path app = Path.of(registration[1]);
        Files.writeString(app.resolveSibling(OUTCOME), tryPage(registration[registration.length - 1]));
    }

    private static String tryPage(String address) throws IOException, InterruptedException {
        try (HttpClient browser = HttpClient.newHttpClient()) {
            return "answered " + browser.send(HttpRequest.newBuilder(URI.create(address))
                    .timeout(LONG_ENOUGH_TO_BE_ANSWERED).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (HttpTimeoutException unanswered) {
            return "held back";
        }
    }

    static Path packInto(Path jar) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, AServiceThatTriesThePage.class.getName());
        String file = AServiceThatTriesThePage.class.getName().replace('.', '/') + ".class";
        try (OutputStream out = Files.newOutputStream(jar); JarOutputStream packed = new JarOutputStream(out, manifest);
             var compiled = AServiceThatTriesThePage.class.getClassLoader().getResourceAsStream(file)) {
            packed.putNextEntry(new JarEntry(file));
            compiled.transferTo(packed);
            packed.closeEntry();
        }
        return jar;
    }
}
