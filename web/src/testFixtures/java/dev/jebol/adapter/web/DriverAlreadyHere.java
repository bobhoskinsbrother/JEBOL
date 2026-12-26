package dev.jebol.adapter.web;

import org.openqa.selenium.manager.SeleniumManager;
import org.openqa.selenium.manager.SeleniumManagerOutput.Result;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

record DriverAlreadyHere(File driver, String browser) {

    static Optional<DriverAlreadyHere> find(String browserName, Optional<String> browserNamedByMachine) {
        Result found = askSelenium("--offline", browserName, browserNamedByMachine);
        if (isMissing(found.getDriverPath()) || isMissing(found.getBrowserPath())) {
            return Optional.empty();
        }
        return Optional.of(new DriverAlreadyHere(new File(found.getDriverPath()), found.getBrowserPath()));
    }

    static void fetchIfMissing(String browserName, Optional<String> browserNamedByMachine) {
        if (find(browserName, browserNamedByMachine).isEmpty()) {
            askSelenium("--avoid-browser-download", browserName, browserNamedByMachine);
        }
    }

    private static Result askSelenium(String manner, String browserName, Optional<String> browserNamedByMachine) {
        List<String> asked = new ArrayList<>(List.of(manner, "--browser", browserName));
        browserNamedByMachine.ifPresent(path -> asked.addAll(List.of("--browser-path", path)));
        return SeleniumManager.getInstance().getBinaryPaths(asked);
    }

    private static boolean isMissing(String path) {
        return path == null || path.isBlank();
    }
}
