package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.CharacterSetPort;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.TagValue;
import dev.jebol.domain.value.WordValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.AnyWordValue;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class IconvNative extends EncodingNative {

    private static final String UTF8 = "UTF-8";

    private static final String REPLACEMENT_CHARACTER = "\uFFFD";

    public IconvNative(Encodings encodings) {
        super(encodings);
    }

    @Override
    public String nativeName() {
        return "iconv";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("data", Set.of(BinaryValue.TYPE)),
                Parameter.of("codepage", acceptCodepage()),
                Parameter.belongTo("to", "target", acceptCodepage()));
    }

    private Set<Datatype> acceptCodepage() {
        return Set.of(WordValue.TYPE, IntegerValue.TYPE, TagValue.TYPE, StringValue.TYPE);
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("to");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            CharacterSetPort characterSets = evaluator.ports().characterSets();
            byte[] octets = ((BinaryValue) arguments.get(0)).octetsFromHere();
            MarkedText source = MarkedText.of(octets, findCharacterSetFor(arguments.get(1), characterSets));
            String text = characterSets.decode(source.octets(), source.characterSet());
            if (text.contains(REPLACEMENT_CHARACTER)
                    && !Arrays.equals(characterSets.encode(text, source.characterSet()), source.octets())) {
                throw Raised.of(EvaluationFailure.INVALID_DATA, arguments.get(0));
            }
            return refinementArgument("to", 0, arguments, refinements)
                    .<Value>map(asked -> {
                        String into = encodings.canonicalCharacterSetName(spell(asked));
                        return into.equalsIgnoreCase(UTF8)
                                ? StringValue.of(text)
                                : encodeWithoutLoss(text, findCharacterSetFor(asked, characterSets),
                                        characterSets, arguments.get(0));
                    })
                    .orElseGet(() -> StringValue.of(text));
        };
    }

    private static BinaryValue encodeWithoutLoss(
            String text, String target, CharacterSetPort characterSets, Value data) {
        Optional<ByteOrder> order = ByteOrder.leftOpenBy(target);
        String written = order.map(ByteOrder::littleEndianName).orElse(target);
        byte[] encoded = characterSets.encode(text, written);
        if (!characterSets.decode(encoded, written).equals(text)) {
            throw Raised.of(EvaluationFailure.INVALID_DATA, data);
        }
        return BinaryValue.ofBytes(order.map(open -> open.markLittleEndian(encoded)).orElse(encoded));
    }

    private enum ByteOrder {
        UTF_16("UTF-16", new byte[] {(byte) 0xFF, (byte) 0xFE}, new byte[] {(byte) 0xFE, (byte) 0xFF}),
        UTF_32("UTF-32", new byte[] {(byte) 0xFF, (byte) 0xFE, 0, 0}, new byte[] {0, 0, (byte) 0xFE, (byte) 0xFF});

        private final String characterSet;
        private final byte[] littleEndianMark;
        private final byte[] bigEndianMark;

        ByteOrder(String characterSet, byte[] littleEndianMark, byte[] bigEndianMark) {
            this.characterSet = characterSet;
            this.littleEndianMark = littleEndianMark;
            this.bigEndianMark = bigEndianMark;
        }

        static Optional<ByteOrder> leftOpenBy(String characterSet) {
            return Arrays.stream(values())
                    .filter(each -> each.characterSet.equalsIgnoreCase(characterSet))
                    .findFirst();
        }

        String littleEndianName() {
            return characterSet + "LE";
        }

        MarkedText readMark(byte[] octets) {
            if (startsWith(octets, bigEndianMark)) {
                return new MarkedText(withoutMark(octets), characterSet + "BE");
            }
            return new MarkedText(
                    startsWith(octets, littleEndianMark) ? withoutMark(octets) : octets, littleEndianName());
        }

        byte[] markLittleEndian(byte[] encoded) {
            byte[] marked = Arrays.copyOf(littleEndianMark, littleEndianMark.length + encoded.length);
            System.arraycopy(encoded, 0, marked, littleEndianMark.length, encoded.length);
            return marked;
        }

        private byte[] withoutMark(byte[] octets) {
            return Arrays.copyOfRange(octets, littleEndianMark.length, octets.length);
        }

        private static boolean startsWith(byte[] octets, byte[] mark) {
            return octets.length >= mark.length
                    && Arrays.equals(octets, 0, mark.length, mark, 0, mark.length);
        }
    }

    private record MarkedText(byte[] octets, String characterSet) {

        static MarkedText of(byte[] octets, String characterSet) {
            return ByteOrder.leftOpenBy(characterSet)
                    .map(order -> order.readMark(octets))
                    .orElseGet(() -> new MarkedText(octets, characterSet));
        }
    }

    private String findCharacterSetFor(Value asked, CharacterSetPort characterSets) {
        String name = encodings.canonicalCharacterSetName(spell(asked));
        if (!characterSets.has(name)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
        }
        return name;
    }

    private static String spell(Value asked) {
        return switch (asked) {
            case AnyWordValue word -> word.canonical();
            case AnyStringValue text -> text.text();
            default -> Molder.form(asked);
        };
    }
}
