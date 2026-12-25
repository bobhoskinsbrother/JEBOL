package org.jebol.devtools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public record TheDevtoolsJar(Path jar) {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

    public static TheDevtoolsJar aloneIn(Path folder) throws IOException {
        Files.createDirectories(folder);
        return new TheDevtoolsJar(Files.copy(Path.of(System.getProperty("jebol.devtoolsJar")),
                folder.resolve("jebol-devtools.jar")));
    }

    public List<String> commandFor(String... arguments) {
        List<String> command = new ArrayList<>(List.of(JAVA, "-jar", jar.toString()));
        command.addAll(List.of(arguments));
        return command;
    }

    public String run(Path in, String... arguments) throws IOException, InterruptedException {
        Process started = new ProcessBuilder(commandFor(arguments)).directory(in.toFile()).redirectErrorStream(true).start();
        String said = new String(started.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (started.waitFor() != 0) {
            throw new AssertionError("jebol-devtools.jar " + String.join(" ", arguments) + " said " + said);
        }
        return said;
    }
}
