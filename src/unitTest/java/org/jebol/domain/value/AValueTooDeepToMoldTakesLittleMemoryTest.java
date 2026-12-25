package org.jebol.domain.value;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;

class AValueTooDeepToMoldTakesLittleMemoryTest {

    private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final int LEVELS = 200_000;
    private static final long STACK_BYTES = 16L * 1024 * 1024;
    private static final long LITTLE = 100L * 1024 * 1024;

    enum Nested {
        BLOCK(Nested::putInBlock),
        MAP(Nested::putInMap),
        OBJECT(Nested::putInObject);

        private final UnaryOperator<Value> putInside;

        Nested(UnaryOperator<Value> putInside) {
            this.putInside = putInside;
        }

        private static Value putInBlock(Value inner) {
            BlockValue block = BlockValue.of(inner);
            block.storage().setLineBreakAt(1, true);
            return block;
        }

        private static Value putInMap(Value inner) {
            return MapValue.of(List.of(IntegerValue.of(1), inner));
        }

        private static Value putInObject(Value inner) {
            Context fields = Context.root();
            fields.register("inside", inner);
            return new ObjectValue(fields);
        }

        private Value nest() {
            Value deep = putInside.apply(IntegerValue.of(1));
            for (int level = 1; level < LEVELS; level++) {
                deep = putInside.apply(deep);
            }
            return deep;
        }
    }

    @ParameterizedTest
    @EnumSource(Nested.class)
    @DisplayName("molding a value nested too deep for the stack ends without having written the indentation of each level")
    void takesLittle(Nested kind) throws InterruptedException {
        Value deep = kind.nest();
        AtomicLong allocated = new AtomicLong();
        AtomicBoolean ranOutOfStack = new AtomicBoolean();
        Thread molding = new Thread(null, () -> {
            long before = THREADS.getCurrentThreadAllocatedBytes();
            try {
                Molder.mold(deep);
            } catch (StackOverflowError expected) {
                ranOutOfStack.set(true);
            }
            allocated.set(THREADS.getCurrentThreadAllocatedBytes() - before);
        }, "molding", STACK_BYTES);
        molding.start();
        molding.join();

        assertThat(ranOutOfStack).isTrue();
        assertThat(allocated.get()).isLessThan(LITTLE);
    }
}
