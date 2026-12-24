package org.jebol.domain.value;

import org.jebol.domain.value.StructSpec.StructField;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Arrays;

/**
 * A C-shaped record: named fields laid over a run of bytes.
 *
 * <p>Three things, which is what {@code REBSTU} is. The layout says what the
 * bytes mean, the bytes are shared, and the offset says where in them this
 * struct starts. A field of struct type answers a value with the same bytes
 * and a further offset, so {@code s/pos/x: 22} reaches the parent's bytes and
 * {@code a1: s/a/1} keeps seeing what the parent writes.
 *
 * <p>Reading a field that was declared with a count gives a vector for the
 * numeric types and a block for the rest, while reflecting the same field
 * gives a block either way. That asymmetry is Rebol's:
 * {@code Get_Struct_Field_Value} builds a vector and
 * {@code Get_Struct_Reflect} builds a block, from the same bytes.
 */
public record StructValue(StructSpec spec, StructData data, int offset) implements Value {

    @Override
    public boolean isEqualTo(Value other, Sameness how) {
        return other instanceof StructValue theirs && holdsSameAs(theirs);
    }


    @Override
    public Value make(Value spec, Maker maker) {
        return maker.makeStructFrom(this, spec);
    }

    public static final Datatype TYPE = new StructDatatype();

    private static final class StructDatatype extends Datatype {

        StructDatatype() {
            super("struct");
        }

        @Override
        public Value makeFrom(Value spec, Maker maker) {
            if (!(spec instanceof BlockValue given)) {
                throw refuse(spec);
            }
            StructSpec laidOut = layOutBy(given, maker);
            return allocateWithinHost(() -> StructValue.of(laidOut));
        }

        @Override
        public Value convert(Value value, Maker maker) {
            return makeFrom(value, maker);
        }

        @Override
        public Value construct(List<Value> contents, Construction construction) {
            Value made = construction.make(this,
                    construction.readStructLayout(Lists.first(contents)));
            if (made instanceof StructValue struct && contents.size() > 1
                    && (contents.get(1) instanceof BlockValue || contents.get(1) instanceof BinaryValue)) {
                struct.startWith(contents.get(1));
            }
            return made;
        }

        private StructSpec layOutBy(AnyBlockValue layout, Maker maker) {
            try {
                StructSpec laidOut = StructSpec.of(layout, maker.structLayouts());
                maker.structLayouts().remember(laidOut);
                return laidOut;
            } catch (StructLayoutRefused refused) {
                throw Raised.of(refused.malconstructed()
                        ? EvaluationFailure.MALCONSTRUCT
                        : EvaluationFailure.INVALID_ARG, refused.offending());
            }
        }
    }

    public static StructValue of(StructSpec spec) {
        return new StructValue(spec, new StructData(spec.countBytesReached()), 0);
    }

    /** How many bytes this struct occupies, which is what LENGTH? answers. */
    public int size() {
        return spec.size();
    }

    public byte[] octets() {
        return data.readBytesFrom(offset, spec.size());
    }

    public Optional<StructField> findFieldCalled(String name) {
        return spec.findFieldCalled(name);
    }

    /** Where one element of a field starts in the shared bytes. */
    public int addressOf(StructField field, int element) {
        return offset + field.offset() + element * field.type().size();
    }

    /**
     * One element of one field, as a script sees it.
     *
     * <p>A word field holding zero is none rather than a word with no
     * spelling, and so is a live-value field nothing has been written to.
     * That is {@code get_scalar} testing {@code *(REBINT *)data == 0} before
     * it builds either.
     */
    public Value elementAt(StructField field, int element) {
        int at = addressOf(field, element);
        return switch (field.type()) {
            case StructFieldType.Numeric number ->
                    number.kind().read(data.readNumberAt(at, number.kind()));
            case StructFieldType.NamedWord ignored ->
                    data.liveValueAt(at).orElseGet(NoneValue::none);
            case StructFieldType.LiveValue ignored ->
                    data.liveValueAt(at).orElseGet(NoneValue::none);
            case StructFieldType.Nested inside ->
                    new StructValue(inside.spec(), data, at);
        };
    }

    /**
     * A whole field, which is a vector, a block or one value.
     *
     * <p>The C reaches for a vector whenever the field's type has a vector
     * equivalent, and falls back to a block for words, live values and nested
     * structs -- none of which a vector can hold.
     */
    public Value valueOf(StructField field) {
        if (!field.isArray()) {
            return elementAt(field, 0);
        }
        if (field.type() instanceof StructFieldType.Numeric(VectorKind kind)) {
            long[] stored = new long[field.dimension()];
            for (int element = 0; element < stored.length; element++) {
                stored[element] = data.readNumberAt(addressOf(field, element), kind);
            }
            return VectorValue.hold(kind, stored);
        }
        return BlockValue.of(readElementsFrom(field));
    }

