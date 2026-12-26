package dev.jebol.domain.value;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * A struct's layout: which fields it has, how wide each is, and where each
 * one sits in the bytes.
 *
 * <p>{@code Prepare_Struct} walks the declaration block and builds this once.
 * Fields are packed with no alignment padding at all -- the C accumulates
 * {@code size * dimension} into a running offset and never rounds it up --
 * which is why {@code [id [uint16!] pos [struct! pair8!]]} is four bytes and
 * not six.
 *
 * <p>A field declared {@code [struct! some-name]} names a layout registered
 * earlier, so building a spec needs a way to look one up. That is the
 * resolver: the catalogue lives in the SYSTEM object and the value layer must
 * not reach for it.
 */
public record StructSpec(AnyBlockValue declaration, List<StructField> fields, int size) {

    /**
     * One field: what it holds, how many of them, and where they start.
     *
     * @param isArray whether the declaration wrote a count at all. The C keeps
     *                {@code array} as its own flag rather than testing the
     *                dimension, and {@code [uint8! [1]]} sets the flag while
     *                leaving the dimension at one. Reading such a field gives
     *                a vector of one rather than a bare number, so the flag
     *                has to be kept apart from the count.
     */
    public record StructField(String name, StructFieldType type, int dimension,
            boolean isArray, int offset) {

        /** How many bytes the whole field takes, all elements together. */
        public long width() {
            return type.size() * Integer.toUnsignedLong(dimension);
        }
    }

    /** Where a {@code [struct! name]} field finds the layout it names. */
    public interface LayoutRegistry extends Function<Value, Optional<AnyBlockValue>> {

        default void remember(StructSpec layout) {
        }
    }

    public long identifier() {
        return Integer.toUnsignedLong(declaration.hashCode());
    }

    /**
     * The layout a declaration block describes.
     *
     * @throws StructLayoutRefused when the block declares no struct
     */
    public static StructSpec of(AnyBlockValue declaration, LayoutRegistry registry) {
        List<Value> written = declaration.remaining();
        int at = 0;
        while (at < written.size() && written.get(at) instanceof StringValue) {
            at++;
        }
        if (at < written.size() && written.get(at) instanceof BlockValue) {
            at++;
        }
        requireWordBlockPairs(written.subList(at, written.size()));
        List<StructField> fields = new ArrayList<>();
        List<Value> settled = new ArrayList<>();
        written.subList(0, at).forEach(title -> settled.add(copyOfTitle(title)));
        long offset = 0;
        while (at < written.size()) {
            WordValue name = (WordValue) written.get(at);
            AnyBlockValue declared = (AnyBlockValue) written.get(at + 1);
            StructField field = layOutFieldNamed(name.spelling(), declared, (int) offset, registry);
            fields.add(field);
            settled.add(name);
            settled.add(withTypeNameSettledButInnerStructLeftAsWritten(
                    declared, field));
            offset = requireWithinLimit(offset + field.width());
            at += 2;
            while (at < written.size() && written.get(at) instanceof StringValue) {
                settled.add(copyOfTitle(written.get(at)));
                at++;
            }
        }
        if (fields.isEmpty()) {
            throw StructLayoutRefused.refuseShape(declaration,
                    "a struct with no fields is not allowed");
        }
        if (offset > MOST_BYTES_ALLOCATED) {
            throw Raised.of(EvaluationFailure.NO_MEMORY);
        }
        return new StructSpec(putFieldsOnLines(BlockValue.of(settled)), List.copyOf(fields), (int) offset);
    }

    private static final long MOST_BYTES_ALLOCATED = Integer.MAX_VALUE - 47L;

    private static final long MOST_BYTES_COUNTED = 0xFFFF_FFFFL;

    private static long requireWithinLimit(long offset) {
        if (offset > MOST_BYTES_COUNTED) {
            throw Raised.of(EvaluationFailure.SIZE_LIMIT, UnsetValue.unset());
        }
        return offset;
    }

    int countBytesReached() {
        int reached = size;
        for (StructField field : fields) {
            reached = Math.max(reached, field.offset() + field.type().countBytesReached());
        }
        return reached;
    }

    private static BlockValue putFieldsOnLines(BlockValue settled) {
        for (int at = 1; at <= settled.storageLength(); at++) {
            if (settled.storage().at(at) instanceof WordValue) {
                settled.storage().setLineBreakAt(at, true);
            }
        }
        return settled;
    }

    private static Value copyOfTitle(Value title) {
        return title.copyAsMember(true, Copying.CODE_DATATYPES);
    }

    private static void requireWordBlockPairs(List<Value> written) {
        int at = 0;
        while (at < written.size()) {
            if (!(written.get(at) instanceof WordValue)
                    || at + 1 >= written.size()
                    || !(written.get(at + 1) instanceof BlockValue)) {
                throw StructLayoutRefused.refuseShape(written.get(at),
                        "a struct field is a word and then a block");
            }
            at += 2;
            while (at < written.size() && written.get(at) instanceof StringValue) {
                at++;
            }
        }
    }

