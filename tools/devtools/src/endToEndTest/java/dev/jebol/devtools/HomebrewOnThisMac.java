package dev.jebol.devtools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class HomebrewOnThisMac {

    static final Path HOME = Path.of("/opt/homebrew");
    private static final String TAP = "jebol/under-test";
    private static final Map<String, String> QUIET = Map.of("HOMEBREW_NO_ANALYTICS", "1", "HOMEBREW_NO_ENV_HINTS", "1",
            "HOMEBREW_NO_AUTO_UPDATE", "1", "HOMEBREW_NO_INSTALL_CLEANUP", "1", "HOMEBREW_NO_INSTALLED_DEPENDENTS_CHECK", "1");

    private final Path folder;
    private final String command;
    private final Set<Path> locksItHad;

    HomebrewOnThisMac(Path folder, String command) throws IOException, InterruptedException {
        this.folder = folder;
        this.command = command;
        this.locksItHad = listLocks();
        clearAway();
    }

    private static Set<Path> listLocks() throws IOException {
        try (Stream<Path> locks = Files.list(HOME.resolve("var/homebrew/locks"))) {
            return locks.collect(Collectors.toSet());
        }
    }

    private void removeLocksItDidNotHave() throws IOException {
        for (Path lock : listLocks()) {
            if (!locksItHad.contains(lock)) {
                Files.delete(lock);
            }
        }
    }

    EndedProgram run(String script) throws IOException, InterruptedException {
        return EndedProgram.run(folder, QUIET, "env", "-u", "JAVA_HOME", "PATH=" + HOME.resolve("bin") + ":/usr/bin:/bin",
                "bash", "-c", script);
    }

    String formula() {
        return TAP + "/" + command;
    }

    void tap() throws IOException, InterruptedException {
        run("brew tap-new --no-git " + TAP).requireSuccess();
    }

    void offer(Path made) throws IOException, InterruptedException {
        Path downloads = made.resolve("downloads");
        String formula = Files.readString(made.resolve("tap/Formula/" + command + ".rb"));
        String fromThisMac = formula.replaceFirst("url \"https://[^\"]*/", "url \"" + downloads.toUri());
        Path tapped = Path.of(run("brew --repository " + TAP).requireSuccess().said().strip());
        Files.writeString(tapped.resolve("Formula/" + command + ".rb"), fromThisMac);
    }

    List<String> listWhatItHas() throws IOException, InterruptedException {
        return run("""
                brew list --versions
                brew tap
                find "$(brew --cache)" -iname '*%1$s*' 2>/dev/null
                cd %2$s && find bin etc opt Cellar var/homebrew/locks var/homebrew/linked -maxdepth 1 2>/dev/null
                """.formatted(command, HOME))
                .said().lines().sorted().toList();
    }

    void clearAway() throws IOException, InterruptedException {
        run("""
                brew uninstall --force %1$s
                brew untrust --formula %2$s/%1$s
                brew untap --force %2$s
                find "$(brew --cache)" -iname '*%1$s*' -exec rm -rf {} +
                rm -f %3$s/var/homebrew/locks/%1$s.formula.lock
                """.formatted(command, TAP, HOME));
        removeLocksItDidNotHave();
    }
}
