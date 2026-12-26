package dev.jebol.adapter.cli;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public record JebolCommandLine(List<String> written) {

    private static final Set<RebolArguments.Flag> RUNS_NO_APP = EnumSet.of(RebolArguments.Flag.HELP,
            RebolArguments.Flag.VERS, RebolArguments.Flag.CGI, RebolArguments.Flag.BOOT);

    public JebolCommandLine {
        written = List.copyOf(written);
    }

    public static List<String> recoverArguments(String[] decoded) {
        return List.of(WindowsCommandLine.recoverArguments(decoded));
    }

    public Optional<String> script() {
        return read().script();
    }

    public boolean runsAnApp() {
        RebolArguments asked = read();
        return asked.script().isPresent() && asked.flags().stream().noneMatch(RUNS_NO_APP::contains);
    }

    RebolArguments read() {
        return new RebolArguments(List.of(
                Repl.argumentsWithoutJebolOnlySwitches(new ChosenScreen(arguments()).withoutSwitch())));
    }

    String[] arguments() {
        return written.toArray(String[]::new);
    }
}
