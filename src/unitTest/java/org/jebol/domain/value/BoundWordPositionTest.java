package org.jebol.domain.value;

import org.jebol.domain.eval.Binder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BoundWordPositionTest {

    @Test
    @DisplayName("the function declares slots in call order even with a return annotation")
    void declaresSlotsInCallOrder() {
        FunctionValue function = Binder.withItsBodyBound(new FunctionValue(
                BlockValue.of(), BlockValue.of(WordValue.of("delta")),
                List.of(Parameter.of("z"), Parameter.of("a"),
                        new Parameter("return", ParameterKind.RETURN_TYPE, Set.of(), Optional.empty()),
                        Parameter.ofRefinement("extra"), Parameter.belongTo("extra", "delta", Set.of())),
                List.of("previous"), Context.root()));
        Context frame = function.makeFreshCallFrame();

        assertThat(frame.slots()).extracting(ContextSlot::canonical)
                .containsExactly("z", "a", "extra", "delta", "previous");
        for (int position = 0; position < frame.slotCount(); position++) {
            assertThat(function.declaredWords().ownSlotAt(position).canonical())
                    .isSameAs(frame.ownSlotAt(position).canonical());
        }
    }

    @Test
    @DisplayName("a bound word still reaches its live slot as the table grows and becomes indexed")
    void survivesGrowth() {
        Context context = Context.root();
        context.register("first");
        ContextSlot total = context.register("total");
        AnyWordValue word = GetWordValue.of("TOTAL").bindTo(context);

        for (int size = 3; size <= 33; size++) {
            context.register("field" + size);
            assertThat(word.findBoundSlot()).isSameAs(total);
            assertThat(word.asSetWord().findBoundSlot()).isSameAs(total);
            assertThat(((AnyWordValue) word.copyCell(true)).findBoundSlot()).isSameAs(total);
        }
    }

    @Test
    @DisplayName("a binding beneath a parent field sees a later local declaration")
    void findsTheNewLocal() {
        Context parent = Context.root();
        ContextSlot inherited = parent.register("total");
        Context child = Context.makeChildOf(parent);
        WordValue word = WordValue.of("total").bindTo(child);
        assertThat(word.findBoundSlot()).isSameAs(inherited);

        child.register("other");
        ContextSlot local = child.register("Total");
        assertThat(word.findBoundSlot()).isSameAs(local);
    }

    @Test
    @DisplayName("a borrowed frame may move a field or omit it and returning restores the outer slot")
    void followsTheActiveFrame() {
        Context declarations = Context.collectWordsFunctionDeclares();
        declarations.register("first");
        declarations.register("total");
        WordValue word = WordValue.of("total").bindTo(declarations);
        Context outer = Context.root();
        outer.register("first");
        ContextSlot original = outer.register("total");
        declarations.giveWayTo(outer);
        Context inner = Context.root();
        ContextSlot moved = inner.register("total");
        inner.register("other");
        outer.giveWayTo(inner);
        assertThat(word.findBoundSlot()).isSameAs(moved);

        inner.giveWayTo(Context.root());
        assertThatThrownBy(word::findBoundSlot).isInstanceOf(Raised.class);
        outer.giveWayTo(null);
        assertThat(word.findBoundSlot()).isSameAs(original);
        declarations.giveWayTo(null);
        assertThatThrownBy(word::findBoundSlot).isInstanceOf(Raised.class);
    }
}
