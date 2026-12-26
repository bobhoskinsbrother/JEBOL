package dev.jebol.domain.eval;

import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Value;

import java.util.List;

public final class BlockActions extends SeriesActions {

    private final AnyBlockValue block;

    public BlockActions(AnyBlockValue block) {
        this.block = block;
    }

    @Override
    AnyBlockValue held() {
        return block;
    }

    @Override
    public Value poke(Value position, Value written) {
        block.storage().set(findPokedStoragePosition(position), written);
        return written;
    }

    @Override
    public void takeOutFrom(int oneBasedIndex, int howMany) {
        block.storage().removeFrom(oneBasedIndex, howMany);
    }

    @Override
    public void moveItems(int fromIndex, int toIndex, int howMany) {
        block.storage().moveItems(fromIndex, toIndex, howMany);
    }

    @Override
    public Value takeSeveral(long wanted) {
        return wanted == 0 || block.lengthFromHere() == 0 ? BlockValue.of() : super.takeSeveral(wanted);
    }

    @Override
    Value ofSameKindHolding(List<Value> items) {
        return block.wrap(items);
    }

    @Override
    public Value clear() {
        return clearFromHere();
    }

    @Override
    public Value append(Asked asked) {
        AnyBlockValue items = asked.contribution().items();
        block.storage().spliceInAt(block.storage().length() + 1, items.remaining(), items.storage(), 1);
        return block.head();
    }

    @Override
    public Value insert(Asked asked) {
        AnyBlockValue held = (AnyBlockValue) block.clampToTail();
        AnyBlockValue items = asked.contribution().items();
        held.storage().spliceInAt(held.index(), items.remaining(), items.storage(), 1);
        return held.atIndex(held.index() + items.storageLength());
    }
}
