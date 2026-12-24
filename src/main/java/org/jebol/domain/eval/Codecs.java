package org.jebol.domain.eval;

import org.jebol.domain.value.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class Codecs {

    public enum Action { IDENTIFY, DECODE, ENCODE }

    public record Answer(Kind kind, Value value, int error) {

        public enum Kind { ERROR, CHECK, BINARY, TEXT, IMAGE, SOUND, BLOCK, STRING }

        public static Answer checkAnswer(int error) {
            return new Answer(Kind.CHECK, LogicValue.of(error == 0), error);
        }

        static Answer string(Value text) {
            return new Answer(Kind.STRING, text, 0);
        }

        static Answer answerWithBlock(Value items) {
            return new Answer(Kind.BLOCK, items, 0);
        }

        public static Answer answerWithBinary(Value bytes) {
            return new Answer(Kind.BINARY, bytes, 0);
        }

        public static Answer answerNotAvailable() {
            return new Answer(Kind.ERROR, LogicValue.answerNo(), NOT_AVAILABLE);
        }
    }

    private static final int NOT_AVAILABLE = 1;

    private static final int YES = 0;

    private static final int NO = 1;

    static List<String> registered() {
        List<String> names = new ArrayList<>(List.of("text", "markup"));
        for (OptionalCodec each : OptionalCodecsFound.found()) {
            names.add(each.codecName());
        }
        return List.copyOf(names);
    }

    public Answer run(String codec, Action action, Value data) {
        return switch (codec) {
            case "text" -> text(action, data);
            case "markup" -> handleMarkup(action, data);
            default -> runOptional(codec, action, data);
        };
    }

    private Answer runOptional(String codec, Action action, Value data) {
        for (OptionalCodec each : OptionalCodecsFound.found()) {
            if (each.codecName().equals(codec)) {
                return each.run(action, data);
            }
        }
        return Answer.answerNotAvailable();
    }

    private Answer text(Action action, Value data) {
        return switch (action) {
            case IDENTIFY -> Answer.checkAnswer(YES);
            case DECODE -> decodeText(binaryAsBytes(data));
            case ENCODE -> Answer.answerWithBinary(BinaryValue.of());
        };
    }

    private Answer decodeText(byte[] bytes) {
        return switch (UtfStringDecoder.decode(bytes, 0)) {
            case UtfStringDecoder.Text decoded ->
                    Answer.string(StringValue.of(decoded.text().replace("\r\n", "\n").replace('\r', '\n')));
            case UtfStringDecoder.Refused refused -> Answer.answerNotAvailable();
        };
    }

    private Answer handleMarkup(Action action, Value data) {
        return switch (action) {
            case IDENTIFY -> Answer.checkAnswer(NO);
            case DECODE -> Answer.answerWithBlock(BlockValue.of(
                    new MarkupReader(binaryAsBytes(data)).readParts()));
            case ENCODE -> Answer.answerNotAvailable();
        };
    }

    private byte[] binaryAsBytes(Value data) {
        BinaryValue binary = (BinaryValue) data;
        byte[] bytes = new byte[binary.lengthFromHere()];
        for (int at = 0; at < bytes.length; at++) {
            bytes[at] = (byte) binary.storage().at(binary.index() + at);
        }
        return bytes;
    }
}
