package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class RequestFileNative extends WindowNative {

    public RequestFileNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "request-file";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.belongTo("file", "name", Set.of(FileValue.TYPE)),
                Parameter.belongTo("title", "text", Set.of(StringValue.TYPE)),
                Parameter.belongTo("filter", "list", Set.of(BlockValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("save", "multi", "file", "title", "filter");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WINDOWS);
            List<String> filters = filterPairsIn(arguments, refinements);
            return waitForOperator(evaluator, () -> {
                List<String> chosen = evaluator.ports().windows().chooseFiles(
                        refinements.contains("save"),
                        refinements.contains("multi"),
                        textGivenFor("file", arguments, refinements),
                        textGivenFor("title", arguments, refinements),
                        filters);
                if (chosen.isEmpty()) {
                    return NoneValue.none();
                }
                if (refinements.contains("multi")) {
                    return BlockValue.of(chosen.stream()
                            .<Value>map(FileValue::of).collect(Lists.snapshot()));
                }
                return FileValue.of(Lists.first(chosen));
            });
        };
    }

    private List<String> filterPairsIn(List<Value> arguments, Set<String> refinements) {
        return refinementArgument("filter", 0, arguments, refinements)
                .map(listed -> ((AnyBlockValue) listed).remaining())
                .map(this::pairUp)
                .orElse(List.of());
    }

    private List<String> pairUp(List<Value> items) {
        if (items.size() % 2 != 0) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, BlockValue.of(items));
        }
        return items.stream().map(Molder::form).collect(Lists.snapshot());
    }
}
