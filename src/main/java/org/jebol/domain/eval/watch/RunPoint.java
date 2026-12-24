package org.jebol.domain.eval.watch;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.value.BlockStorage;
import org.jebol.domain.value.Context;

import java.util.Optional;

public final class RunPoint {

    private final CallsCounted calls;
    private BlockStorage block;
    private int position;

    public RunPoint(Evaluator evaluator) {
        this.calls = new CallsCounted(evaluator);
    }

    public void moveTo(BlockStorage running, int oneBasedIndex) {
        this.block = running;
        this.position = oneBasedIndex;
    }

    public String file() {
        return block.sourceFile().orElseThrow();
    }

    public int line() {
        return block.lineAt(position);
    }

    public BlockStorage block() {
        return block;
    }

    public int position() {
        return position;
    }

    public int countCallsOpen() {
        return calls.count();
    }

    public Optional<Context> findInnermostCall() {
        return calls.findInnermost();
    }
}