    private static AnyBlockValue withTypeNameSettledButInnerStructLeftAsWritten(
            AnyBlockValue declared, StructField field) {
        if (field.type() instanceof StructFieldType.Nested) {
            return declared;
        }
        List<Value> written = new ArrayList<>(declared.remaining());
        written.set(0, WordValue.of(field.type().spelling()));
        return BlockValue.of(written);
    }

    private static StructField layOutFieldNamed(String name, AnyBlockValue declared,
                                                int offset, LayoutRegistry registry) {
        List<Value> written = declared.remaining();
        if (written.isEmpty() || !(Lists.first(written) instanceof WordValue typeWord)) {
            throw StructLayoutRefused.refuseField(declared,
                    "the field " + name + " names no type");
        }
        int at = 1;
        StructFieldType type;
        if (typeWord.canonical().equals("struct!")) {
            type = new StructFieldType.Nested(
                    layOutInside(name, declared, registry));
            at = 2;
        } else {
            type = readScalarNamed(name, declared, typeWord.canonical());
        }
        int dimension = 1;
        boolean declaredAsArray = false;
        if (at < written.size() && written.get(at) instanceof BlockValue howMany) {
            List<Value> counted = howMany.remaining();
            if (counted.isEmpty() || !(Lists.first(counted) instanceof IntegerValue(long magnitude))) {
                throw StructLayoutRefused.refuseField(declared,
                        "the field " + name + " says how many of itself there are "
                                + "with something that is not a whole number");
            }
            dimension = (int) magnitude;
            declaredAsArray = true;
            at++;
        }
        if (at != written.size()) {
            throw StructLayoutRefused.refuseField(declared,
                    "the field " + name + " carries something after its type");
        }
        return new StructField(name, type, dimension, declaredAsArray, offset);
    }

    private static StructSpec layOutInside(String name, AnyBlockValue declared,
                                           LayoutRegistry registry) {
        List<Value> written = declared.remaining();
        if (written.size() < 2) {
            throw StructLayoutRefused.refuseField(declared,
                    "the field " + name + " says struct! and then says which one");
        }
        Value which = written.get(1);
        if (which instanceof BlockValue inline) {
            return of(inline, registry);
        }
        if (which instanceof WordValue || which instanceof IntegerValue) {
            return of(registry.apply(which)
                    .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, which)),
                    registry);
        }
        throw StructLayoutRefused.refuseField(declared,
                "the field " + name + " names an inner struct by neither a layout "
                        + "nor a registered name");
    }

    private static StructFieldType readScalarNamed(String name, AnyBlockValue declared, String typeWord) {
        return switch (typeWord) {
            case "word!" -> new StructFieldType.NamedWord();
            case "rebval!" -> new StructFieldType.LiveValue();
            default -> new StructFieldType.Numeric(VectorKind.findKindNamed(typeWord)
                    .orElseThrow(() -> StructLayoutRefused.refuseField(declared,
                            "the field " + name + " names the type " + typeWord
                                    + ", which no struct field can be")));
        };
    }

    /** The field of this name, if there is one. */
    public Optional<StructField> findFieldCalled(String name) {
        return fields.stream()
                .filter(field -> field.name().equalsIgnoreCase(name))
                .findFirst();
    }

    /**
     * Whether anything in here holds a live REBOL value, however deep.
     *
     * <p>The C accumulates the flag upward -- {@code STRUCT_FLAGS(stu) |=
     * VAL_STRUCT_FLAGS(inner)} -- so a struct is protected from a raw binary
     * change when any struct inside it carries one.
     */
    public boolean holdsLiveValue() {
        return fields.stream().anyMatch(field -> switch (field.type()) {
            case StructFieldType.LiveValue ignored -> true;
            case StructFieldType.Nested inside -> inside.spec().holdsLiveValue();
            default -> false;
        });
    }

    /**
     * Whether two layouts describe the same bytes.
     *
     * <p>{@code same_fields} compares a hash built from each field's type and
     * dimension and nothing else, so two structs whose fields are named
     * differently are still equal. That is what makes
     * {@code (make struct! [a [u8!] b [u8!]]) = (make struct! [a [uint8!] b [uint8!]])}
     * true while {@code ==} on the same pair is false.
     */
    public boolean describesSameBytesAs(StructSpec other) {
        if (fields.size() != other.fields.size() || size != other.size) {
            return false;
        }
        for (int at = 0; at < fields.size(); at++) {
            StructField mine = fields.get(at);
            StructField theirs = other.fields.get(at);
            if (mine.dimension() != theirs.dimension()
                    || !isSameType(mine.type(), theirs.type())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isSameType(StructFieldType mine, StructFieldType theirs) {
        if (mine instanceof StructFieldType.Nested(StructSpec spec1)
                && theirs instanceof StructFieldType.Nested(StructSpec spec)) {
            return spec1.describesSameBytesAs(spec);
        }
        return mine.equals(theirs);
    }
}