    /** Every element of a field, whatever its type, as a plain list. */
    public List<Value> readElementsFrom(StructField field) {
        List<Value> found = new ArrayList<>(field.dimension());
        for (int element = 0; element < field.dimension(); element++) {
            found.add(elementAt(field, element));
        }
        return found;
    }

    /**
     * What reflection shows for one field: a block when there is more than
     * one of it, and the value itself otherwise.
     *
     * <p>{@code Get_Struct_Reflect} tests {@code field->dimension > 1} rather
     * than the array flag the reader sets, so a field declared
     * {@code [uint8! [1]]} reflects as a bare number while reading it through
     * a path gives a vector of one.
     */
    public Value reflectedValue(StructField field) {
        return field.dimension() > 1
                ? BlockValue.of(readElementsFrom(field))
                : elementAt(field, 0);
    }

    /**
     * One element of one field, written, which is {@code assign_scalar}.
     *
     * <p>The C checks the written value's datatype against the field's before
     * it touches the bytes: a decimal and an integer are both accepted by any
     * numeric field and converted, a word only by a word field, a struct only
     * by a struct field of the same shape, and a block only by a struct field,
     * where it initialises the inner struct rather than being stored.
     *
     * @throws StructLayoutRefused when the value cannot go in this field
     */
    public void writeElement(StructField field, int element, Value written) {
        int at = addressOf(field, element);
        switch (field.type()) {
            case StructFieldType.LiveValue ignored -> data.putLiveValueAt(at, written);
            case StructFieldType.NamedWord ignored -> {
                if (!(written instanceof WordValue word)) {
                    throw refuseType(written);
                }
                data.putLiveValueAt(at, word);
            }
            case StructFieldType.Numeric number -> {
                data.writeNumberAt(at, number.kind(), narrowFor(number.kind(), written));
            }
            case StructFieldType.Nested inside -> writeInnerStruct(inside, at, written);
        }
    }

    private static long narrowFor(VectorKind kind, Value written) {
        return switch (written) {
            case IntegerValue whole -> kind.encodeForStorage(whole);
            case DecimalValue fraction when !kind.measures() -> kind.encodeForStorage(
                    IntegerValue.of(VectorKind.cutToUnsignedWholeNumber(fraction.quantity())));
            case DecimalValue fraction -> kind.encodeForStorage(fraction);
            default -> throw refuseType(written);
        };
    }

    private void writeInnerStruct(StructFieldType.Nested inside, int at, Value written) {
        StructValue there = new StructValue(inside.spec(), data, at);
        if (written instanceof BlockValue initial) {
            there.startWith(initial);
            return;
        }
        if (written instanceof StructValue given
                && inside.spec().describesSameBytesAs(given.spec())) {
            data.write(at, given.octets(), inside.spec().size());
            return;
        }
        throw written instanceof StructValue
                ? Raised.of(EvaluationFailure.INVALID_ARG, written)
                : refuseType(written);
    }

    private static Raised refuseType(Value written) {
        return Raised.of(EvaluationFailure.INVALID_TYPE, written.datatype());
    }

    /**
     * A whole field written at once, which is {@code init_field}.
     *
     * <p>More than one of something needs a block of exactly that many, and
     * the test is on the count rather than on whether a count was written, so
     * a field declared {@code [uint8! [1]]} takes a bare number here.
     */
    public void writeField(StructField field, Value written) {
        if (field.dimension() <= 1) {
            writeElement(field, 0, written);
            return;
        }
        writeElementsFrom(field, written);
    }

    public void assignField(StructField field, Value written) {
        if (!field.isArray()) {
            writeElement(field, 0, written);
            return;
        }
        if (written instanceof VectorValue given) {
            writeWholeArrayFrom(field, given);
            return;
        }
        writeElementsFrom(field, written);
    }

    private void writeElementsFrom(StructField field, Value written) {
        if (!(written instanceof BlockValue given)
                || given.lengthFromHere() != field.dimension()) {
            throw StructLayoutRefused.refuseField(written,
                    "the field " + field.name() + " holds " + field.dimension()
                            + " values and takes a block of exactly that many");
        }
        for (int element = 0; element < field.dimension(); element++) {
            writeElement(field, element, given.storage().at(element + 1));
        }
    }

    private void writeWholeArrayFrom(StructField field, VectorValue given) {
        boolean isHeldAsBytes = switch (field.type()) {
            case StructFieldType.Numeric ignored -> true;
            case StructFieldType.Nested inside -> !inside.spec().holdsLiveValue();
            case StructFieldType.NamedWord ignored -> false;
            case StructFieldType.LiveValue ignored -> false;
        };
        if (!isHeldAsBytes
                || given.lengthFromHere() != field.dimension()
                || given.storage().kind().bytes() != field.type().size()) {
            throw StructLayoutRefused.refuseField(given,
                    "the field " + field.name() + " takes " + field.dimension()
                            + " values of its own width and this vector is not that");
        }
        data.write(addressOf(field, 0), given.readOctetsFromHere(), (int) field.width());
    }

