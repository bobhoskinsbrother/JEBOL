package dev.jebol.domain.value;

import dev.jebol.domain.value.sets.MembersKept;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

public abstract sealed class AnyBlockValue implements RebolSeries, CopiesItsCell, Cloneable
        permits BlockValue, ParenValue, HashValue, AnyPathValue {

    private final BlockStorage storage;

    private boolean lineMarked;

    @Override
    public Value copyCell(boolean marked) {
        try {
            AnyBlockValue copy = (AnyBlockValue) clone();
            copy.lineMarked = marked;
            return copy;
        } catch (CloneNotSupportedException unreachable) {
            throw new IllegalStateException(unreachable);
        }
    }

    @Override
    public boolean isLineMarked() {
        return lineMarked;
    }

    @Override
    public void markInPlace() {
        lineMarked = true;
    }
    private final int index;

    AnyBlockValue(BlockStorage storage, int index) {
        if (storage == null) {
            throw new IllegalArgumentException("a block value needs storage");
        }
        if (index < 1 || index > storage.length() + 1) {
            throw new IllegalArgumentException(
                    "index " + index + " is outside 1.." + (storage.length() + 1));
        }
        this.storage = storage;
        this.index = index;
    }

    @Override
    public abstract Datatype datatype();

    abstract AnyBlockValue makeSameKindOver(BlockStorage storage, int index);

    public abstract static class AnyBlockDatatype extends PositionedSeriesDatatype {

        private static final int BYTES_SLOT_TAKES = 32;

        AnyBlockDatatype(String spelling) {
            super(spelling);
        }

        public abstract AnyBlockValue wrap(BlockStorage storage, int index);

        public AnyBlockValue wrap(List<Value> items) {
            return wrap(new BlockStorage(items), 1);
        }

        boolean wrapsWhatItConverts() {
            return true;
        }

        boolean listsTypesetsMembers() {
            return false;
        }

        @Override
        protected int bytesItemTakes() {
            return BYTES_SLOT_TAKES;
        }

        @Override
        protected void refuseToBuildSomethingOutOfNothing(Value from) {
        }

        @Override
        protected Value withRoomFor(int asked) {
            return wrap(List.of());
        }

        @Override
        public Value as(Value value) {
            return value instanceof AnyBlockValue block
                    ? wrap(block.storage(), block.index())
                    : super.as(value);
        }

        @Override
        protected Value constructFromOne(Value only, Construction construction) {
            if (!(only instanceof AnyBlockValue block)) {
                throw refuseConstruction(List.of(only));
            }
            return as(block);
        }

        @Override
        protected Value constructFromMore(List<Value> contents, Construction construction) {
            return standWhereItWasTold(
                    constructFromOne(Lists.first(contents), construction), contents.get(1));
        }

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return allocateWithinHost(() -> clearLineBreaksInPath(buildBlock(asking, from, maker)));
        }

        private static Value clearLineBreaksInPath(Value built) {
            if (built instanceof AnyPathValue path) {
                path.storage().clearLineBreaksBeforeItems();
            }
            return built;
        }

        private Value buildBlock(Conversion asking, Value from, Maker maker) {
            if (from instanceof AnyBlockValue given) {
                BlockStorage built = new BlockStorage(given.remaining());
                built.takeLineBreaksFrom(given.storage(), given.index());
                return wrap(built, 1);
            }
            if (from instanceof MapValue pairs) {
                return as(pairs.layPairsOnLines());
            }
            if (from.isAnyObject()) {
                return as(from.fieldsAsContext().orElseThrow().setWordsAndValuesOnLines());
            }
            if (from instanceof VectorValue numbers) {
                return wrap(numbers.listRemaining());
            }
            if (asking.builds()) {
                if (from instanceof IntegerValue || from instanceof DecimalValue) {
                    return wrap(List.of());
                }
            } else if (wrapsWhatItConverts()) {
                return from instanceof TypesetValue kinds && listsTypesetsMembers()
                        ? BlockValue.of(Catalogue.DATATYPES.selectWhere(kinds::holds).stream()
                                .<Value>map(datatype -> datatype).collect(Lists.snapshot()))
                        : wrap(List.of(from));
            }
            if (from instanceof StringValue text) {
                return readSourceToNoughtByte(text.text(), SourceOrigin.findFor(text), maker);
            }
            if (from instanceof BinaryValue octets) {
                return readSourceToNoughtByte(
                        octets.copyUpToFirstZero().decodeStrictlyJoiningSurrogatePairs(),
                        SourceOrigin.findFor(octets), maker);
            }
            if (from instanceof PairValue) {
                return wrap(List.of());
            }
            throw Raised.of(EvaluationFailure.INVALID_ARG, from);
        }

        private Value readSourceToNoughtByte(String source, Optional<SourceOrigin> origin, Maker maker) {
            int endsAt = source.indexOf('\0');
            AnyBlockValue read = maker.readSource(endsAt < 0 ? source : source.substring(0, endsAt), origin);
            read.markLoadedByRunningCode();
            return as(read);
        }
    }

    public AnyBlockValue wrap(BlockStorage another) {
        return makeSameKindOver(another, 1);
    }

    public AnyBlockValue wrap(List<Value> items) {
        return makeSameKindOver(new BlockStorage(items), 1);
    }

    String opensWith() {
        return "[";
    }

    String closesWith() {
        return "]";
    }

    boolean moldsInBrackets() {
        return true;
    }

    String moldedWhenAlreadyInsideItself() {
        return opensWith() + "..." + closesWith();
    }

    public BlockStorage storage() {
        return storage;
    }

    @Override
    public int index() {
        return index;
    }

    @Override
    public Value randomise(RandomDraw draw) {
        throw Raised.cannotUseAction(this, "random");
    }

    @Override
    public Value pickAtRandom(RandomDraw draw) {
        throw Raised.cannotUseAction(this, "random");
    }

    @Override
    public long asRandomSeed(ToLongFunction<byte[]> octetChecksum) {
        throw Raised.of(EvaluationFailure.BAD_REFINES);
    }

    @Override
    public boolean isProtected() {
        return storage.isProtected();
    }

    @Override
    public List<Value> listItems() {
        return remaining();
    }

    @Override
    public Value copy(boolean deeply, Set<Datatype> kinds) {
        List<Value> items = remaining();
        List<Value> members = new ArrayList<>(items.size());
        for (Value item : items) {
            members.add(item.copyAsMember(deeply, kinds));
        }
        BlockStorage built = new BlockStorage(members);
        built.takeLineBreaksFrom(storage, index);
        return makeSameKindOver(built, 1);
    }

    @Override
    public Value readItemAt(int positionFromHead) {
        return storage.at(positionFromHead);
    }

    @Override
    public Value copyFront(int howMany, boolean deeply, Set<Datatype> kinds) {
        List<Value> taken = remaining().subList(0, howMany);
        List<Value> members = new ArrayList<>(taken.size());
        for (Value item : taken) {
            members.add(deeply && kinds.contains(item.datatype())
                    ? item.copyAsMember(true, kinds)
                    : item);
        }
        BlockStorage built = new BlockStorage(members);
        built.takeLineBreaksFrom(storage, index);
        return makeSameKindOver(built, 1);
    }

    @Override
    public RebolSeries reverseFront(int howMany) {
        List<Value> items = new ArrayList<>(howMany);
        List<Boolean> breaks = new ArrayList<>(howMany);
        for (int at = 0; at < howMany; at++) {
            items.add(storage.at(index + at));
            breaks.add(storage.breaksLineAt(index + at));
        }
        for (int at = 0; at < howMany; at++) {
            int from = howMany - 1 - at;
            storage.set(index + at, items.get(from));
            storage.setLineBreakAt(index + at, breaks.get(from));
        }
        return this;
    }

    public void removeFirstPairMatching(Predicate<Value> matches) {
        List<Value> items = remaining();
        for (int at = 0; at + 1 < items.size(); at += 2) {
            if (matches.test(items.get(at))) {
                storage.removeAt(index + at);
                storage.removeAt(index + at);
                return;
            }
        }
    }

    @Override
    public void putItemAt(int positionFromHead, Value item) {
        storage.set(positionFromHead, item);
    }

    public void putEachPairOnLine() {
        startLineEvery(2);
    }

    public void putEachItemOnLine() {
        startLineEvery(1);
    }

    private void startLineEvery(int stride) {
        for (int at = 1; at <= storageLength(); at += stride) {
            storage.setLineBreakAt(at, true);
        }
    }

    public AnyBlockValue copyAsCode() {
        return (AnyBlockValue) copy(true, Copying.CODE_DATATYPES);
    }

    public AnyBlockValue unbindInPlace(boolean deeply) {
        for (int at = index; at <= storageLength(); at++) {
            Value item = storage.at(at);
            if (item instanceof AnyWordValue word) {
                storage.rebindAt(at, word.bindTo(Context.unbound()));
            } else if (deeply && item instanceof AnyBlockValue nested) {
                nested.unbindInPlace(true);
            }
        }
        return this;
    }

    public BlockValue declaredParameters() {
        return BlockValue.of(remaining().stream()
                .filter(AnyBlockValue::declaresParameter).collect(Lists.snapshot()));
    }

    public Value findTitle() {
        for (Value item : remaining()) {
            if (item instanceof StringValue title) {
                return StringValue.of(title.text());
            }
            if (item instanceof WordValue) {
                break;
            }
        }
        return NoneValue.none();
    }

    private static boolean declaresParameter(Value item) {
        return item instanceof AnyWordValue word
                && !(word instanceof SetWordValue || word instanceof IssueValue);
    }

    public String formEachItem() {
        return remaining().stream().map(Molder::form).collect(Collectors.joining());
    }

    @Override
    public String runTogether() {
        return remaining().stream()
                .map(Value::runTogether)
                .collect(Collectors.joining());
    }

    @Override
    public boolean isEqualTo(Value other, Sameness how) {
        if (!(other instanceof AnyBlockValue theirs) || datatype() != theirs.datatype()) {
            return false;
        }
        if (isSamePositionAs(theirs)) {
            return true;
        }
        List<Value> ours = remaining();
        List<Value> yours = theirs.remaining();
        if (ours.size() != yours.size()) {
            return false;
        }
        for (int at = 0; at < ours.size(); at++) {
            if (!ours.get(at).isEqualTo(yours.get(at), Sameness.insideSeries())) {
                return false;
            }
        }
        return true;
    }

    @Override
    public Value asSetWith(Value other, MembersKept keeping, boolean mindingCase) {
        if (!(other instanceof AnyBlockValue theirs)) {
            throw Raised.differentKindsOfSet(this, other);
        }
        return BlockValue.of(keeping.from(remaining(), theirs.remaining()));
    }

    public void markLoadedByRunningCode() {
        storage.markLoadedByRunningCode();
        for (int at = 1; at <= storage.length(); at++) {
            if (storage.at(at) instanceof AnyBlockValue inner) {
                inner.markLoadedByRunningCode();
            }
        }
    }

    @Override
    public int storageLength() {
        return storage.length();
    }

    @Override
    public AnyBlockValue atIndex(int oneBasedIndex) {
        return makeSameKindOver(storage, oneBasedIndex);
    }

    @Override
    public AnyBlockValue head() {
        return atIndex(1);
    }

    @Override
    public AnyBlockValue tail() {
        return atIndex(storage.length() + 1);
    }

    public boolean looksUpItsDeclaration() {
        return false;
    }

    public BlockValue asBlock() {
        return new BlockValue(storage, index);
    }

    public PathValue asPath() {
        return new PathValue(storage, index);
    }

    public Value pickFirst() {
        if (atTail()) {
            throw new IllegalStateException("nothing to read at the tail");
        }
        return storage.at(index);
    }

    public List<Value> remaining() {
        return storage.snapshot().subList(
                Math.min(index - 1, storage.length()), storage.length());
    }

    @Override
    public Value trim(Trimming trimming) {
        refuseChangeIfProtected();
        trimming.refuseWhatOnlyTextServes();
        if (trimming.everywhere()) {
            List<Value> kept = remaining().stream()
                    .filter(item -> !holdsNothing(item)).collect(Lists.snapshot());
            storage.removeFrom(index, lengthFromHere());
            storage.spliceInAt(index, kept, null, 1);
            return this;
        }
        if (trimming.fromTail()) {
            int trailing = countTrailingNothings();
            storage.removeFrom(storageLength() - trailing + 1, trailing);
        }
        if (trimming.fromHead()) {
            storage.removeFrom(index, countLeadingNothings());
        }
        return this;
    }

    private static boolean holdsNothing(Value item) {
        return item instanceof NoneValue || item instanceof UnsetValue;
    }

    private int countLeadingNothings() {
        int counted = 0;
        while (index + counted <= storageLength() && holdsNothing(storage.at(index + counted))) {
            counted++;
        }
        return counted;
    }

    private int countTrailingNothings() {
        int counted = 0;
        while (counted < lengthFromHere() && holdsNothing(storage.at(storageLength() - counted))) {
            counted++;
        }
        return counted;
    }

    public List<AnyWordValue> setWordsFromHere() {
        return remaining().stream()
                .filter(SetWordValue.class::isInstance)
                .map(AnyWordValue.class::cast).collect(Lists.snapshot());
    }

    public List<Value> listWordsWritten(boolean deeply, boolean settersOnly) {
        List<Value> found = new ArrayList<>();
        gatherWordsInto(found, deeply, settersOnly);
        return found;
    }

    private void gatherWordsInto(List<Value> found, boolean deeply, boolean settersOnly) {
        for (Value item : remaining()) {
            if (item instanceof AnyBlockValue nested) {
                if (deeply && (nested instanceof BlockValue || nested instanceof ParenValue)) {
                    nested.gatherWordsInto(found, true, settersOnly);
                }
                continue;
            }
            if (item instanceof AnyWordValue word
                    && (!settersOnly || word instanceof SetWordValue)
                    && isNotYetAmong(found, word)) {
                found.add(WordValue.of(word.spelling()));
            }
        }
    }

    private static boolean isNotYetAmong(List<Value> found, AnyWordValue word) {
        return found.stream().noneMatch(seen -> seen instanceof AnyWordValue already
                && already.canonical().equals(word.canonical()));
    }

    public Optional<ContextSlot> fieldPathNames() {
        return Optional.empty();
    }

    @Override
    public boolean sharesStorageWith(RebolSeries other) {
        return other instanceof AnyBlockValue block && block.storage == storage;
    }

    public boolean isSamePositionAs(AnyBlockValue other) {
        return other.storage == storage && other.index() == index();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AnyBlockValue block
                && block.datatype() == datatype()
                && (isSamePositionAs(block) || block.remaining().equals(remaining()));
    }

    @Override
    public int hashCode() {
        return datatype().hashCode() * 31 + remaining().hashCode();
    }

    @Override
    public String toString() {
        return datatype().literalSpelling() + "@" + index;
    }
}
