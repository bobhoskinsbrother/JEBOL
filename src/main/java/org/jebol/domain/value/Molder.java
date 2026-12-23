package org.jebol.domain.value;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Renders values back to source text.
 *
 * <p>{@link #mold} produces text the reader reads back as an equal value:
 * strings are quoted, files keep their percent, blocks keep their brackets.
 * {@link #form} produces text for a person: the same values with the
 * punctuation that only a reader needs taken away.
 *
 * <p>The round trip is what keeps code-as-data honest. A block that has been
 * printed and read again must behave as the original did, which is asserted
 * against the fourteen real programs rather than against generated input.
 */
public final class Molder {

    private static final boolean ALWAYS_MOLDED = true;

    private Molder() {
    }

    /**
     * As {@link #mold}, with an object written on one line.
     *
     * <p>What MOLD/FLAT asks for. It looked correct while the ordinary
     * mold was flat too, which is the way a wrong default hides a
     * missing refinement.
     */
    public static String moldFlat(Value value) {
        return flatten(() -> mold(value));
    }

    /**
     * Any mold at all, written on one line.
     *
     * <p>MOLD/FLAT is a flag rather than a way of molding, so it combines
     * with the others: {@code mold/flat/all} is the construct form on one
     * line, and choosing between the two -- which is what a chain of
     * conditionals picking one function did -- silently threw away whichever
     * refinement lost.
     */
    public static String flatten(Supplier<String> written) {
        return writeOnOneLine(written);
    }

    private static final ThreadLocal<Boolean> WRITING_ON_ONE_LINE =
            ThreadLocal.withInitial(() -> false);

    private static String writeOnOneLine(Supplier<String> written) {
        boolean was = WRITING_ON_ONE_LINE.get();
        WRITING_ON_ONE_LINE.set(true);
        try {
            return written.get();
        } finally {
            WRITING_ON_ONE_LINE.set(was);
        }
    }

    private static final int NO_LIMIT = -1;

    private static final ThreadLocal<Integer> AS_MUCH_AS_WAS_ASKED_FOR =
            ThreadLocal.withInitial(() -> NO_LIMIT);

    /** Molds no more than a stated number of characters, which is MOLD/PART. */
    public static String moldWithin(Value value, int characters,
            Function<Value, String> how) {
        int was = AS_MUCH_AS_WAS_ASKED_FOR.get();
        AS_MUCH_AS_WAS_ASKED_FOR.set(characters);
        try {
            String written = how.apply(value);
            return written.length() <= characters
                    ? written
                    : written.substring(0, characters);
        } finally {
            AS_MUCH_AS_WAS_ASKED_FOR.set(was);
        }
    }

    private static int countPixelsLimitAllows(int pixels, int alreadyWritten) {
        int limit = AS_MUCH_AS_WAS_ASKED_FOR.get();
        return limit == NO_LIMIT
                ? pixels
                : Math.min(pixels, Math.max(0, limit - alreadyWritten));
    }

    /** Source text that reads back as an equal value. */
    public static String mold(Value value) {
        return render(value, true);
    }

    private static int standsWithinNeverPastEndForBlockOrPath(
            RebolSeries series) {
        return series instanceof AnyBlockValue
                ? Math.min(series.index(), series.storageLength() + 1)
                : series.index();
    }

    /**
     * Source text that reads back including the series position, which plain
     * MOLD drops.
     *
     * <p>A series not at its head molds as the positioned construct form:
     * {@code mold/all next "123"} is {@code #[string! "123" 2]}, which LOAD
     * reads back as the string at its second character. Rebol's own suite
     * round-trips exactly that. A series already at its head, and anything
     * that is not a series, molds as it always does.
     */
    public static String moldAll(Value value) {
        return writeEverythingOut(() -> render(value, true));
    }

    private static Optional<String> writeAsConstruct(Value value) {
        return switch (value) {
            case VectorValue vector ->
                    Optional.of(writeAsVector(vector, 1, true, vector.index()));
            case HashValue hash -> Optional.of(writeHashAsConstruct(hash));
            case ImageValue picture -> Optional.empty();
            case TagValue tag when tag.storageLength() == 0 ->
                    Optional.of("#(tag! " + moldText("") + ")");
            case RebolSeries series when standsWithinNeverPastEndForBlockOrPath(series) > 1 ->
                    Optional.of("#(" + series.datatype().literalSpelling() + " "
                            + constructBodyOf(series) + " "
                            + (series instanceof AnyStringValue text
                                    ? text.utf8Position()
                                    : standsWithinNeverPastEndForBlockOrPath(series)) + ")");
            default -> Optional.empty();
        };
    }

    private static String writeHashAsConstruct(HashValue hash) {
        String items = itemsBeforeEnd(hash.remaining()).stream()
                .map(Molder::mold)
                .collect(Collectors.joining(" "));
        int position = standsWithinNeverPastEndForBlockOrPath(hash);
        return "#(hash! [" + items + "]" + (position > 1 ? " " + position : "") + ")";
    }

    static final ThreadLocal<Boolean> WRITING_EVERYTHING_OUT =
            ThreadLocal.withInitial(() -> false);

    private static String writeEverythingOut(Supplier<String> written) {
        boolean was = WRITING_EVERYTHING_OUT.get();
        WRITING_EVERYTHING_OUT.set(true);
        try {
            return written.get();
        } finally {
            WRITING_EVERYTHING_OUT.set(was);
        }
    }

    private static String constructBodyOf(RebolSeries series) {
        return switch (series) {
            case AnyStringValue text -> moldText(text.head().text());
            case AnyBlockValue block -> "[" + itemsBeforeEnd(block.head().remaining()).stream()
                    .map(Molder::mold).collect(Collectors.joining(" ")) + "]";
            default -> mold(series.head());
        };
    }

    /** Text for a person: strings unquoted, blocks without their brackets. */
    public static String form(Value value) {
        return render(value, false);
    }

    /**
     * A block's items as source text, without the enclosing brackets. REBOL's
     * {@code mold/only}.
     *
     * <p>This is what round-trips a whole script: the reader hands back a
     * block holding the source's values, and molding that block would add a
     * layer of brackets the source never had.
     */
    public static String moldOnly(AnyBlockValue block) {
        return IS_RENDERING.get()
                ? renderLined(block, true, WITH_NO_BRACKETS)
                : startRendering(() -> renderLined(block, true, WITH_NO_BRACKETS));
    }

    private static final boolean BETWEEN_BRACKETS = true;

    private static final boolean WITH_NO_BRACKETS = false;

    private static final ThreadLocal<Set<Object>> ALREADY_INSIDE =
            ThreadLocal.withInitial(() -> Collections.newSetFromMap(
                    new IdentityHashMap<>()));

    private static final ThreadLocal<Boolean> IS_RENDERING = ThreadLocal.withInitial(() -> false);

    private static String render(Value value, boolean forReading) {
        return IS_RENDERING.get()
                ? renderNested(value, forReading)
                : startRendering(() -> renderNested(value, forReading));
    }

    private static String startRendering(Supplier<String> written) {
        IS_RENDERING.set(true);
        try {
            return written.get();
        } catch (RuntimeException | Error unfinished) {
            LINED_DEPTH.set(0);
            ALREADY_INSIDE.get().clear();
            BEING_RENDERED.get().clear();
            throw unfinished;
        } finally {
            IS_RENDERING.set(false);
        }
    }

    private static String renderNested(Value value, boolean forReading) {
        if (forReading && WRITING_EVERYTHING_OUT.get()) {
            Optional<String> construct = writeAsConstruct(value);
            if (construct.isPresent()) {
                return construct.orElseThrow();
            }
        }
        Object nesting = nestingKey(value);
        if (nesting != null) {
            if (!ALREADY_INSIDE.get().add(nesting)) {
                return markAsAlreadyInsideItself(value);
            }
            String rendered = renderOne(value, forReading);
            ALREADY_INSIDE.get().remove(nesting);
            return rendered;
        }
        return renderOne(value, forReading);
    }

    private static String markAsAlreadyInsideItself(Value value) {
        return switch (value) {
            case MapValue ignored -> "#[...]";
            case ObjectValue ignored -> openFor(ObjectValue.TYPE) + "[...]";
            case AnyBlockValue block -> block.moldedWhenAlreadyInsideItself();
            default -> "...";
        };
    }

    private static Object nestingKey(Value value) {
        return switch (value) {
            case AnyBlockValue block -> block.storage();
            case MapValue map -> map;
            case ObjectValue object -> object.context();
            default -> null;
        };
    }

    private static String renderOne(Value value, boolean forReading) {
        return switch (value) {
            case UnsetValue ignored -> forReading ? "#(unset)" : "";
            case EndValue ignored -> forReading ? "#(end)" : "";
            case NoneValue ignored -> forReading ? "_" : "none";
            case LogicValue logic -> renderLogic(logic.truth(), forReading);
            case IntegerValue integer -> Long.toString(integer.magnitude());
            case AnyDecimalValue decimal -> renderDecimal(decimal);
            case MoneyValue money -> renderMoney(money);
            case CharacterValue character -> forReading
                    ? "#\"" + escape(character.toString()) + "\""
                    : character.toString();
            case PairValue pair -> moldHalf(pair.x()) + "x" + moldHalf(pair.y());
            case EventValue event -> renderEvent(event);
            case HandleValue handle -> "#(handle! " + handle.typeName() + moldInside(handle) + ")";
            case TupleValue tuple -> tuple.toString();
            case TimeValue time -> time.toString();
            case DateValue date -> WRITING_EVERYTHING_OUT.get()
                    ? date.writeInIsoForm()
                    : date.toString();
            case AnyStringValue string -> forReading ? string.mold() : string.form();
            case BinaryValue binary -> renderBinary(binary, forReading);
            case ImageValue image -> renderImage(image, forReading);
            case GobValue gob -> renderGob(gob, forReading);
            case VectorValue vector -> writeAsVector(
                    vector, vector.index(), forReading, 1);
            case AnyBlockValue block -> renderBlock(block, forReading);
            case AnyWordValue word -> forReading ? word.mold() : word.form();
            case Datatype datatype -> forReading
                    ? "#(" + datatype.literalSpelling() + ")"
                    : datatype.literalSpelling();
            case TypesetValue typeset -> renderTypeset(typeset, forReading);
            case NativeValue built -> renderNative(built);
            case DefinedFunctionValue function -> renderFunction(function, forReading);
            case OperatorValue operator -> renderOperator(operator);
            case MapValue map -> renderMap(map, forReading);
            case BitsetValue bitset -> "#(bitset! "
                    + (bitset.isComplemented() ? "not " : "")
                    + moldBytes(bitset.octets()) + ")";
            case ObjectValue object -> renderObject(object, ObjectValue.TYPE, forReading);
            case PortValue port -> renderObject(
                    new ObjectValue(port.context()), PortValue.TYPE, forReading);
            case ModuleValue module -> renderObject(
                    new ObjectValue(module.context()), ModuleValue.TYPE, forReading);
            case TaskValue task -> renderObject(
                    new ObjectValue(task.context()), TaskValue.TYPE, ALWAYS_MOLDED);
            case ErrorValue error -> renderError(error, forReading);
            case StructValue struct -> renderStruct(struct, forReading);
            case UtypeValue ignored -> renderUtype(forReading);
            case JavaObjectValue host -> "#[java-object! " + host.className() + "]";
        };
    }

    private static String renderLogic(boolean truth, boolean forReading) {
        if (!forReading) {
            return Boolean.toString(truth);
        }
        return truth ? "#(true)" : "#(false)";
    }

    private static String renderTypeset(TypesetValue typeset, boolean forReading) {
        String names = listNamesInTypeset(typeset);
        if (!forReading) {
            return names;
        }
        return WRITING_EVERYTHING_OUT.get()
                ? "#(typeset! [" + names + "])"
                : "make typeset! [" + names + "]";
    }

    private static String renderUtype(boolean forReading) {
        if (!forReading) {
            return "?utype!?";
        }
        return WRITING_EVERYTHING_OUT.get() ? "#(utype!)" : "utype!";
    }

    private static String renderStruct(StructValue struct, boolean forReading) {
        String layout = WRITING_EVERYTHING_OUT.get()
                ? writePairsOverLines(struct.spec().declaration().remaining())
                : Long.toString(struct.spec().identifier());
        return "#(struct! " + layout + " "
                + writePairsOverLines(struct.readBody()) + ")";
    }

    private static String writePairsOverLines(List<Value> pairs) {
        if (WRITING_ON_ONE_LINE.get()) {
            return "[" + pairs.stream().map(each -> render(each, true))
                    .collect(Collectors.joining(" ")) + "]";
        }
        int outer = LINED_DEPTH.get();
        String lines = stepOneLevelIn(() -> {
            StringBuilder written = new StringBuilder();
            for (int at = 0; at + 1 < pairs.size(); at += 2) {
                written.append(indentLineAsDeepAsWeAre())
                        .append(render(pairs.get(at), true))
                        .append(' ')
                        .append(render(pairs.get(at + 1), true));
            }
            return written.toString();
        });
        return "[" + lines + "\n" + ONE_INDENT.repeat(outer) + "]";
    }

    private static final int SIGNIFICANT_DIGITS = 15;

    private static final int SMALLEST_PLAIN_EXPONENT = -6;

    private static String renderDecimal(AnyDecimalValue decimal) {
        double quantity = decimal.quantity();
        return decimal instanceof PercentValue && hasDigits(quantity)
                ? renderPercent(quantity) + "%"
                : renderDouble(quantity);
    }

    private static final int PERCENT_MOVES_POINT_THIS_FAR = 2;

    private static String renderPercent(double quantity) {
        int digits = WRITING_EVERYTHING_OUT.get()
                ? EVERY_DIGIT_DOUBLE_HAS
                : SIGNIFICANT_DIGITS;
        if (quantity == 0.0) {
            return 1 / quantity < 0 ? "-0" : "0";
        }
        BigDecimal rounded = new BigDecimal(quantity)
                .round(new MathContext(digits))
                .stripTrailingZeros()
                .movePointRight(PERCENT_MOVES_POINT_THIS_FAR);
        return renderRounded(rounded, digits, MINIMAL);
    }

    private static boolean hasDigits(double quantity) {
        return !Double.isNaN(quantity) && !Double.isInfinite(quantity);
    }

    private static final int PAIR_HALF_DIGITS = SIGNIFICANT_DIGITS / 2;

    /**
     * A pair's half prints as a whole number when it is one, so 1x2 reads
     * back as 1x2 rather than as 1.0x2.0. This is the only place where a
     * decimal drops its point, and it is why the halves being decimals at
     * all is invisible until you take one out.
     *
     * <p>{@code Emit_Decimal} is passed {@code DEC_MOLD_MINIMAL} for a pair,
     * which is what drops the point, and seven digits rather than fifteen.
     * So {@code 2147483647x1} molds as {@code 2.147484e9x1}: the half holds
     * 2147483648 and only seven of its digits are shown.
     *
     * <p>A negative zero keeps its sign, because the sign is written from the
     * value rather than from the digits. That is how
     * {@code -32767x-32767 % -32767} molds as {@code -0x-0} while still
     * being equal to {@code 0x0}.
     */
    public static String moldHalf(double half) {
        return renderDouble(half, WRITING_EVERYTHING_OUT.get()
                ? EVERY_DIGIT_FLOAT_HAS
                : PAIR_HALF_DIGITS, MINIMAL);
    }

    private static final boolean MINIMAL = true;

    private static final boolean KEEPS_ITS_POINT = false;

    private static final int EVERY_DIGIT_DOUBLE_HAS = 17;

    private static final int EVERY_DIGIT_FLOAT_HAS = 8;

    private static String renderDouble(double quantity) {
        return renderDouble(quantity, WRITING_EVERYTHING_OUT.get()
                ? EVERY_DIGIT_DOUBLE_HAS
                : SIGNIFICANT_DIGITS, KEEPS_ITS_POINT);
    }

    private static String renderDouble(double quantity, int digits, boolean minimal) {
        if (Double.isNaN(quantity)) {
            return "1.#NaN";
        }
        if (Double.isInfinite(quantity)) {
            return quantity > 0 ? "1.#INF" : "-1.#INF";
        }
        if (quantity == 0.0) {
            String zero = 1 / quantity < 0 ? "-0" : "0";
            return minimal ? zero : zero + ".0";
        }

        return renderRounded(new BigDecimal(quantity)
                .round(new MathContext(digits))
                .stripTrailingZeros(), digits, minimal);
    }

    private static String renderRounded(
            BigDecimal rounded, int digits, boolean minimal) {

        int exponent = rounded.precision() - rounded.scale() - 1;
        return exponent < SMALLEST_PLAIN_EXPONENT || exponent > digits - 1
                ? withExponent(rounded, exponent, minimal)
                : pointAsWanted(rounded.toPlainString(), minimal);
    }

    private static String withExponent(
            BigDecimal rounded, int exponent, boolean minimal) {

        BigDecimal mantissa = rounded.movePointLeft(exponent).stripTrailingZeros();
        return pointAsWanted(mantissa.toPlainString(), minimal) + "e" + exponent;
    }

    private static String pointAsWanted(String rendered, boolean minimal) {
        return minimal
                ? trimTrailingZero(withPointDecimalNeverLoses(rendered))
                : withPointDecimalNeverLoses(rendered);
    }

    private static String withPointDecimalNeverLoses(String rendered) {
        return rendered.indexOf('.') >= 0 ? rendered : rendered + ".0";
    }

    private static String trimTrailingZero(String rendered) {
        return rendered.endsWith(".0")
                ? rendered.substring(0, rendered.length() - 2)
                : rendered;
    }

    private static String renderMoney(MoneyValue money) {
        return money.asDeci().write(money.currency().orElse("$"));
    }

    private static String renderMap(MapValue map, boolean forReading) {
        if (!forReading) {
            return formPairs(map);
        }
        boolean asConstruct = WRITING_EVERYTHING_OUT.get();
        String opens = asConstruct ? "#(map! [" : "#[";
        String shuts = asConstruct ? "])" : "]";
        if (map.pairCount() == 0) {
            return opens + shuts;
        }
        boolean onSeparateLines = !WRITING_ON_ONE_LINE.get();
        List<Value> flat = map.flatten();
        String pairs = stepOneLevelIn(() -> {
            StringBuilder written = new StringBuilder();
            for (int at = 0; at < flat.size(); at += 2) {
                if (onSeparateLines) {
                    written.append(indentLineAsDeepAsWeAre());
                } else if (at > 0) {
                    written.append(' ');
                }
                written.append(render(flat.get(at), forReading))
                        .append(' ')
                        .append(render(flat.get(at + 1), forReading));
            }
            return written.toString();
        });
        return opens + pairs
                + (onSeparateLines ? indentLineAsDeepAsWeAre() : "") + shuts;
    }

    private static String formPairs(MapValue map) {
        List<Value> flat = map.flatten();
        StringBuilder written = new StringBuilder();
        for (int at = 0; at < flat.size(); at += 2) {
            if (at > 0) {
                written.append('\n');
            }
            written.append(render(flat.get(at), true))
                    .append(' ')
                    .append(render(flat.get(at + 1), true));
        }
        return written.toString();
    }

    private static String escapeInBraces(String text, boolean bracesAreUnbalanced) {
        StringBuilder escaped = new StringBuilder();
        text.codePoints().forEach(codepoint -> {
            switch (codepoint) {
                case '\n', '"' -> escaped.appendCodePoint(codepoint);
                case '{', '}' -> escaped.append(
                        bracesAreUnbalanced ? "^" + (char) codepoint : (char) codepoint);
                default -> escaped.append(escapeCodepoint(codepoint));
            }
        });
        return escaped.toString();
    }

    private static boolean hasBalancedBraces(String text) {
        int open = 0;
        for (int at = 0; at < text.length(); at++) {
            if (text.charAt(at) == '{') {
                open++;
            } else if (text.charAt(at) == '}' && --open < 0) {
                return false;
            }
        }
        return open == 0;
    }

    private static final int LONGEST_QUOTED = 50;

    static String moldText(String text) {
        String deciding = asFarAsLimitLooks(text);
        long newlines = deciding.chars().filter(each -> each == '\n').count();
        boolean quoted = deciding.indexOf('"') < 0
                && newlines < 3
                && deciding.codePointCount(0, deciding.length()) <= LONGEST_QUOTED;
        return quoted
                ? "\"" + escape(text) + "\""
                : "{" + escapeInBraces(text, !hasBalancedBraces(text)) + "}";
    }

    private static String asFarAsLimitLooks(String text) {
        int limit = AS_MUCH_AS_WAS_ASKED_FOR.get();
        if (limit == NO_LIMIT) {
            return text;
        }
        int reaching = Math.max(0, limit - 1);
        return reaching >= text.codePointCount(0, text.length())
                ? text
                : text.substring(0, text.offsetByCodePoints(0, reaching));
    }

    private static String escape(String text) {
        StringBuilder escaped = new StringBuilder(text.length());
        text.codePoints().forEach(
                codepoint -> escaped.append(escapeCodepoint(codepoint)));
        return escaped.toString();
    }

    private static String escapeCodepoint(int codepoint) {
        if (codepoint == 0x1E || (codepoint >= 0x7F && codepoint <= 0x9F)) {
            return "^(" + String.format("%02X", codepoint) + ")";
        }
        return switch (codepoint) {
            case '\t' -> "^-";
            case '\n' -> "^/";
            case '"' -> "^\"";
            case '^' -> "^^";
            default -> codepoint < 0x20
                    ? "^" + (char) (codepoint + 0x40)
                    : new String(Character.toChars(codepoint));
        };
    }

    private static String hexText(byte[] octets) {
        StringBuilder hex = new StringBuilder(octets.length * 2);
        for (byte octet : octets) {
            appendOctetAsHex(hex, octet & 0xFF);
        }
        return hex.toString();
    }

    private static void appendOctetAsHex(StringBuilder into, int octet) {
        into.append(HEX_DIGITS.charAt(octet >> 4 & 0xF)).append(HEX_DIGITS.charAt(octet & 0xF));
    }

    private static final String HEX_DIGITS = "0123456789ABCDEF";

    private static final int PIXELS_TO_LINE = 10;

    private static String renderImage(ImageValue image, boolean forReading) {
        String size = image.storage().wide() + "x" + image.storage().high();
        boolean asConstruct = WRITING_EVERYTHING_OUT.get();
        ImageValue shown = asConstruct ? image.head() : image;
        String opens = asConstruct ? "#(image! " : "make image! [";
        String shuts = asConstruct ? moldedPosition(image) + ")" : "]";
        int pixels = countPixelsLimitAllows(
                shown.lengthFromHere(), opens.length() + size.length() + " #{".length());
        if (pixels == 0) {
            return opens + size + " #{}" + shuts;
        }
        boolean brokenIntoLines =
                pixels >= PIXELS_TO_LINE && !WRITING_ON_ONE_LINE.get();
        StringBuilder colours = new StringBuilder();
        StringBuilder alphas = new StringBuilder();
        for (int pixel = 1; pixel <= pixels; pixel++) {
            if (brokenIntoLines && (pixel - 1) % PIXELS_TO_LINE == 0) {
                colours.append("\n");
                alphas.append("\n");
            }
            int[] channels = shown.readPixelAt(pixel);
            appendOctetAsHex(colours, channels[0]);
            appendOctetAsHex(colours, channels[1]);
            appendOctetAsHex(colours, channels[2]);
            appendOctetAsHex(alphas, channels[3]);
        }
        String closing = brokenIntoLines ? "\n}" : "}";
        return opens + size + " #{" + colours
                + (shown.storage().hasAlpha() ? closing + " #{" + alphas : "")
                + closing + shuts;
    }

    private static String moldedPosition(RebolSeries series) {
        return series.index() > 1 ? " " + series.index() : "";
    }

    private static String renderBinary(BinaryValue binary, boolean forReading) {
        int whole = binary.lengthFromHere();
        byte[] octets = new byte[forReading ? countBytesLimitAllows(whole) : whole];
        for (int offset = 0; offset < octets.length; offset++) {
            octets[offset] = (byte) binary.storage().at(binary.index() + offset);
        }
        return forReading ? moldBytes(octets) : hexText(octets);
    }

    private static int countBytesLimitAllows(int bytes) {
        int limit = AS_MUCH_AS_WAS_ASKED_FOR.get();
        return limit == NO_LIMIT ? bytes : Math.min(bytes, Math.max(0, limit));
    }

    private static final ThreadLocal<Integer> BINARY_BASE =
            ThreadLocal.withInitial(() -> 16);

    /** Molds binaries in the base the system object currently names. */
    public static String writeBinariesInBase(int base, Supplier<String> written) {
        int was = BINARY_BASE.get();
        BINARY_BASE.set(base);
        try {
            return written.get();
        } finally {
            BINARY_BASE.set(was);
        }
    }

    private static String moldBytes(byte[] whole) {
        byte[] octets = Arrays.copyOf(whole,
                countBytesLimitAllows(whole.length));
        boolean canBreakLines = !WRITING_ON_ONE_LINE.get();
        return switch (BINARY_BASE.get()) {
            case 2 -> "2#{" + writeBase2Digits(
                    octets, canBreakLines) + "}";
            case 64 -> "64#{" + writeBase64Digits(octets, canBreakLines) + "}";
            default -> "#{" + writeBase16Digits(octets, canBreakLines) + "}";
        };
    }

    private static final int BYTES_TO_HEX_LINE = 32;

    private static final int BYTES_TO_BINARY_LINE = 8;

    private static final int BYTES_TO_BASE_SIXTY_FOUR_LINE = 48;

    private static final int BYTES_TO_BASE_SIXTY_FOUR_LINE_BREAK = 64;

    private static String breakIntoRuns(String digits, int digitsToRun) {
        StringBuilder written = new StringBuilder("\n");
        for (int at = 0; at < digits.length(); at += digitsToRun) {
            int stops = Math.min(at + digitsToRun, digits.length());
            written.append(digits, at, stops);
            if (stops - at == digitsToRun) {
                written.append("\n");
            }
        }
        return written.toString();
    }

    private static String writeBase16Digits(byte[] octets, boolean canBreakLines) {
        String digits = hexText(octets);
        return canBreakLines && octets.length > BYTES_TO_HEX_LINE
                ? breakIntoRuns(digits, BYTES_TO_HEX_LINE * 2)
                : digits;
    }

    private static String writeBase2Digits(
            byte[] octets, boolean canBreakLines) {
        StringBuilder digits = new StringBuilder();
        for (byte octet : octets) {
            for (int bit = 7; bit >= 0; bit--) {
                digits.append(octet >> bit & 1);
            }
        }
        if (octets.length == BYTES_TO_BINARY_LINE) {
            digits.setLength(digits.length() - 1);
        }
        return canBreakLines && octets.length > BYTES_TO_BINARY_LINE
                ? breakIntoRuns(digits.toString(), BYTES_TO_BINARY_LINE * 8)
                : digits.toString();
    }

    private static final String BASE_SIXTY_FOUR_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

    private static String writeBase64Digits(byte[] octets, boolean canBreakLines) {
        boolean brokenIntoLines =
                canBreakLines && octets.length > BYTES_TO_BASE_SIXTY_FOUR_LINE_BREAK;
        int wholeGroups = octets.length / 3;
        StringBuilder digits = new StringBuilder(
                brokenIntoLines && 4 * (wholeGroups - 1) > 64 ? "\n" : "");
        for (int at = 0; at < wholeGroups * 3; at += 3) {
            appendSextets(digits, octets, at, 3);
            if (brokenIntoLines
                    && (at + 3) % BYTES_TO_BASE_SIXTY_FOUR_LINE == 0) {
                digits.append("\n");
            }
        }
        int leftOver = octets.length % 3;
        if (leftOver != 0) {
            appendSextets(digits, octets, wholeGroups * 3, leftOver);
        }
        return digits.toString();
    }

    private static void appendSextets(StringBuilder digits, byte[] octets,
            int at, int bytes) {
        int held = 0;
        for (int offset = 0; offset < 3; offset++) {
            held <<= 8;
            held |= offset < bytes ? octets[at + offset] & 0xFF : 0;
        }
        for (int sextet = 0; sextet < 4; sextet++) {
            digits.append(sextet <= bytes
                    ? BASE_SIXTY_FOUR_ALPHABET.charAt(held >> 18 - sextet * 6 & 0x3F)
                    : '=');
        }
    }

    private static final ThreadLocal<Integer> LINED_DEPTH =
            ThreadLocal.withInitial(() -> 0);

    private static final String ONE_INDENT = "    ";

    private static String indentLineAsDeepAsWeAre() {
        return "\n" + ONE_INDENT.repeat(LINED_DEPTH.get());
    }

    private static String stepOneLevelIn(Supplier<String> written) {
        LINED_DEPTH.set(LINED_DEPTH.get() + 1);
        String rendered = written.get();
        LINED_DEPTH.set(LINED_DEPTH.get() - 1);
        return rendered;
    }

    private static final int NUMBERS_TO_LINE = 10;

    private static String writeAsVector(VectorValue vector, int from,
                                        boolean forReading, int positionToName) {
        List<String> numbers = new ArrayList<>();
        for (int at = from; at <= vector.storageLength(); at++) {
            numbers.add(render(vector.readItemAt(at), forReading));
        }
        if (!forReading) {
            return String.join(" ", numbers);
        }
        int outer = LINED_DEPTH.get();
        boolean overLine = numbers.size() > NUMBERS_TO_LINE && !WRITING_ON_ONE_LINE.get();
        StringBuilder out = new StringBuilder("#(")
                .append(vector.kind().spelling()).append(" [");
        if (overLine) {
            out.append('\n').append(ONE_INDENT.repeat(outer + 1));
        }
        for (int at = 0; at < numbers.size(); at++) {
            out.append(numbers.get(at));
            if (at + 1 == numbers.size()) {
                continue;
            }
            if (overLine && (at + 1) % NUMBERS_TO_LINE == 0) {
                out.append('\n').append(ONE_INDENT.repeat(outer + 1));
            } else {
                out.append(' ');
            }
        }
        if (overLine) {
            out.append('\n').append(ONE_INDENT.repeat(outer));
        }
        out.append(']');
        if (positionToName > 1) {
            out.append(' ').append(positionToName);
        }
        return out.append(')').toString();
    }

    private static String renderLined(AnyBlockValue block, boolean forReading,
                                      boolean betweenBrackets) {
        boolean canBreakLines = !WRITING_ON_ONE_LINE.get();
        StringBuilder out = new StringBuilder(
                betweenBrackets ? block.opensWith() : "");
        int outer = LINED_DEPTH.get();
        boolean steppedIn = false;
        boolean somethingWritten = false;
        List<Value> items = itemsBeforeEnd(block.remaining());
        for (int at = 0; at < items.size(); at++) {
            if (block.storage().breaksLineAt(block.index() + at)
                    && canBreakLines && (betweenBrackets || somethingWritten)) {
                if (!steppedIn && !somethingWritten) {
                    steppedIn = true;
                    LINED_DEPTH.set(LINED_DEPTH.get() + 1);
                }
                out.append('\n').append(ONE_INDENT.repeat(LINED_DEPTH.get()));
            } else if (at > 0) {
                out.append(' ');
            }
            somethingWritten = true;
            out.append(render(items.get(at), forReading));
        }
        LINED_DEPTH.set(outer);
        if (!betweenBrackets) {
            return out.toString();
        }
        if (canBreakLines && steppedIn) {
            out.append('\n').append(ONE_INDENT.repeat(outer));
        }
        return out.append(block.closesWith()).toString();
    }

    private static List<Value> itemsBeforeEnd(List<Value> items) {
        int end = 0;
        while (end < items.size() && !(items.get(end) instanceof EndValue)) {
            end++;
        }
        return items.subList(0, end);
    }

    private static String renderBlock(AnyBlockValue block, boolean forReading) {
        if (forReading && block.moldsInBrackets()) {
            return renderLined(block, forReading, BETWEEN_BRACKETS);
        }
        String items = joinWithSpacesExceptAfterLines(block.remaining().stream()
                .map(item -> render(item, forReading)).collect(Lists.snapshot()));
        if (!forReading && block.moldsInBrackets()) {
            return items;
        }
        return block instanceof AnyPathValue path
                ? joinPath(path, path.markBefore(forReading), path.markAfter(forReading))
                : "[" + items + "]";
    }

    private static String joinWithSpacesExceptAfterLines(List<String> items) {
        StringBuilder written = new StringBuilder();
        for (int at = 0; at < items.size(); at++) {
            written.append(items.get(at));
            if (at + 1 < items.size()
                    && (written.length() == 0 || written.charAt(written.length() - 1) != '\n')) {
                written.append(' ');
            }
        }
        return written.toString();
    }

    private static String joinPath(AnyBlockValue path, String prefix, String suffix) {
        List<Value> segments = path.remaining();
        if (segments.isEmpty() && !WRITING_EVERYTHING_OUT.get()) {
            return "";
        }
        if (cannotReadBackAsPath(path, segments)) {
            return writeEverythingOut(() -> "#("
                    + path.datatype().literalSpelling() + " ["
                    + segments.stream().map(Molder::mold).collect(Collectors.joining(" "))
                    + "])");
        }
        return prefix + segments.stream()
                .map(Molder::mold)
                .collect(Collectors.joining("/")) + suffix;
    }

    private static boolean cannotReadBackAsPath(AnyBlockValue path, List<Value> segments) {
        return segments.isEmpty()
                || path.storageLength() <= 1
                || !(Lists.first(segments) instanceof WordValue);
    }

    private static String moldInside(HandleValue handle) {
        return handle.payload() instanceof JavaObjectValue carried
                && carried.held().filter(MoldedInsideHandle.class::isInstance).isPresent()
                ? " " + ((MoldedInsideHandle) carried.held().get()).moldInsideHandle()
                : "";
    }

    private static String renderEvent(EventValue event) {
        boolean onSeparateLines = !WRITING_ON_ONE_LINE.get();
        List<Value> spec = event.moldSpec();
        String fields = stepOneLevelIn(() -> {
            StringBuilder written = new StringBuilder();
            for (int at = 0; at < spec.size(); at++) {
                boolean opensField = spec.get(at) instanceof SetWordValue;
                if (onSeparateLines && opensField) {
                    written.append(indentLineAsDeepAsWeAre());
                } else if (at > 0) {
                    written.append(' ');
                }
                Value shown = spec.get(at);
                boolean quoted = shown instanceof WordValue;
                written.append(quoted ? "'" : "").append(render(shown, ALWAYS_MOLDED));
            }
            return written.toString();
        });
        return openFor(EventValue.TYPE) + "[" + fields
                + (onSeparateLines ? indentLineAsDeepAsWeAre() : "")
                + "]" + closedAfterTypeName();
    }

    private static String renderNative(NativeValue built) {
        return built.ownSpec()
                .map(spec -> openFor(built.datatype()) + "[" + mold(spec.head()) + "]" + closedAfterTypeName())
                .orElseGet(() -> "#[native! " + built.nativeName() + "]");
    }

    private static String renderOperator(OperatorValue operator) {
        return switch (operator.underlying()) {
            case NativeValue built when built.ownSpec().isPresent() ->
                    openFor(OperatorValue.TYPE) + "[" + mold(built.ownSpec().orElseThrow().head()) + "]"
                            + closedAfterTypeName();
            case DefinedFunctionValue function -> openFor(OperatorValue.TYPE) + "["
                    + mold(function.spec().head()) + mold(function.body().head()) + "]" + closedAfterTypeName();
            default -> "#[op! " + operator.operatorName() + "]";
        };
    }

    private static String renderFunction(DefinedFunctionValue function, boolean forReading) {
        return openFor(function.datatype()) + "["
                + mold(function.spec().head())
                + mold(function.body().head())
                + "]" + closedAfterTypeName();
    }

    private static String renderGob(GobValue gob, boolean forReading) {
        StringBuilder built = new StringBuilder(openFor(GobValue.TYPE)).append('[');
        List<Value> spec = gob.storage().moldSpec();
        for (int at = 0; at < spec.size(); at++) {
            if (at > 0) {
                built.append(' ');
            }
            built.append(render(spec.get(at), forReading));
        }
        return built.append(']').append(closedAfterTypeName()).toString();
    }

    private static final ThreadLocal<Set<Context>> BEING_RENDERED =
            ThreadLocal.withInitial(LinkedHashSet::new);

    private static String renderField(Value value, boolean forReading) {
        return value instanceof WordValue word
                && !WRITING_EVERYTHING_OUT.get()
                ? "'" + render(value, forReading)
                : render(value, forReading);
    }

    private static String renderObject(
            ObjectValue object, Datatype naming, boolean forReading) {

        Set<Context> enclosing = BEING_RENDERED.get();
        if (!enclosing.add(object.context())) {
            return openFor(naming) + "[...]";
        }
        String rendered = forReading
                ? openFor(naming) + "["
                        + moldFields(listFieldsOutsideSelf(object).collect(
                                Collectors.toMap(ContextSlot::spelling,
                                        ContextSlot::value,
                                        (older, newer) -> newer,
                                        LinkedHashMap::new)))
                        + "]" + closedAfterTypeName()
                : formFields(object);
        enclosing.remove(object.context());
        return rendered;
    }

    private static String openFor(Datatype datatype) {
        return (WRITING_EVERYTHING_OUT.get() ? "#(" : "make ")
                + datatype.literalSpelling() + " ";
    }

    private static String closedAfterTypeName() {
        return WRITING_EVERYTHING_OUT.get() ? ")" : "";
    }

    private static String renderError(ErrorValue error, boolean forReading) {
        if (!forReading) {
            return error.formAsRebolDoes();
        }
        Map<String, Value> fields = new LinkedHashMap<>();
        for (String name : ErrorValue.FIELDS) {
            fields.put(name, error.readField(name).orElseGet(NoneValue::none));
        }
        return openFor(ErrorValue.TYPE) + "[" + moldFields(fields) + "]"
                + closedAfterTypeName();
    }

    private static String listNamesInTypeset(TypesetValue typeset) {
        return typeset.members().stream()
                .sorted()
                .map(Datatype::literalSpelling)
                .collect(Collectors.joining(" "));
    }

    private static String moldFields(Map<String, Value> fields) {
        boolean onSeparateLines = !WRITING_ON_ONE_LINE.get();
        String written = stepOneLevelIn(() -> {
            StringBuilder out = new StringBuilder();
            for (Map.Entry<String, Value> field : fields.entrySet()) {
                if (onSeparateLines) {
                    out.append(indentLineAsDeepAsWeAre());
                } else if (out.length() != 0) {
                    out.append(' ');
                }
                out.append(field.getKey()).append(": ")
                        .append(renderField(field.getValue(), true));
            }
            return out.toString();
        });
        return written + (onSeparateLines ? indentLineAsDeepAsWeAre() : "");
    }

    private static String formFields(ObjectValue object) {
        return listFieldsOutsideSelf(object)
                .map(slot -> slot.spelling() + ": " + renderField(slot.value(), true))
                .collect(Collectors.joining("\n"));
    }

    private static Stream<ContextSlot> listFieldsOutsideSelf(
            ObjectValue object) {
        return object.context().slots().stream();
    }
}
