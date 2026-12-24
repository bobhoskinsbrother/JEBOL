package org.jebol.domain.value;

import java.util.*;
import java.util.function.BiPredicate;
import java.util.stream.Stream;

/**
 * An error, which in REBOL is a value like any other.
 *
 * <p>Being a value is what lets {@code try} hand one back instead of raising
 * it, and it is what makes the guarantee that no failure escapes as a host
 * exception keepable.
 *
 * <p>Identified by category and id rather than by message. R3-Alpha and
 * REBOL 2 word the same failure differently, and the wording is not the
 * behaviour, so nothing should ever match on {@link #message()}.
 */
public record ErrorValue(
        ErrorCategory category,
        String errorId,
        String message,
        Optional<Value> subject,
        Optional<Value> secondArgument,
        Optional<Value> thirdArgument,
        Optional<Value> near,
        Optional<Value> whereChain,
        Map<String, Value> writtenFields,
        ErrorWording wording) implements Value {

    public ErrorValue {
        if (category == null) {
            throw new IllegalArgumentException("an error needs a category");
        }
        if (errorId == null || errorId.isEmpty()) {
            throw new IllegalArgumentException("an error needs an id");
        }
        if (message == null) {
            throw new IllegalArgumentException("an error needs a message, even an empty one");
        }
        if (subject == null || secondArgument == null || thirdArgument == null
                || near == null || whereChain == null) {
            throw new IllegalArgumentException("optional fields are empty, never null");
        }
        if (wording == null) {
            throw new IllegalArgumentException("an error with no catalogue has ErrorWording.none()");
        }
        Stream.of(subject, secondArgument, thirdArgument)
                .flatMap(Optional::stream)
                .forEach(ErrorValue::refuseUnscannableWord);
    }

    private static void refuseUnscannableWord(Value argument) {
        if (argument instanceof AnyWordValue word && !isOneWordSpelling(word.spelling())) {
            throw new IllegalArgumentException(
                    "an error's argument is a value, and no word is spelt '" + word.spelling() + "'");
        }
    }

    private static boolean isOneWordSpelling(String spelling) {
        return !spelling.isEmpty()
                && spelling.codePoints().noneMatch(
                        point -> Character.isWhitespace(point) || CANNOT_SIT_IN_A_WORD.indexOf(point) >= 0);
    }

    private static final String CANNOT_SIT_IN_A_WORD = "[](){}\";:";

    public ErrorValue(
            ErrorCategory category,
            String errorId,
            String message,
            Optional<Value> subject,
            Optional<Value> secondArgument,
            Optional<Value> thirdArgument,
            Optional<Value> near,
            Optional<Value> whereChain,
            Map<String, Value> writtenFields) {

        this(category, errorId, message, subject, secondArgument, thirdArgument,
                near, whereChain, writtenFields, ErrorWording.none());
    }

    public static final Datatype TYPE = new ErrorDatatype();

    private static final class ErrorDatatype extends AnyObjectDatatype {

        ErrorDatatype() {
            super("error");
        }

        @Override
        public Value construct(List<Value> contents, Construction construction) {
            throw refuseConstruction(contents);
        }

        @Override
        public Value convert(Value value, Maker maker) {
            return makeFrom(value, maker);
        }

        @Override
        public Value makeFrom(Value spec, Maker maker) {
            return switch (spec) {
                case ObjectValue(Context fields) ->
                        makeErrorSpeltOutBy(BlockValue.of(fields.setWordsAndValues()), true, spec, maker);
                case ErrorValue already -> makeErrorSpeltOutBy(BlockValue.of(
                        already.fieldsAsContext().orElseThrow().setWordsAndValues()), true, spec, maker);
                case BlockValue body -> makeErrorSpeltOutBy(BlockValue.of(
                        maker.fillFields(makeUnfilledFields(), body).setWordsAndValues()), false, spec, maker);
                case StringValue written -> maker.speakHere(new ErrorValue(ErrorCategory.USER, "message",
                        written.text(), Optional.of(spec),
                        Optional.empty(), Optional.empty(),
                        Optional.empty(), Optional.empty(),
                        new LinkedHashMap<>()));
                default -> throw Raised.of(EvaluationFailure.INVALID_ARG, spec);
            };
        }

        private static Context makeUnfilledFields() {
            Context unfilled = Context.root();
            FIELDS.forEach(name -> unfilled.register(name, NoneValue.none()));
            unfilled.register("code", IntegerValue.of(0));
            unfilled.register("type", WordValue.of("user"));
            return unfilled;
        }

        private Value makeErrorSpeltOutBy(
                AnyBlockValue fields, boolean fromObject, Value specAsWritten, Maker maker) {

            Map<String, Value> carried = new LinkedHashMap<>();
            ErrorValue built = makeErrorOfKindIn(fields, carried, fromObject, specAsWritten, maker);
            carried.forEach(built::addField);
            return built;
        }

        private ErrorValue makeErrorOfKindIn(AnyBlockValue fields, Map<String, Value> carried,
                boolean fromObject, Value specAsWritten, Maker maker) {

            List<Value> items = fields.remaining();
            Value type = WordValue.of("user");
            Value id = fromObject ? WordValue.of("message") : NoneValue.none();
            Optional<Value> subject = Optional.empty();
            Optional<Value> second = Optional.empty();
            Optional<Value> third = Optional.empty();
            for (int at = 0; at + 1 < items.size(); at += 2) {
                if (!(items.get(at) instanceof SetWordValue name)) {
                    continue;
                }
                Value asWritten = fromObject
                        ? items.get(at + 1).copyAsMember(true, Copying.CLONE_DATATYPES)
                        : items.get(at + 1);
                switch (name.canonical()) {
                    case "code" -> { }
                    case "type" -> type = asWritten;
                    case "id" -> id = asWritten;
                    case "arg1" -> subject = Optional.of(asWritten);
                    case "arg2" -> second = Optional.of(asWritten);
                    case "arg3" -> third = Optional.of(asWritten);
                    case "near", "where" -> {
                        if (!(asWritten instanceof NoneValue)) {
                            carried.put(name.canonical(), asWritten);
                        }
                    }
                    default -> carried.put(name.spelling(), asWritten);
                }
            }
            if (type instanceof NoneValue || id instanceof NoneValue) {
                throw new Raised(ErrorValue.of(ErrorCategory.INTERNAL,
                        "invalid-error", "an error spec names a type and an id"));
            }
            if (type instanceof WordValue added
                    && ErrorCategory.findCategoryNamed(added.canonical()).isEmpty()) {
                return makeErrorOfAddedCategory(added, id, List.of(subject, second, third), maker);
            }
            ErrorCategory category = findCategory(type);
            if (!(id instanceof WordValue idWord)) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, id);
            }
            String errorId = idWord.canonical();
            refuseErrorCatalogueHasNot(
                    category, errorId, id, specAsWritten, fromObject);
            ErrorValue built = new ErrorValue(category, errorId, errorId, subject,
                    second, third, Optional.empty(), Optional.empty(),
                    new LinkedHashMap<>());
            built.write("type", WordValue.of(((WordValue) type).spelling()));
            built.write("id", WordValue.of(idWord.spelling()));
            return maker.speakHere(built);
        }

        private ErrorValue makeErrorOfAddedCategory(
                WordValue type, Value id, List<Optional<Value>> arguments, Maker maker) {

            String errorId = id instanceof WordValue named ? named.canonical() : "message";
            ErrorValue built = maker.speakHere(new ErrorValue(ErrorCategory.USER, errorId, errorId,
                    arguments.get(0), arguments.get(1), arguments.get(2),
                    Optional.empty(), Optional.empty(), new LinkedHashMap<>()));
            Map<String, Value> category = built.wording().findCategory(type.canonical())
                    .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, type));
            if (!(id instanceof WordValue idWord) || !category.containsKey(errorId)) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, id);
            }
            if (!(category.get("code") instanceof IntegerValue base)) {
                return maker.speakHere(ErrorValue.of(ErrorCategory.INTERNAL,
                        "invalid-error", "the error's category has no code"));
            }
            List<String> entries = new ArrayList<>(category.keySet());
            built.write("code", IntegerValue.of(
                    base.magnitude() + entries.indexOf(errorId) - entries.indexOf("type") - 1));
            built.write("type", WordValue.of(type.spelling()));
            built.write("id", WordValue.of(idWord.spelling()));
            return built;
        }

        private ErrorCategory findCategory(Value type) {
            return Optional.of(type)
                    .filter(WordValue.class::isInstance)
                    .flatMap(word -> ErrorCategory.findCategoryNamed(((WordValue) word).canonical()))
                    .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, type));
        }

        private void refuseErrorCatalogueHasNot(
                ErrorCategory category, String errorId, Value asWritten, Value spec,
                boolean fromObject) {

            if (!ErrorCatalogue.listIdsIn(category.spelling()).contains(errorId)) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, asWritten);
            }
            if (!fromObject && ErrorCatalogue.findCodeFor(category.spelling(), errorId)
                    < ErrorCatalogue.LOWEST_CODE_ENTRY_HAS) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, spec);
            }
        }
    }

    @Override
    public Optional<Context> fieldsAsContext() {
        Context fields = Context.root();
        for (String name : fieldNames()) {
            fields.register(name, readField(name).orElseGet(NoneValue::none));
        }
        return Optional.of(fields);
    }

    @Override
    public boolean isEqualTo(Value other, Sameness how) {
        return other instanceof ErrorValue theirs
                && isEqualAs(theirs, (ours, yours) -> ours.isEqualTo(yours, how));
    }

    public boolean isEqualAs(ErrorValue other, BiPredicate<ObjectValue, ObjectValue> agree) {
        return other.writtenFields == writtenFields || agree.test(asObject(), other.asObject());
    }

    private ObjectValue asObject() {
        return new ObjectValue(fieldsAsContext().orElseThrow());
    }

    public List<String> fieldNames() {
        List<String> names = new ArrayList<>(FIELDS);
        writtenFields.keySet().stream()
                .filter(name -> !FIELDS.contains(name))
                .forEach(names::add);
        return names;
    }

    private void addField(String spelling, Value value) {
        writtenFields.put(spelling, value);
    }

    private Optional<String> findSpelling(String field) {
        String asked = WordValue.of(field).canonical();
        return fieldNames().stream()
                .filter(name -> WordValue.of(name).canonical().equals(asked))
                .findFirst();
    }

    @Override
    public Value trim(Trimming trimming) {
        trimming.refuseEveryRefinementOnFields();
        return new ObjectValue(fieldsAsContext().orElseThrow().withoutFieldsHoldingNothing());
    }

    @Override
    public boolean declaresField(String field) {
        return findSpelling(field).isPresent();
    }

    @Override
    public Value reflect(AnyWordValue field) {
        return switch (field.canonical()) {
            case "body" -> fieldsAsContext().orElseThrow().setWordsAndValuesOnLines();
            case "words" -> BlockValue.of(fieldNames().stream()
                    .<Value>map(WordValue::of).collect(Lists.snapshot()));
            case "values" -> BlockValue.of(fieldNames().stream()
                    .map(name -> readField(name).orElseGet(NoneValue::none)).collect(Lists.snapshot()));
            case "spec", "title" -> NoneValue.none();
            default -> throw Raised.cannotUse(this, field.spelling());
        };
    }

    @Override
    public Value copy(boolean deeply, Set<Datatype> kinds) {
        Map<String, Value> fields = new LinkedHashMap<>();
        for (String name : fieldNames()) {
            readField(name).ifPresent(held ->
                    fields.put(name, held.copyAsMember(deeply, kinds)));
        }
        return new ErrorValue(category, errorId, message, subject, secondArgument,
                thirdArgument, near, whereChain, fields, wording);
    }

    public ErrorValue speakWith(ErrorWording catalogue) {
        return new ErrorValue(category, errorId, message, subject,
                secondArgument, thirdArgument, near, whereChain, writtenFields, catalogue);
    }

    public static ErrorValue of(ErrorCategory category, String errorId, String message) {
        return new ErrorValue(category, errorId, message,
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), new LinkedHashMap<>());
    }

    /** The same, naming what the failure was about. */
    public static ErrorValue of(
            ErrorCategory category, String errorId, String message, Value subject) {
        return new ErrorValue(category, errorId, message,
                Optional.of(subject), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), new LinkedHashMap<>());
    }

    /**
     * The same, naming two things rather than one.
     *
     * <p>Several of Rebol's catalogue entries word a failure with exactly two:
     * {@code expect-val: [{expected} :arg1 {not} :arg2]} and
     * {@code bad-field-set: [{cannot set} :arg1 {field to} :arg2 {datatype}]}.
     * Building those through the three-argument form would put a none in ARG3
     * where the entry has nothing at all.
     */
    public static ErrorValue of(
            ErrorCategory category, String errorId, String message,
            Value first, Value second) {

        return new ErrorValue(category, errorId, message,
                Optional.of(first), Optional.of(second), Optional.empty(),
                Optional.empty(), Optional.empty(), new LinkedHashMap<>());
    }

    /**
     * An error carrying all three of the arguments its catalogue entry names.
     *
     * <p>Rebol's catalogue words each failure with up to three of them, and a
     * script reads them by name: EXPECT-ARG is
     * {@code [:arg1 {does not allow} :arg3 {for its} :arg2 {argument}]}, so
     * arg1 is the function, arg2 the parameter and arg3 the datatype. Rebol's
     * own suite asserts on arg3 directly, which is why the three cannot all
     * live in the message.
     */
    public static ErrorValue of(
            ErrorCategory category, String errorId, String message,
            Value first, Value second, Value third) {

        return new ErrorValue(category, errorId, message,
                Optional.of(first), Optional.of(second), Optional.of(third),
                Optional.empty(), Optional.empty(), new LinkedHashMap<>());
    }

    /**
     * The fields WORDS-OF reports, in the order it reports them.
     *
     * <p>Fixed and ordered because code walks the result. TYPE and ID are
     * words rather than strings, so they compare with a lit-word --
     * {@code e/id = 'expect-arg} is the idiom Rebol's own suite is
     * written in, and it fails silently against strings.
     */
    public static final List<String> FIELDS = List.of(
            "code", "type", "id", "arg1", "arg2", "arg3", "near", "where");

    /**
     * A field written over the top of the derived one.
     *
     * <p>An error is an object and an object is shared, so this writes through
     * every name holding it. The map is the shared part, held the way a block
     * holds its storage: the record is a value and what it points at is not.
     *
     * <p>Refuses a field the frame has not got, which is {@code PE_BAD_SELECT}
     * in {@code PD_Object} and reads as {@code invalid-path} to a script.
     */
    public void write(String name, Value value) {
        writtenFields.put(findSpelling(name).orElseThrow(() -> new IllegalArgumentException(
                "an error has no field called " + name)), value);
    }

    /**
     * What one field holds, or empty when the error has no such field.
     *
     * <p>What was written over the top comes first, because an error is an
     * object and a field somebody set is the field.
     *
     * <p>ARG1 carries whatever the failure was about -- the word that had
     * no value, the function that refused an argument -- and is none when
     * the failure had nothing to name. ARG2 and ARG3 carry the rest of what
     * the catalogue entry words, and are none for the failures that name only
     * one thing.
     *
     * <p>All three used to be read out of the message, with ARG2 and ARG3
     * always none. That made `e/arg3 = integer!` false for every expect-arg,
     * which is an assertion Rebol's own suite makes.
     */
    public Optional<Value> readField(String name) {
        if (writtenFields.containsKey(name)) {
            return Optional.of(writtenFields.get(name));
        }
        return switch (name) {
            case "code" ->
                    Optional.of(IntegerValue.of(numberCode()));
            case "type" -> Optional.of(WordValue.of(reportTypeWord()));
            case "id" -> Optional.of(WordValue.of(errorId));
            case "arg1" -> Optional.of(subject.orElseGet(NoneValue::none));
            case "arg2" -> Optional.of(secondArgument.orElseGet(NoneValue::none));
            case "arg3" -> Optional.of(thirdArgument.orElseGet(NoneValue::none));
            case "near" -> Optional.of(near.orElseGet(NoneValue::none));
            case "where" -> Optional.of(whereChain.orElseGet(NoneValue::none));
            default -> findSpelling(name).map(writtenFields::get);
        };
    }

    private long numberCode() {
        int fromCatalogue = ErrorCatalogue.findCodeFor(
                category.name().charAt(0) + category.name().substring(1).toLowerCase(
                        Locale.ROOT),
                errorId);
        if (fromCatalogue > 0) {
            return fromCatalogue;
        }
        return switch (category) {
            case NOTE -> 100;
            case SYNTAX -> 200;
            case SCRIPT -> 300;
            case MATH -> 400;
            case ACCESS -> 500;
            case COMMAND -> 600;
            case USER -> 800;
            case INTERNAL -> 900;
            case THROW -> 0;
        };
    }

    private String reportTypeWord() {
        if (writtenFields.get("type") instanceof AnyWordValue written) {
            return written.spelling();
        }
        String spelling = category.spelling();
        return Character.toUpperCase(spelling.charAt(0)) + spelling.substring(1);
    }

    private static final int SHOWN_LOCATION_LIMIT = 60;

    /**
     * The four lines FORM writes: the type and the message, then the chain of
     * calls and the location when there are any.
     *
     * <p>{@code Mold_Error} writes them in that order, each followed by a
     * newline, and leaves out a line whose field is none. The words come from
     * the catalogue rather than from here, so a script that changes an
     * argument changes the message.
     */
    public String formAsRebolDoes() {
        StringBuilder written = new StringBuilder("\n** ")
                .append(reportTypeWord())
                .append(" error: ")
                .append(readCataloguesMessage())
                .append('\n');
        readField("where").filter(said -> !(said instanceof NoneValue)).ifPresent(chain ->
                written.append("** Where: ").append(Molder.form(chain)).append('\n'));
        readField("near").filter(said -> !(said instanceof NoneValue)).ifPresent(where ->
                written.append("** Near: ").append(showLocation(where)).append('\n'));
        return written.toString();
    }

    private String readCataloguesMessage() {
        return wording.wordId(reportTypeWord(), errorId)
                .map(this::writeMessageFrom)
                .orElseGet(this::fallBackToPlainWords);
    }

    private String fallBackToPlainWords() {
        return rebolsCatalogueNamesIt() ? ErrorWording.NOTHING_IN_CATALOGUE : message;
    }

    private boolean rebolsCatalogueNamesIt() {
        return ErrorCatalogue.listIdsIn(category.spelling()).contains(errorId);
    }

    private String writeMessageFrom(Value said) {
        if (!(said instanceof AnyBlockValue words)) {
            return Molder.form(said);
        }
        StringBuilder built = new StringBuilder();
        for (Value item : words.remaining()) {
            if (built.length() != 0 && built.charAt(built.length() - 1) != '\n') {
                built.append(' ');
            }
            built.append(nameFieldOrItem(item));
        }
        return built.toString();
    }

    private String nameFieldOrItem(Value item) {
        if (item instanceof AnyWordValue word) {
            Optional<Value> held = readField(word.canonical());
            if (held.isPresent()) {
                return Molder.mold(held.get());
            }
        }
        return Molder.form(item);
    }

    private static String showLocation(Value where) {
        if (where instanceof StringValue text) {
            return text.text();
        }
        if (!(where instanceof AnyBlockValue fragment)) {
            return Molder.mold(where);
        }
        StringBuilder built = new StringBuilder();
        for (Value item : fragment.remaining()) {
            if (built.length() > SHOWN_LOCATION_LIMIT) {
                break;
            }
            if (built.length() != 0) {
                built.append(' ');
            }
            built.append(Molder.mold(item));
        }
        return built.length() > SHOWN_LOCATION_LIMIT
                ? built.substring(0, SHOWN_LOCATION_LIMIT) + "..."
                : built.toString();
    }

    public static ErrorValue makeScriptError(String errorId, String message) {
        return of(ErrorCategory.SCRIPT, errorId, message);
    }

    public static ErrorValue makeMathError(String errorId, String message) {
        return of(ErrorCategory.MATH, errorId, message);
    }

    public static ErrorValue makeSyntaxError(String errorId, String message) {
        return of(ErrorCategory.SYNTAX, errorId, message);
    }

    /**
     * The same error, carrying the block fragment it came from.
     *
     * <p>The written fields carry over by reference rather than being copied,
     * because this is the same error rather than another like it: an error
     * that picked up its NEAR on the way out must not lose an id somebody set.
     */
    public ErrorValue placeNear(Value fragment) {
        return new ErrorValue(category, errorId, message, subject,
                secondArgument, thirdArgument, Optional.of(fragment), whereChain,
                writtenFields, wording);
    }

    /**
     * The same error, carrying the chain of names it was raised through.
     *
     * <p>A block, innermost first, as R3 answers: {@code 1 / 0} inside a
     * function F gives {@code [/ f try ...]}.
     */
    public ErrorValue traceThrough(Value chain) {
        return new ErrorValue(category, errorId, message, subject,
                secondArgument, thirdArgument, near, Optional.of(chain),
                writtenFields, wording);
    }

    public ErrorValue raisedAsItStands() {
        return whereChain.isPresent() ? this : traceThrough(NoneValue.none());
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    @Override
    public String toString() {
        return "** " + category.spelling() + " error: " + message;
    }
}
