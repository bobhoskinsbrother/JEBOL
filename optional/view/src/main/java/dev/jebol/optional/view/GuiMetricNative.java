package dev.jebol.optional.view;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.ScreenMetric;
import dev.jebol.domain.host.ScreenPort;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.WindowArrangement;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class GuiMetricNative extends ScreenNative {

    private static final int FIRST_DISPLAY = 0;
    private static final String NO_SERVICE = "no-service";

    public GuiMetricNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "gui-metric";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("keyword", Set.of(WordValue.TYPE)),
                Parameter.belongTo("set", "val", TypesetValue.ANY_TYPE.members()),
                Parameter.belongTo("display", "idx", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("set", "display");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WINDOWS);
            Optional<Value> setTo = refinementArgument("set", 0, arguments, refinements);
            Optional<WindowArrangement> arrangement = findArrangementNamedBy(arguments.get(0));
            if (setTo.isPresent() && arrangement.isPresent()) {
                return arrange(evaluator.ports().screen(), setTo.get(), arrangement.get());
            }
            ScreenMetric metric = readMetricNamedBy(arguments.get(0));
            int display = displayAskedFor(arguments, refinements);
            return measure(evaluator.ports().screen(), metric, display);
        };
    }

    private static Optional<WindowArrangement> findArrangementNamedBy(Value asked) {
        return asked instanceof WordValue word
                ? WindowArrangement.findArrangementNamed(word.canonical())
                : Optional.empty();
    }

    private Value arrange(ScreenPort screen, Value window, WindowArrangement arrangement) {
        if (!screen.hasDisplay()) {
            throw refuseForHost(NO_SERVICE, "there is no display to arrange a window on");
        }
        if (!(window instanceof GobValue gob) || !screen.isShowingWindow(gob)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, window);
        }
        runThroughScreen(() -> screen.arrangeWindow(gob, arrangement));
        return window;
    }

    private ScreenMetric readMetricNamedBy(Value asked) {
        if (!(asked instanceof WordValue word)) {
            throw argumentRefusal(asked, "keyword");
        }
        return ScreenMetric.findMetricNamed(word.canonical()).orElseThrow(() ->
                Raised.of(EvaluationFailure.COMMAND_FAIL, NoneValue.none()));
    }

    private int displayAskedFor(List<Value> arguments, Set<String> refinements) {
        return refinementArgument("display", 0, arguments, refinements)
                .map(this::displayNumberedBy)
                .orElse(FIRST_DISPLAY);
    }

    private int displayNumberedBy(Value written) {
        if (!(written instanceof IntegerValue(long magnitude))) {
            throw argumentRefusal(written, "idx");
        }
        return (int) magnitude;
    }

    private Value measure(ScreenPort screen, ScreenMetric metric, int display) {
        if (metric.isCount()) {
            return IntegerValue.of(screen.displayCount());
        }
        if (!screen.hasDisplay()) {
            return PairValue.of(0, 0);
        }
        if (!servesDisplay(screen, display)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, IntegerValue.of(display));
        }
        return screen.measure(metric, display);
    }

    private boolean servesDisplay(ScreenPort screen, int display) {
        return display >= 0 && display < screen.displayCount();
    }
}
