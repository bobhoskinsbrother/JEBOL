package dev.jebol.adapter.host;

import java.util.Optional;
import java.util.function.Supplier;

public interface TerminalLending {

    record StreamsInstead(ShownOutput output, ShownOutput errors) implements AutoCloseable {

        void awaitShown() throws InterruptedException {
            output.awaitShown();
            errors.awaitShown();
        }

        @Override
        public void close() {
            output.close();
            errors.close();
        }
    }

    <T> T lendDuring(Supplier<T> program);

    default Optional<StreamsInstead> streamsInstead() {
        return Optional.empty();
    }

    static TerminalLending none() {
        return new TerminalLending() {
            @Override
            public <T> T lendDuring(Supplier<T> program) {
                return program.get();
            }
        };
    }
}
