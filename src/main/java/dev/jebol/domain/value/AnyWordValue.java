package dev.jebol.domain.value;

import java.util.List;
import java.util.Optional;

public abstract sealed class AnyWordValue implements Value, CopiesItsCell, Cloneable
        permits WordValue, SetWordValue, GetWordValue, LitWordValue, RefinementValue, IssueValue {

    private final String spelling;
    private final String canonical;
    private final Context binding;
    private final int position;

    private boolean lineMarked;

    @Override
    public Value copyCell(boolean marked) {
        try {
            AnyWordValue copy = (AnyWordValue) clone();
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

    AnyWordValue(String spelling, Context binding) {
        this(spelling, spelling == null ? null : Context.canonicalise(spelling), binding);
    }

    AnyWordValue(String spelling, String canonical, Context binding) {
        if (spelling == null || spelling.isEmpty()) {
            throw new IllegalArgumentException("a word needs a spelling");
        }
        if (binding == null) {
            throw new IllegalArgumentException(
                    "an unbound word carries Context.unbound(), never null");
        }
        this.spelling = spelling;
        this.binding = binding;
        this.position = binding.isUnbound() ? -1 : binding.ownPosition(canonical);
        this.canonical = position < 0 ? canonical : binding.ownSlotAt(position).canonical();
    }

    @Override
    public abstract Datatype datatype();

    public abstract AnyWordValue bindTo(Context context);

    public abstract String mold();

    public String form() {
        return spelling;
    }

    public boolean looksUpItsDeclaration() {
        return false;
    }

    public ParameterKind kindOfParameterItDeclares() {
        return ParameterKind.NORMAL;
    }

    public abstract static class AnyWordDatatype extends Datatype {

        private static final String SELF_SPELLING_PUNCTUATION = "!%&*+-./<=>?^`|~";

        private static final int FIRST_CODE_POINT_SCANNER_TAKES_FOR_LETTER = 128;

        AnyWordDatatype(String spelling) {
            super(spelling);
        }

        public abstract AnyWordValue spell(String spelling, Context binding);

        public AnyWordValue spell(String spelling) {
            return spell(spelling, Context.unbound());
        }

        String asScannerReadsIt(String spelling) {
            return spelling;
        }

        Datatype findDatatypeScannerReads() {
            return WordValue.TYPE;
        }

        @Override
        protected void refuseToBuildSomethingOutOfNothing(Value from) {
        }

        @Override
        public Value construct(List<Value> contents, Construction construction) {
            throw refuseConstruction(contents);
        }

        @Override
        public Value as(Value value) {
            return value instanceof AnyWordValue word
                    ? spell(word.spelling(), word.binding())
                    : super.as(value);
        }

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return switch (from) {
                case AnyWordValue word -> spell(word.spelling(), word.binding());
                case LogicValue(boolean truth) -> spell(Boolean.toString(truth));
                case CharacterValue letter -> spell(wordFromCharacter(letter));
                case AnyStringValue text -> spell(readSpellingFrom(text.text(), maker));
                case Datatype asked -> spell(readSpellingFrom(asked.literalSpelling(), maker));
                default -> throw Raised.of(EvaluationFailure.EXPECT_VAL, WordValue.TYPE, from.datatype());
            };
        }

        private String wordFromCharacter(CharacterValue letter) {
            if (!spellsWordAlone(letter.codepoint())) {
                throw Raised.of(EvaluationFailure.BAD_CHAR, letter);
            }
            return new String(Character.toChars(letter.codepoint()));
        }

        private boolean spellsWordAlone(int codepoint) {
            return codepoint >= FIRST_CODE_POINT_SCANNER_TAKES_FOR_LETTER
                    || Character.isLetter(codepoint)
                    || SELF_SPELLING_PUNCTUATION.indexOf(codepoint) >= 0;
        }

        private String readSpellingFrom(String text, Maker maker) {
            String trimmed = new WrittenText(text).findOneWord();
            List<Value> read;
            try {
                read = maker.readValuesFrom(asScannerReadsIt(trimmed)).orElse(List.of());
            } catch (RuntimeException unreadable) {
                throw Raised.of(EvaluationFailure.INVALID_CHARS);
            }
            if (read.size() != 1 || !(Lists.first(read) instanceof AnyWordValue word)
                    || word.datatype() != findDatatypeScannerReads()
                    || !word.spelling().equals(trimmed)) {
                throw Raised.of(EvaluationFailure.INVALID_CHARS);
            }
            return word.spelling();
        }
    }

    public String spelling() {
        return spelling;
    }

    public String canonical() {
        return canonical;
    }

    public Context binding() {
        return binding;
    }

    @Override
    public boolean isEqualTo(Value other, Sameness how) {
        return other instanceof AnyWordValue theirs && namesSameAs(theirs);
    }

    @Override
    public Optional<Value[]> combineWith(Value other) {
        return other instanceof AnyWordValue ? pairUp(this, other) : Optional.empty();
    }

    @Override
    public void refuseToBeWrittenWhenItReachesItsContextsOwnSelf() {
        ContextSlot reached = findBoundSlotOrNone();
        if (reached != null && reached.isItsContextsOwnSelf()) {
            throw Raised.of(EvaluationFailure.SELF_PROTECTED);
        }
    }

    public boolean isBound() {
        return !binding.isUnbound();
    }

    public ContextSlot findBoundSlotOrNone() {
        return binding.findSlotOrNone(canonical, position);
    }

    public ContextSlot findBoundSlot() {
        ContextSlot slot = findBoundSlotOrNone();
        if (slot == null) {
            throw Raised.wordNotBound(this);
        }
        return slot;
    }

    public WordValue asWord() {
        return new WordValue(spelling, canonical, binding);
    }

    public SetWordValue asSetWord() {
        return new SetWordValue(spelling, canonical, binding);
    }

    public boolean namesSameAs(AnyWordValue other) {
        return canonical.equals(other.canonical);
    }

    public boolean isSameAs(AnyWordValue other) {
        return equals(other)
                && (other.binding == binding || shareFunctionsFrames(other));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AnyWordValue word
                && word.datatype() == datatype()
                && word.spelling.equals(spelling);
    }

    @Override
    public int hashCode() {
        return datatype().hashCode() * 31 + spelling.hashCode();
    }

    @Override
    public String toString() {
        return mold();
    }

    private boolean shareFunctionsFrames(AnyWordValue other) {
        Value ours = binding.functionOwningThisFrame();
        return ours != null && ours == other.binding.functionOwningThisFrame();
    }
}
