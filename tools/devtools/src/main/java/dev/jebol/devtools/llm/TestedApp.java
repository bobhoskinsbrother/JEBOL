package dev.jebol.devtools.llm;

import dev.jebol.devtools.llm.AppInHand.Wait;
import dev.jebol.devtools.llm.AppTester.Asked;
import dev.jebol.devtools.llm.AppTester.WhenAppStops;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

public record TestedApp(Path folder, Optional<String> place, Optional<String> device, List<String> ourselves,
                        Consumer<String> say) {

    private static final String ERRORS_NOTHING_CATCHES = "uncaught";
    private static final Duration LONGEST_START = Duration.ofSeconds(10);
    private static final Duration LONGEST_OPENING = Duration.ofMinutes(5);
    private static final Duration LONGEST_TESTS = Duration.ofMinutes(30);

    public static final class Refused extends Exception {

        private static final long serialVersionUID = 1L;

        private Refused(ToolFailed why) {
            super(why.getMessage(), why);
        }
    }

    public boolean test(Optional<String> file, Optional<String> name, Optional<Duration> within, Optional<Path> results)
            throws Refused {
        TimeLimit limit = TimeLimit.startingNow(within.orElse(LONGEST_TESTS));
        try (AppInUse app = begin(limit)) {
            TestReport report = app.test(new Asked(file, name, limit));
            say.accept(report.describe());
            results.ifPresent(wanted -> writeResults(report, wanted));
            return report.hasPassed();
        } catch (ToolFailed failed) {
            throw new Refused(failed);
        }
    }

    private static void writeResults(TestReport report, Path wanted) {
        try {
            Files.writeString(wanted, report.write());
        } catch (IOException unwritten) {
            throw new ToolFailed(wanted + " cannot be written: " + unwritten.getMessage());
        }
    }

    private AppInUse begin(TimeLimit limit) {
        AppInHand app = AppInHand.open(folder, place, device, ourselves);
        try {
            String standing = app.begin(List.of(), ERRORS_NOTHING_CATCHES,
                    new Wait(Optional.empty(), limit.leftAtMost(LONGEST_START)));
            if (app.place().isOpenedByUser()) {
                say.accept(standing);
                app.awaitOpening(limit.leftAtMost(LONGEST_OPENING));
            }
        } catch (ToolFailed notBegun) {
            app.close();
            throw notBegun;
        }
        return new AppInUse(app, new AppTester(folder, WhenAppStops.GO_ON_TO_NEXT_FILE));
    }
}
