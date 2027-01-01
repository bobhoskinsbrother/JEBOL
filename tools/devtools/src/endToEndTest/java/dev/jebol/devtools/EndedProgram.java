package dev.jebol.devtools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

record EndedProgram(int status, String said) {

    static EndedProgram run(Path folder, Map<String, String> environment, String... command)
            throws IOException, InterruptedException {
        ProcessBuilder starting = new ProcessBuilder(command).directory(folder.toFile()).redirectErrorStream(true);
        starting.environment().put("JAVA_HOME", System.getProperty("java.home"));
        starting.environment().putAll(environment);
        Process running = starting.start();
        running.getOutputStream().close();
        String said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new EndedProgram(running.waitFor(), said);
    }

    EndedProgram requireSuccess() {
        assertThat(status).as(said).isZero();
        return this;
    }
}
