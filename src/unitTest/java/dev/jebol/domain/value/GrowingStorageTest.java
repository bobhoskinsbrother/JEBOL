package dev.jebol.domain.value;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GrowingStorageTest {

    @Test
    @DisplayName("colliding names keep distinct positions through indexing, growth and case folding")
    void distinguishesCollisionsAfterGrowth() {
        Context context = Context.root();
        ContextSlot first = context.register("an");
        ContextSlot second = context.register("c0");
        assertThat(first.canonical().hashCode()).isEqualTo(second.canonical().hashCode());
        for (int i = 2; i < 513; i++) {
            context.register("column" + i);
        }

        assertThat(context.register("AN")).isSameAs(first);
        assertThat(context.register("C0")).isSameAs(second);
        assertThat(context.slotCount()).isEqualTo(513);
        for (int i = 0; i < context.slotCount(); i++) {
            ContextSlot slot = context.ownSlotAt(i);
            String name = slot.spelling().toUpperCase(Locale.ROOT);
            assertThat(WordValue.of(name).bindTo(context).findBoundSlot()).isSameAs(slot);
        }
        assertThat(context.findSlotOrNone("absent")).isNull();
    }

    @Test
    @DisplayName("a splice grows the block and moves line marks without changing an earlier snapshot")
    void preservesMarksAndTheSnapshot() {
        BlockStorage rows = BlockStorage.of(WordValue.of("header"), WordValue.of("total"));
        rows.setLineBreakAt(2, true);
        rows.setLineBreakAt(3, true);
        List<Value> saved = rows.snapshot();
        BlockStorage detail = BlockStorage.of(WordValue.of("pens"), WordValue.of("paper"));
        detail.setLineBreakAt(1, true);
        rows.spliceInAt(2, detail.snapshot(), detail, 1);

        assertThat(rows.lineBreaksFromHead()).containsExactly(false, true, false, true);
        assertThat(rows.breaksLineAt(5)).isTrue();
        assertThat(rows.removeAt(3)).isSameAs(detail.at(2));
        assertThat(rows.lineBreaksFromHead()).containsExactly(false, true, true);
        assertThat(rows.breaksLineAt(4)).isTrue();
        assertThat(saved).containsExactly(rows.at(1), rows.at(3));
        assertThatThrownBy(saved::removeFirst).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> rows.at(4)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> rows.set(4, WordValue.of("extra")))
                .isInstanceOf(IndexOutOfBoundsException.class);
    }

    @Test
    @DisplayName("a protected block keeps its contents when a change is refused")
    void guardsMutationAfterGrowth() {
        BlockStorage block = new BlockStorage();
        for (int i = 0; i < 65; i++) {
            block.insertAt(1, IntegerValue.of(i));
        }
        block.changeProtection(Protection.PROTECTED);
        assertThatThrownBy(() -> block.removeAt(1)).isInstanceOf(ProtectedFromChange.class);
        assertThatThrownBy(() -> block.append(IntegerValue.of(65))).isInstanceOf(ProtectedFromChange.class);
        assertThat(block.length()).isEqualTo(65);
        assertThat(block.at(1)).isEqualTo(IntegerValue.of(64));
        assertThat(block.at(65)).isEqualTo(IntegerValue.of(0));
    }
}
