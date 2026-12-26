package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.ScreenForm;
import dev.jebol.domain.host.ConsolePort;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;

public class RequestPasswordNative extends WindowNative {

    public RequestPasswordNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "request-password";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of();
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            ConsolePort console = evaluator.ports().console();
            if (console.canRead()) {
                return readFromConsole(evaluator, console);
            }
            granted.require(HostService.WINDOWS);
            return waitForOperator(evaluator, () -> askThroughScreenOrPort(evaluator)
                    .<Value>map(StringValue::of)
                    .orElseGet(NoneValue::none));
        };
    }

    private Value readFromConsole(Evaluator evaluator, ConsolePort console) {
        granted.require(HostService.CONSOLE);
        Value answer = runThroughFileSystem(() -> {
            String typed = console.readHiddenLine();
            return typed == null ? NoneValue.none() : StringValue.of(typed);
        });
        evaluator.haltIfRunIsOver();
        return answer;
    }

    private Optional<String> askThroughScreenOrPort(Evaluator evaluator) {
        ScreenForm form = new ScreenForm(evaluator);
        if (form.canBeDrawn() && !evaluator.ports().windows().hasOwnPasswordDialog()) {
            return form.askForPassword();
        }
        return evaluator.ports().windows().askForPassword();
    }
}
