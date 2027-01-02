package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Arithmetic;
import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.read.Transcoder;
import dev.jebol.domain.value.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class TranscodeNative extends DefaultNative {

    private static final long FIRST_LINE = 1;
    private static final char ZERO_THAT_ENDS_SOURCE = '\0';
    private static final String CLOSING_MARKS = """
            ])}"
            """.strip();

    private record Reading(String whole, String readable, long firstLine,
                           Transcoder.Extent extent, boolean countingLines, boolean handingBackFailures,
                           boolean answeringValueAlone, boolean endsAtMalformedText, Value source) {
    }

    @Override
    public String nativeName() {
        return "transcode";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("source"),
                Parameter.belongTo("line", "count", Set.of(IntegerValue.TYPE)),
                Parameter.belongTo("part", "length", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("one", "error", "next", "part", "line", "only");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                answer(readReadingAskedFor(arguments, refinements), evaluator);
    }

    private Reading readReadingAskedFor(List<Value> arguments, Set<String> refinements) {
        Value source = arguments.get(0);
        int most = refinementArgument("part", 0, arguments, refinements)
                .map(this::readLimit).orElse(Integer.MAX_VALUE);
        String whole = textOf(source, most);
        boolean endsAtZero = whole.indexOf(ZERO_THAT_ENDS_SOURCE) >= 0;
        return new Reading(whole, source instanceof BinaryValue ? whole : boundTo(whole, most),
                readFirstLineNumberIn(refinementArgument("line", 0, arguments, refinements)),
                readExtentAskedFor(refinements),
                refinements.contains("line"),
                refinements.contains("error"),
                refinements.contains("one"),
                !endsAtZero && source instanceof BinaryValue bytes
                        && utf8Length(whole) < Math.min(most, bytes.octetsFromHere().length),
                source);
    }

    private Value answer(Reading asked, Evaluator evaluator) {
        if (asked.endsAtMalformedText() && asked.extent() == Transcoder.Extent.WHOLE_SOURCE) {
            throw Raised.of(EvaluationFailure.INVALID_CHARS);
        }
        Transcoder.Reading reading = Transcoder.read(
                asked.readable(), asked.firstLine(), asked.extent(), evaluator.construction(),
                asked.handingBackFailures()
                        ? Transcoder.Errors.STAND_IN_FOR_VALUE
                        : Transcoder.Errors.STOP_READ,
                SourceOrigin.findFor(asked.source()));
        if (asked.endsAtMalformedText() && needsMoreText(asked, reading)) {
            throw Raised.of(EvaluationFailure.INVALID_CHARS);
        }
        evaluator.symbols().internWhatWasRead(reading.valuesReadBeforeStopping());
        reading.whyItStopped().ifPresent(failure -> {
            throw new Raised(failure.error().orElseThrow());
        });
        List<Value> values = reading.valuesReadBeforeStopping().stream()
                .map(value -> bindCallLocations(value, evaluator)).collect(Lists.snapshot());
        if (stopsShortOfEnd(asked) && values.isEmpty()) {
            if (asked.handingBackFailures()) {
                return evaluator.withCallLocation(Raised.of(EvaluationFailure.PAST_END, asked.source()).error());
            }
            throw Raised.of(EvaluationFailure.PAST_END);
        }
        if (asked.answeringValueAlone()) {
            return loadedByRunningCode(Lists.first(values));
        }
        AnyBlockValue read = reading.markWhereLinesStart(BlockValue.of(stopsShortOfEnd(asked)
                ? withWhatWasLeftUnread(asked, values, reading)
                : values));
        return loadedByRunningCode(read);
    }

    private static Value loadedByRunningCode(Value read) {
        if (read instanceof AnyBlockValue block) {
            block.markLoadedByRunningCode();
        }
        return read;
    }

    private boolean needsMoreText(Reading asked, Transcoder.Reading reading) {
        List<Value> values = reading.valuesReadBeforeStopping();
        if (reading.whyItStopped().isPresent() || values.isEmpty() || Lists.last(values) instanceof ErrorValue) {
            return true;
        }
        String text = asked.readable();
        boolean closed = Lists.last(values) instanceof TagValue
                || CLOSING_MARKS.indexOf(text.charAt(text.length() - 1)) >= 0;
        return !closed && reading.endedAtCodePoint() == text.codePointCount(0, text.length());
    }

    private Value bindCallLocations(Value read, Evaluator evaluator) {
        switch (read) {
            case ErrorValue error -> {
                error.subject().ifPresent(inside -> bindCallLocations(inside, evaluator));
                return evaluator.withCallLocation(error);
            }
            case AnyBlockValue block -> {
                for (int at = 1; at <= block.storageLength(); at++) {
                    block.storage().replaceKeepingMark(at, bindCallLocations(block.storage().at(at), evaluator));
                }
                return block;
            }
            default -> {
                return read;
            }
        }
    }

    private boolean stopsShortOfEnd(Reading asked) {
        return asked.extent() != Transcoder.Extent.WHOLE_SOURCE
                || asked.handingBackFailures();
    }

    private List<Value> withWhatWasLeftUnread(
            Reading asked, List<Value> values, Transcoder.Reading reading) {
        List<Value> answer = new ArrayList<>(values);
        String whole = asked.whole();
        String left = skipCodePoints(whole, reading.endedAtCodePoint());
        answer.add(switch (asked.source()) {
            case BinaryValue bytes -> bytes.atIndex(bytes.index()
                    + utf8Length(whole) - utf8Length(left));
            case AnyStringValue text -> text.atIndex(text.index() + whole.length() - left.length());
            default -> StringValue.of(left);
        });
        if (asked.countingLines()) {
            answer.add(IntegerValue.of(reading.lineEndedOn()));
        }
        return answer;
    }

    private String textOf(Value source, int most) {
        return switch (source) {
            case AnyStringValue given -> given.text();
            case BinaryValue given -> given.readTextBeforeMalformed(most);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, source);
        };
    }

    private Transcoder.Extent readExtentAskedFor(Set<String> refinements) {
        if (refinements.contains("only")) {
            return Transcoder.Extent.FIRST_VALUE_AT_EVERY_DEPTH;
        }
        if (refinements.contains("next") || refinements.contains("one")) {
            return Transcoder.Extent.FIRST_VALUE;
        }
        return Transcoder.Extent.WHOLE_SOURCE;
    }

    private long readFirstLineNumberIn(Optional<Value> line) {
        if (line.isEmpty()) {
            return FIRST_LINE;
        }
        long asked = (long) Arithmetic.asMagnitude(line.get());
        if (asked < FIRST_LINE) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, line.get());
        }
        return asked;
    }

    private int readLimit(Value part) {
        long asked = (long) Arithmetic.asMagnitude(part);
        if (asked < 0) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, part);
        }
        return (int) Math.min(asked, Integer.MAX_VALUE);
    }

    private String boundTo(String whole, int charactersPermitted) {
        return whole.substring(0, Math.min(whole.length(), charactersPermitted));
    }

    private String skipCodePoints(String whole, int howMany) {
        int[] codepoints = whole.codePoints().toArray();
        int taken = Math.min(howMany, codepoints.length);
        return new String(codepoints, taken, codepoints.length - taken);
    }

    private int utf8Length(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }
}
