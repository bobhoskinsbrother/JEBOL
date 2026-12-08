package org.jebol.devtools;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_MAC, because = "the presser is a launchd job in the Mac's signed-in session")
class AnUnpressedBannerWatchStopsItsPresserEndToEndTest {

    private static final long SECONDS_TO_EXIT = 30;

    @Test
    @DisplayName("a banner watch closed before its press, as when a test fails first, leaves no presser waiting")
    void closingStopsThePresser() throws Exception {
        String body = "Never shown " + UUID.randomUUID();
        List<ProcessHandle> pressers;
        try (DesktopBanners banners = new MacBanners()) {
            banners.watchFor(body);
            pressers = processesNaming(body);
            assertThat(pressers).isNotEmpty();
        }
        awaitExit(pressers);
        assertThat(processesNaming(body)).isEmpty();
    }

    @Test
    @DisplayName("a presser whose folder is deleted, as by the next run after a killed one, quits by itself")
    void deletingItsFolderStopsThePresser() throws Exception {
        String body = "Deleted " + UUID.randomUUID();
        try (DesktopBanners banners = new MacBanners()) {
            banners.watchFor(body);
            List<ProcessHandle> pressers = processesNaming(body);

            deleteRecursively(workFolderOf(pressers));

            awaitExit(pressers);
        }
    }

    private static void awaitExit(List<ProcessHandle> pressers) throws Exception {
        for (ProcessHandle presser : pressers) {
            presser.onExit().get(SECONDS_TO_EXIT, TimeUnit.SECONDS);
        }
    }

    private static Path workFolderOf(List<ProcessHandle> pressers) {
        return pressers.stream()
                .flatMap(process -> process.info().arguments().stream().flatMap(Arrays::stream))
                .filter(argument -> argument.startsWith("/") && argument.contains("jebol-press"))
                .map(Path::of)
                .findFirst()
                .orElseThrow();
    }

    private static void deleteRecursively(Path folder) throws IOException {
        try (Stream<Path> walked = Files.walk(folder)) {
            for (Path each : walked.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(each);
            }
        }
    }

    private static List<ProcessHandle> processesNaming(String body) {
        return ProcessHandle.allProcesses()
                .filter(process -> process.info().commandLine().orElse("").contains(body))
                .toList();
    }
}
