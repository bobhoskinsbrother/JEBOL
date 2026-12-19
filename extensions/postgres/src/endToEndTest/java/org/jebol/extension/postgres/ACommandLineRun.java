package org.jebol.extension.postgres;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

record ACommandLineRun(int exit, List<String> out, String errors) {

    private static final String SHIPPED_JAR = System.getProperty("jebol.shippedJar");

    private static final String EXTENSION_JAR = System.getProperty("jebol.extensionJar");

    private static final String JAVA = ProcessHandle.current().info().command().orElse("java");

    private static final long PATIENCE_SECONDS = 120;

    static Launch in(Path directory) {
        return new Launch(directory, SHIPPED_JAR, List.of(), Map.of());
    }

    record Launch(Path directory, String classPath, List<String> javaOptions, Map<String, String> environment) {

        Launch withExtension() {
            return new Launch(directory, SHIPPED_JAR + File.pathSeparator + EXTENSION_JAR, javaOptions, environment);
        }

        Launch withJavaOptions(String... options) {
            return new Launch(directory, classPath, List.of(options), environment);
        }

        Launch withEnvironment(Map<String, String> variables) {
            return new Launch(directory, classPath, javaOptions, variables);
        }

        ACommandLineRun script(String source) throws IOException, InterruptedException {
            Files.writeString(directory.resolve("script.r3"), source);
            Path out = directory.resolve("out.txt");
            Path errors = directory.resolve("errors.txt");
            List<String> command = new ArrayList<>(List.of(JAVA, "--enable-native-access=ALL-UNNAMED",
                    "-Djava.awt.headless=true"));
            command.addAll(javaOptions);
            command.addAll(List.of("-cp", classPath, "org.jebol.adapter.cli.JebolLauncher", "-qs", "script.r3"));
            ProcessBuilder launching = new ProcessBuilder(command)
                    .directory(directory.toFile())
                    .redirectOutput(out.toFile())
                    .redirectError(errors.toFile());
            launching.environment().putAll(environment);
            Process process = launching.start();
            assertThat(process.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)).as("the command line finished").isTrue();
            return new ACommandLineRun(process.exitValue(),
                    Files.readString(out, StandardCharsets.UTF_8).replace("\r\n", "\n").lines().toList(),
                    Files.readString(errors, StandardCharsets.UTF_8));
        }
    }
}
