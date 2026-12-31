package dev.jebol.domain.eval.watch;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.BlockStorage;
import dev.jebol.domain.value.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class RunPoint {

    private final Evaluator evaluator;
    private final CallsCounted calls;
    private BlockStorage block;
    private int position;

    public RunPoint(Evaluator evaluator) {
        this.evaluator = evaluator;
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

    public List<PausedCall> listCalls() {
        return new PausedRun(evaluator, Optional.empty()).calls();
    }

    public boolean startsLine() {
        List<OpenBlock> innermostFirst = new ArrayList<>();
        evaluator.visitOpenBlocksInnermostFirst(innermostFirst::add);
        return OpenBlock.startsLine(innermostFirst, position);
    }
}