    /**
     * The fields a block sets, which is {@code init_fields}.
     *
     * <p>Two shapes, told apart by whether the block opens with a set-word.
     * Named form takes pairs and refuses a name no field has; positional form
     * walks the fields in order and stops when the block runs out, which is
     * how {@code make proto! [10]} sets the first field and leaves the rest.
     */
    public void startWith(Value given) {
        if (given instanceof BinaryValue octets) {
            if (octets.lengthFromHere() < size()) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, given);
            }
            changeFrom(octets.readBytesFromHere());
            return;
        }
        try {
            initialiseFrom((AnyBlockValue) given);
        } catch (StructLayoutRefused refused) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, refused.offending());
        }
    }

    public void initialiseFrom(AnyBlockValue given) {
        List<Value> written = given.remaining();
        if (!written.isEmpty() && Lists.first(written) instanceof SetWordValue) {
            for (int at = 0; at < written.size(); at += 2) {
                if (at + 1 == written.size()) {
                    throw Raised.of(EvaluationFailure.NEED_VALUE, written.get(at));
                }
                if (!(written.get(at) instanceof AnyWordValue name)) {
                    throw StructLayoutRefused.refuseField(written.get(at),
                            "a named initialiser is a set-word and then a value");
                }
                writeField(spec.findFieldCalled(name.spelling()).orElseThrow(
                        () -> StructLayoutRefused.refuseField(name,
                                "this struct has no field called " + name.spelling())),
                        written.get(at + 1));
            }
            return;
        }
        for (int at = 0; at < spec.fields().size() && at < written.size(); at++) {
            writeField(spec.fields().get(at), written.get(at));
        }
    }

    /** CHANGE from a binary: as many of the bytes as both sides have. */
    public void changeFrom(byte[] given) {
        data.write(offset, given, Math.min(given.length, spec.size()));
    }

    /** CLEAR: zero the bytes and drop the values they stood for. */
    public void clear() {
        data.clearFrom(offset, spec.size());
    }

    /**
     * Whether a raw binary may be written over these bytes.
     *
     * <p>No, when anything inside holds a live REBOL value: the C keeps those
     * in the bytes themselves, so overwriting them would leave the interpreter
     * reading a value out of arbitrary data. It raises PROTECTED rather than
     * risking it, and does so for the whole struct when any struct nested
     * inside carries one.
     */
    public boolean acceptsRawBytes() {
        return !spec.holdsLiveValue();
    }

    /** WORDS-OF and KEYS-OF: the field names, in declaration order. */
    public List<Value> fieldNames() {
        return spec.fields().stream()
                .map(field -> (Value) WordValue.of(field.name())).collect(Lists.snapshot());
    }

    /** VALUES-OF: what each field currently holds. */
    public List<Value> fieldValues() {
        return spec.fields().stream().map(this::reflectedValue).collect(Lists.snapshot());
    }

    /** BODY-OF: the field names as set-words, each followed by its value. */
    public List<Value> readBody() {
        List<Value> written = new ArrayList<>();
        for (StructField field : spec.fields()) {
            written.add(SetWordValue.of(field.name()));
            written.add(reflectedValue(field));
        }
        return written;
    }

    public StructValue changeBy(Value given) {
        if (given instanceof BlockValue written) {
            startWith(written);
            return this;
        }
        if (!acceptsRawBytes()) {
            throw Raised.of(EvaluationFailure.PROTECTED);
        }
        if (!(given instanceof BinaryValue octets)) {
            throw Raised.of(EvaluationFailure.EXPECT_VAL, BinaryValue.TYPE, given.datatype());
        }
        changeFrom(octets.readBytesFromHere());
        return this;
    }

    @Override
    public Value reflect(AnyWordValue asked) {
        return switch (asked.canonical()) {
            case "spec" -> spec.declaration();
            case "words" -> BlockValue.of(fieldNames());
            case "values" -> BlockValue.of(fieldValues());
            case "body" -> BlockValue.of(readBody());
            default -> throw Raised.cannotUse(this, asked.spelling());
        };
    }

    /** COPY: the same layout over bytes of its own. */
    public StructValue separateCopy() {
        return new StructValue(spec,
                data.copyOf(offset, spec.size(), spec.countBytesReached()), 0);
    }

    /**
     * Whether another struct holds the same bytes under the same shape.
     *
     * <p>{@code CT_Struct} at the equality modes compares the layouts by their
     * field types and the data byte for byte, so two structs whose fields are
     * spelt differently are still equal.
     */
    public boolean holdsSameAs(StructValue other) {
        return spec.describesSameBytesAs(other.spec)
                && Arrays.equals(octets(), other.octets());
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    @Override
    public String toString() {
        return "make struct! " + spec.declaration();
    }
}
