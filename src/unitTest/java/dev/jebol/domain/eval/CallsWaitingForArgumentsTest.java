package dev.jebol.domain.eval;

import dev.jebol.domain.eval.natives.DoNative;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.FunctionValue;
import dev.jebol.domain.value.GetWordValue;
import dev.jebol.domain.value.PathValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.SetWordValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CallsWaitingForArgumentsTest {

    private final Context context = Context.root();
    private final Evaluator evaluator = new Evaluator(context, line -> { });

    @Test
    @DisplayName("applying DO/NEXT directly checks the variable even without a pending call")
    void checksTheGrantedParameterOnApply() {
        assertThatThrownBy(() -> evaluator.applyFunction(new DoNative().askFor(Set.of("next")),
                List.of(BlockValue.of(), StringValue.of("position"))))
                .isInstanceOfSatisfying(Raised.class, failure -> {
                    assertThat(failure.error().errorId()).isEqualTo("expect-arg");
                    assertThat(failure.error().secondArgument()).contains(WordValue.of("var"));
                });
    }

    @Test
    @DisplayName("DO/NEXT/ARGS takes the variable first and passes it last")
    void readsRefinementsInPathOrder() {
        List<String> path = List.of("next", "args");
        PendingCall call = PendingCall.prefix(new DoNative(), path, path);
        BlockValue work = BlockValue.of();
        WordValue variable = WordValue.of("position");
        StringValue options = StringValue.of("verbose");
        call.accept(work);
        assertThat(call.findParameterBeingFilled().name()).isEqualTo("var");
        call.accept(variable);
        assertThat(call.findParameterBeingFilled().name()).isEqualTo("arg");
        call.accept(options);
        assertThat(call.listArgumentsInDeclaredOrder()).containsExactly(work, options, variable);
    }

    private FunctionValue identity() {
        return Binder.bindFunctionsBody(BlockValue.of(WordValue.of("item")),
                BlockValue.of(WordValue.of("item")), context);
    }

    @Test
    @DisplayName("a renamed DO still calls its result through a changed spec and a refinement")
    void dispatchesByBehaviour() {
        DoNative dispatch = new DoNative() {
            @Override
            public String nativeName() {
                return "dispatch";
            }
        };
        context.register("dispatch").setValue(dispatch.deriveWith(BlockValue.of(), dispatch.parameters()));
        context.register("save").setValue(identity());
        StringValue label = StringValue.of("ledger");
        PathValue path = PathValue.of(List.of(WordValue.of("dispatch").bindTo(context), WordValue.of("args")));
        BlockValue code = BlockValue.of(path,
                GetWordValue.of("save").bindTo(context), StringValue.of("options"), label);

        assertThat(evaluator.evaluateNextOrRaise(code, context).value()).isSameAs(label);
    }

    @Test
    @DisplayName("nested calls pass their result through both waiting assignments")
    void resumesEveryWaitingCall() {
        context.register("keep").setValue(identity());
        context.register("copy");
        context.register("original");
        StringValue label = StringValue.of("ledger");
        WordValue keep = WordValue.of("keep").bindTo(context);
        BlockValue code = BlockValue.of(SetWordValue.of("original").bindTo(context),
                SetWordValue.of("copy").bindTo(context), keep, keep, keep, label);

        assertThat(evaluator.evaluateOrRaise(code, context)).isSameAs(label);
        assertThat(context.findSlotFor("original").value()).isSameAs(label);
        assertThat(context.findSlotFor("copy").value()).isSameAs(label);
    }

    @Test
    @DisplayName("a completed call's arguments remain immutable when another call uses the same function")
    void keepsDeliveredArgumentsIndependent() {
        FunctionValue function = identity();
        PendingCall first = PendingCall.prefix(function, List.of(), List.of());
        StringValue saved = StringValue.of("first");
        first.accept(saved);
        List<Value> delivered = first.listArgumentsInDeclaredOrder();

        PendingCall next = PendingCall.prefix(function, List.of(), List.of());
        StringValue replacement = StringValue.of("second");
        next.accept(replacement);
        assertThat(next.listArgumentsInDeclaredOrder()).containsExactly(replacement);
        assertThat(delivered).containsExactly(saved);
        assertThatThrownBy(delivered::removeFirst).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("a call enters the backtrace only once it has accepted its argument")
    void keepsAnUnenteredCallOutOfTheBacktrace() {
        PendingCall call = PendingCall.prefix(identity(), List.of(), List.of());
        assertThat(call.findNameInBacktrace()).isEmpty();
        call.accept(StringValue.of("invoice"));
        call.enter();
        assertThat(call.findNameInBacktrace()).contains("-unnamed-");
    }
}
