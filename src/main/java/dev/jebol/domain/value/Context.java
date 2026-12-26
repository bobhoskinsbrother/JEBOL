package dev.jebol.domain.value;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class Context {

    private static final Context UNBOUND = new Context(null, true);

    private final SlotTable slotsByCanonicalName;
    private final Context parent;
    private final boolean unbound;
    private boolean loopFrameWhichContextQuestionCannotReach;
    private Value ownedByFunction;
    private boolean selfless;
    private boolean onlyThroughCallThatIsRunning;
    private Context supersededBy;
    private Protection protection = Protection.OPEN;
    private Optional<ContextSlot> itsOwnSelf = Optional.empty();

    private static final String WORD_OBJECT_ANSWERS_TO_FOR_ITSELF = "self";

    private Context(Context parent, boolean unbound) {
        this(parent, unbound, new SlotTable());
    }

    private Context(Context parent, boolean unbound, SlotTable slots) {
        this.parent = parent;
        this.unbound = unbound;
        this.slotsByCanonicalName = slots;
    }

    public static Context root() {
        return new Context(null, false);
    }

    public static Context makeChildOf(Context parent) {
        if (parent == null) {
            throw new IllegalArgumentException("a child context needs a parent");
        }
        return new Context(parent, false);
    }

    public static Context makeCallFrame(Context parent, List<String> spellings, List<String> canonicalNames) {
        if (parent == null) {
            throw new IllegalArgumentException("a call frame needs a parent");
        }
        Context frame = new Context(parent, false, new SlotTable(spellings.size()));
        frame.selfless = true;
        for (int position = 0; position < spellings.size(); position++) {
            ContextSlot slot = new ContextSlot(frame, spellings.get(position), canonicalNames.get(position));
            slot.setValue(NoneValue.none());
            frame.slotsByCanonicalName.add(canonicalNames.get(position), slot);
        }
        return frame;
    }

    public Context copySharingSlots() {
        Context copy = new Context(parent, false, slotsByCanonicalName);
        copy.selfless = selfless;
        return copy;
    }

    public boolean holdsFunctionDeclaration() {
        return onlyThroughCallThatIsRunning;
    }

    public ContextSlot ownSlotAt(int position) {
        return slotsByCanonicalName.at(position);
    }

    public static Context collectWordsFunctionDeclares() {
        Context declared = new Context(null, false);
        declared.selfless = true;
        declared.onlyThroughCallThatIsRunning = true;
        return declared;
    }

    public static Context loopFrameOf(Context parent) {
        Context frame = makeChildOf(parent);
        frame.selfless = true;
        frame.loopFrameWhichContextQuestionCannotReach = true;
        return frame;
    }

    public static Context unbound() {
        return UNBOUND;
    }

    public static String canonicalise(String spelling) {
        return UnicodeCases.TABLES.canonicalWord(spelling);
    }

    public String sharedCanonicalName(String canonicalName) {
        ContextSlot slot = slotsByCanonicalName.get(canonicalName);
        return slot == null ? canonicalName : slot.canonical();
    }

    int ownPosition(String canonicalName) {
        return slotsByCanonicalName.findPosition(canonicalName);
    }

    public boolean isSelfless() {
        return selfless;
    }

    public boolean isALoopFrame() {
        return loopFrameWhichContextQuestionCannotReach;
    }

    public void markAsCallFrameOf(Value function) {
        this.ownedByFunction = function;
    }

    public Value functionOwningThisFrame() {
        return supersededBy != null ? findResolvingFrame().functionOwningThisFrame() : ownedByFunction;
    }

    public void giveWayTo(Context newer) {
        this.supersededBy = newer;
    }

    public boolean isFunctionFrame() {
        return ownedByFunction != null;
    }

    public boolean isUnbound() {
        return unbound;
    }

    public boolean isClosedToNewNames() {
        return protection.refusesChange();
    }

    public Protection protection() {
        return protection;
    }

    public void changeProtection(Protection wanted) {
        this.protection = protection.changeTo(wanted);
    }

    public boolean contains(String canonicalName) {
        if (unbound || lacksLentFrame()) {
            return false;
        }
        if (supersededBy != null) {
            return findResolvingFrame().contains(canonicalName);
        }
        return slotsByCanonicalName.containsKey(canonicalName)
                || answersToItsOwnSelf(canonicalName)
                || (parent != null && parent.contains(canonicalName));
    }

    public void pointItsOwnSelfAt(Value object) {
        ContextSlot self = new ContextSlot(this,
                WORD_OBJECT_ANSWERS_TO_FOR_ITSELF, WORD_OBJECT_ANSWERS_TO_FOR_ITSELF);
        self.setValue(object);
        itsOwnSelf = Optional.of(self);
    }

    public boolean hasItsOwnSlotFor(String canonicalName) {
        return slotsByCanonicalName.containsKey(canonicalName);
    }

    public boolean bindsWordSpelt(String canonicalName) {
        return holds(canonicalName) || answersToItsOwnSelf(canonicalName);
    }

    public boolean answersAlreadyTo(String canonicalName) {
        return hasItsOwnSlotFor(canonicalName) || answersToItsOwnSelf(canonicalName);
    }

    public boolean hasItsOwnSelf() {
        return itsOwnSelf.isPresent();
    }

    public boolean isItsOwnSelf(ContextSlot slot) {
        return itsOwnSelf.filter(self -> self == slot).isPresent();
    }

    public void refuseFieldSpeltLikeItsOwnSelf(Value named) {
        if (named instanceof AnyWordValue word && answersToItsOwnSelf(word.canonical())) {
            throw Raised.of(EvaluationFailure.SELF_PROTECTED);
        }
    }

    private boolean answersToItsOwnSelf(String canonicalName) {
        return itsOwnSelf.isPresent() && canonicalName.equals(WORD_OBJECT_ANSWERS_TO_FOR_ITSELF);
    }

    public boolean holds(String canonicalName) {
        return ownVisibleSlotOrNone(canonicalName) != null;
    }

    public ContextSlot ownVisibleSlotOrNone(String canonicalName) {
        ContextSlot slot = unbound || lacksLentFrame() ? null : slotsByCanonicalName.get(canonicalName);
        return slot == null || slot.isHidden() ? null : slot;
    }

    public boolean holdsWhereResolved(String canonicalName) {
        return findResolvingFrame().holds(canonicalName);
    }

    public boolean declaresItRelatively(String canonicalName) {
        return onlyThroughCallThatIsRunning && slotsByCanonicalName.containsKey(canonicalName);
    }

    public Context contextHolding(String canonicalName) {
        if (supersededBy != null) {
            return findResolvingFrame().contextHolding(canonicalName);
        }
        if (holds(canonicalName) || answersToItsOwnSelf(canonicalName)) {
            return this;
        }
        if (!unbound && parent != null) {
            return parent.contextHolding(canonicalName);
        }
        throw new IllegalStateException("no context holds \"" + canonicalName + "\"; ask knows() first");
    }

    public Context visibleHolderOrNone(String canonicalName) {
        if (unbound || lacksLentFrame()) {
            return null;
        }
        if (supersededBy != null) {
            return findResolvingFrame().visibleHolderOrNone(canonicalName);
        }
        ContextSlot own = slotsByCanonicalName.get(canonicalName);
        if (own != null) {
            return own.isHidden() ? null : this;
        }
        if (answersToItsOwnSelf(canonicalName)) {
            return this;
        }
        return parent == null ? null : parent.visibleHolderOrNone(canonicalName);
    }

    public ContextSlot findSlotFor(String canonicalName) {
        if (unbound) {
            throw new IllegalStateException("the unbound context holds no slots; ask knows() first");
        }
        if (supersededBy != null) {
            return findResolvingFrame().findSlotFor(canonicalName);
        }
        ContextSlot slot = slotsByCanonicalName.get(canonicalName);
        if (slot != null) {
            return slot;
        }
        if (answersToItsOwnSelf(canonicalName)) {
            return itsOwnSelf.orElseThrow();
        }
        if (parent != null) {
            return parent.findSlotFor(canonicalName);
        }
        throw new IllegalStateException("no slot for \"" + canonicalName + "\"; ask knows() first");
    }

    ContextSlot findSlotOrNone(String canonicalName, int position) {
        if (position < 0) {
            return findSlotOrNone(canonicalName);
        }
        if (supersededBy == null) {
            return onlyThroughCallThatIsRunning ? null : ownSlotAt(position);
        }
        Context frame = findResolvingFrame();
        if (!frame.lacksLentFrame() && position < frame.slotCount()) {
            ContextSlot slot = frame.ownSlotAt(position);
            if (slot.canonical().equals(canonicalName)) {
                return slot;
            }
        }
        return frame.findSlotOrNone(canonicalName);
    }

    public ContextSlot findSlotOrNone(String canonicalName) {
        if (unbound || lacksLentFrame()) {
            return null;
        }
        if (supersededBy != null) {
            return findResolvingFrame().findSlotOrNone(canonicalName);
        }
        ContextSlot slot = slotsByCanonicalName.get(canonicalName);
        if (slot != null) {
            return slot;
        }
        if (answersToItsOwnSelf(canonicalName)) {
            return itsOwnSelf.orElse(null);
        }
        return parent != null ? parent.findSlotOrNone(canonicalName) : null;
    }

    public ContextSlot register(String spelling) {
        if (unbound) {
            throw new IllegalStateException("the unbound context cannot be extended");
        }
        if (supersededBy != null) {
            return findResolvingFrame().register(spelling);
        }
        String canonical = canonicalise(spelling);
        ContextSlot existing = slotsByCanonicalName.get(canonical);
        if (existing != null) {
            return existing;
        }
        ContextSlot created = new ContextSlot(this, spelling, canonical);
        slotsByCanonicalName.add(canonical, created);
        return created;
    }

    public ContextSlot register(String spelling, Value value) {
        ContextSlot slot = register(spelling);
        slot.setValue(value);
        return slot;
    }

    public void registerMissing(List<AnyWordValue> words) {
        for (AnyWordValue word : words) {
            if (!hasItsOwnSlotFor(word.canonical())) {
                register(word.spelling(), NoneValue.none());
            }
        }
    }

    public ContextSlot ownSlotFor(String canonicalName) {
        ContextSlot slot = slotsByCanonicalName.get(canonicalName);
        if (slot == null) {
            throw new IllegalStateException("no field \"" + canonicalName + "\" here; ask holds() first");
        }
        return slot;
    }

    public Value readValueAt(String first, String... fieldsAfter) {
        Value reached = contains(first) ? findSlotFor(first).value() : NoneValue.none();
        for (String field : fieldsAfter) {
            if (!(reached instanceof ObjectValue(Context object)) || !object.holds(field)) {
                return NoneValue.none();
            }
            reached = object.ownSlotFor(field).value();
        }
        return reached;
    }

    public Value findSystemFunctionNamed(String name) {
        if (!(readValueAt("system", "contexts", "sys") instanceof ObjectValue(Context sys))) {
            throw Raised.wordNotBound(name);
        }
        if (!sys.contains(name)) {
            throw Raised.of(EvaluationFailure.BAD_SYS_FUNC, UnsetValue.unset());
        }
        Value held = sys.findSlotFor(name).value();
        if (!isFunctionInterpreterCanCall(held)) {
            throw Raised.of(EvaluationFailure.BAD_SYS_FUNC, held);
        }
        return held;
    }

    public Context withoutFieldsHoldingNothing() {
        Context kept = Context.root();
        for (ContextSlot slot : slots()) {
            boolean holdsNothing = slot.value() instanceof NoneValue
                    || slot.value() instanceof UnsetValue;
            if (!holdsNothing) {
                kept.registerCopy(slot, slot.value());
            }
        }
        return kept;
    }

    public void registerCopy(ContextSlot original, Value value) {
        ContextSlot copy = register(original.spelling());
        copy.setBeneathAnyProtection(value);
        copy.copyGuards(original);
    }

    public boolean holdsNothingButSelf() {
        return slotsByCanonicalName.values().isEmpty();
    }

    public Map<String, Value> listFieldsExceptSelf() {
        Map<String, Value> fields = new LinkedHashMap<>();
        slotsByCanonicalName.forEach((name, slot) -> {
            if (!slot.isHidden()) {
                fields.put(name, slot.value());
            }
        });
        return fields;
    }

    public int fieldCount() {
        return slotsByCanonicalName.size();
    }

    public int slotCount() {
        return slotsByCanonicalName.size();
    }

    public ContextSlot slotAt(int position) {
        return slotsByCanonicalName.at(position);
    }

    public List<Value> setWordsAndValues() {
        return slots().stream().flatMap(slot -> Stream.of(SetWordValue.of(slot.spelling()), slot.value())).collect(Lists.snapshot());
    }

    public AnyBlockValue setWordsAndValuesOnLines() {
        AnyBlockValue block = BlockValue.of(setWordsAndValues());
        block.putEachPairOnLine();
        return block;
    }

    public AnyBlockValue wordsExcludingSelf() {
        return BlockValue.of(slots().stream()
                .<Value>map(slot -> WordValue.of(slot.spelling()).bindTo(this)).collect(Lists.snapshot()));
    }

    public AnyBlockValue valuesExcludingSelf() {
        return BlockValue.of(List.copyOf(listFieldsExceptSelf().values()));
    }

    public List<ContextSlot> slots() {
        return slotsByCanonicalName.values().stream().filter(slot -> !slot.isHidden()).collect(Collectors.toCollection(ArrayList::new));
    }

    public Set<String> ownFieldNames() {
        return slots().stream().map(ContextSlot::canonical).collect(Collectors.toSet());
    }

    public Set<String> listNamesItBinds() {
        Set<String> bound = new HashSet<>(ownFieldNames());
        itsOwnSelf.ifPresent(self -> bound.add(WORD_OBJECT_ANSWERS_TO_FOR_ITSELF));
        return bound;
    }

    public List<ContextSlot> listEverySlot() {
        return new ArrayList<>(slotsByCanonicalName.values());
    }

    public List<Value> listBoundWordsAndValues() {
        return slots().stream()
                .flatMap(slot -> Stream.of(WordValue.of(slot.spelling()).bindTo(this), slot.value())).collect(Lists.snapshot());
    }

    @Override
    public String toString() {
        return unbound ? "Context(unbound)" : "Context(" + slotCount() + " slots)";
    }

    private Context findResolvingFrame() {
        Context frame = this;
        while (frame.supersededBy != null) {
            frame = frame.supersededBy;
        }
        return frame;
    }

    private boolean lacksLentFrame() {
        return onlyThroughCallThatIsRunning && supersededBy == null;
    }

    private boolean isFunctionInterpreterCanCall(Value held) {
        return held instanceof DefinedFunctionValue || held instanceof NativeValue || held instanceof OperatorValue;
    }
}
