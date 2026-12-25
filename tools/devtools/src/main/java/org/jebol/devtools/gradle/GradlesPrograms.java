package org.jebol.devtools.gradle;

import org.gradle.process.ExecOperations;
import org.jebol.devtools.Programs;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

record GradlesPrograms(ExecOperations exec) implements Programs {

    @Override
    public Outcome run(List<String> command, Path in, Map<String, String> added) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int status = exec.exec(spec -> {
            spec.commandLine(command);
            spec.setWorkingDir(in.toFile());
            spec.environment(added);
            spec.setStandardOutput(output);
            spec.setErrorOutput(output);
            spec.setIgnoreExitValue(true);
        }).getExitValue();
        return new Outcome(status, output.toString(StandardCharsets.UTF_8));
    }

    @Override
    public int runAttached(List<String> command, Path in) {
        return exec.exec(spec -> {
            spec.commandLine(command);
            spec.setWorkingDir(in.toFile());
            spec.setStandardInput(System.in);
            spec.setIgnoreExitValue(true);
        }).getExitValue();
    }
}
