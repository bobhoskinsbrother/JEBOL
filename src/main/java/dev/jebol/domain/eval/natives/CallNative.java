package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.LocalFileConvention;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.eval.security.PolicyClass;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.GetPathValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.GetWordValue;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class CallNative extends HostNative {

    private final LocalFileConvention convention;

    public CallNative(GrantedServices granted, LocalFileConvention convention) {
        super(granted);
        this.convention = convention;
    }

    @Override
    public String nativeName() {
        return "call";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        Set<Datatype> redirection = Set.of(StringValue.TYPE, BinaryValue.TYPE, FileValue.TYPE, NoneValue.TYPE);
        return List.of(
                Parameter.of("command", TypesetValue.ANY_STRING.membersAnd(BlockValue.TYPE)),
                Parameter.belongTo("input", "in", redirection),
                Parameter.belongTo("output", "out", redirection),
                Parameter.belongTo("error", "err", redirection));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("wait", "console", "shell", "info", "input", "output", "error");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.PROCESSES);
            evaluator.policies().require(PolicyClass.CALL, PolicyAccess.EXECUTE, Optional.of(arguments.get(0)));
            ProgramCalling calling = new ProgramCalling(
                    readCommandWordsFrom(arguments.get(0), evaluator, context), refinements,
                    refinementArgument("input", 0, arguments, refinements),
                    refinementArgument("output", 0, arguments, refinements),
                    refinementArgument("error", 0, arguments, refinements));
            return runThroughFileSystem(() -> calling.answerThrough(evaluator.ports().processes(), evaluator));
        };
    }

    private List<String> readCommandWordsFrom(Value command, Evaluator evaluator, Context context) {
        List<Value> items = command instanceof BlockValue block ? block.remaining() : List.of(command);
        if (items.isEmpty()) {
            throw Raised.of(EvaluationFailure.TOO_SHORT);
        }
        List<Value> resolved = items.stream()
                .map(item -> resolveCommandItem(item, evaluator, context))
                .collect(Lists.snapshot());
        if (resolved.size() == 1 && resolved.get(0) instanceof FileValue program) {
            return List.of(writeLoneProgram(program));
        }
        return resolved.stream().map(this::commandWord).collect(Lists.snapshot());
    }

    private Value resolveCommandItem(Value item, Evaluator evaluator, Context context) {
        return switch (item) {
            case GetWordValue word -> word.findBoundSlot().value();
            case GetPathValue path -> evaluator.evaluateOrRaise(BlockValue.of(List.of(path)), context);
            default -> item;
        };
    }

    private String writeLoneProgram(FileValue program) {
        String local = convention.writeLocalPath(program.text());
        boolean wouldBeSplit = convention == LocalFileConvention.WINDOWS && local.indexOf(' ') >= 0;
        return wouldBeSplit ? '"' + local + '"' : local;
    }

    private String commandWord(Value resolved) {
        return switch (resolved) {
            case FileValue file -> convention.writeLocalPath(file.text());
            case AnyStringValue text -> text.text();
            case WordValue word -> word.spelling();
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, resolved);
        };
    }
}
