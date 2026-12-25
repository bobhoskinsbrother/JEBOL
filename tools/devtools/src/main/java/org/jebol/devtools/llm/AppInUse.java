package org.jebol.devtools.llm;

import org.jebol.devtools.llm.AppInHand.Wait;
import org.jebol.devtools.llm.AppTester.Asked;
import org.jebol.devtools.llm.AppUser.Doing;
import org.jebol.devtools.llm.AppUser.How;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class AppInUse implements AutoCloseable {

    private static final String BETWEEN_STEPS = "\n";
    private static final Duration LONGEST_SETTLING = Duration.ofSeconds(10);

    private final AppInHand app;
    private final AppTester tester;
    private List<String> stepsDone = List.of();
    private int runOfSteps;

    AppInUse(AppInHand app, AppTester tester) {
        this.app = app;
        this.tester = tester;
    }

    AppInHand app() {
        return app;
    }

    ToolAnswer see(Optional<Integer> window, boolean wantsPicture) {
        List<String> parts = new ArrayList<>(app.catchUp(new Wait(Optional.empty(), LONGEST_SETTLING)));
        app.requireCodeOrDescribe(parts);
        return app.whileHeld(user -> {
            parts.add(user.describeWindows());
            return ToolAnswer.shown(String.join("\n\n", parts), wantsPicture ? user.paintWindow(window) : "");
        });
    }

    String use(Optional<String> steps, Duration longest) {
        List<String> problems = app.catchUp(new Wait(Optional.empty(), LONGEST_SETTLING));
        app.requireGoingOnOrDescribe(problems);
        forgetStepsOfEarlierRunsUnlessRepeating(steps.isEmpty());
        String asked = steps.orElseGet(() -> String.join(BETWEEN_STEPS, stepsDone));
        List<String> names = app.whileHeld(user -> user.takeSteps(asked));
        Doing doing = app.stoppingOnlyAtUncaughtErrors(() -> app.user().followUntilDone(names, longest));
        return switch (doing.how()) {
            case DONE -> describeDone(doing.outcomes().getFirst(), asked, steps, problems);
            case APP_STOPPED -> "The app stopped before the steps were done. They go on when it does.\n\n"
                    + app.describe(problems);
            case APP_ENDED -> "The app ended as the steps were done.\n\n" + app.describe(problems);
            case OUT_OF_TIME -> throw new ToolFailed("The steps are not done after " + AppInHand.describe(longest)
                    + ". They go on: check_app says how the app is.");
        };
    }

    private void forgetStepsOfEarlierRunsUnlessRepeating(boolean isRepeating) {
        if (!isRepeating) {
            stepsDone = runOfSteps == app.run() ? stepsDone : List.of();
        } else if (stepsDone.isEmpty()) {
            throw new ToolFailed("no steps have been done yet, so there are none to do again: give steps");
        } else if (runOfSteps == app.run()) {
            throw new ToolFailed("the steps were done in this run already. They are done again after a save, "
                    + "or when they are given");
        }
    }

    private String describeDone(TestOutcome outcome, String asked, Optional<String> given, List<String> problems) {
        String windows = app.isGoingOn() ? "\n\n" + app.whileHeld(AppUser::describeWindows).stripTrailing() : "";
        if (!outcome.hasPassed()) {
            throw new ToolFailed(new StepLines(asked).findStep(outcome.step())
                    .map(line -> "The steps ended at " + line.describe() + "\n").orElse("") + outcome.why() + "\n\n"
                    + app.describe(problems) + windows);
        }
        stepsDone = given.isEmpty() ? stepsDone : addStep(asked);
        runOfSteps = app.run();
        return "Done in " + outcome.describeTime() + ".\n\n" + app.describe(problems) + windows;
    }

    private List<String> addStep(String asked) {
        List<String> all = new ArrayList<>(stepsDone);
        all.add(asked);
        return all;
    }

    TestReport test(Asked asked) {
        app.catchUp(new Wait(Optional.empty(), Duration.ZERO)).stream().findFirst().ifPresent(problem -> {
            throw new ToolFailed(problem);
        });
        return app.stoppingOnlyAtUncaughtErrors(() -> tester.test(app, asked));
    }

    @Override
    public void close() {
        app.close();
    }
}
