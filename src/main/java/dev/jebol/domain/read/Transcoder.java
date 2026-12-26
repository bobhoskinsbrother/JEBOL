package dev.jebol.domain.read;

import dev.jebol.domain.value.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class Transcoder {

    public static final int MAXIMUM_NESTING = 1_000;

    public record SourceSpan(String text, int from, int to) {
    }

    public static String textOf(String source, List<SourceSpan> spans, int from, int count) {
        if (count <= 0 || from >= spans.size()) {
            return "";
        }
        int last = Math.min(from + count, spans.size()) - 1;
        int[] codepoints = source.codePoints().toArray();
        int begins = spans.get(from).from();
        return new String(codepoints, begins, spans.get(last).to() - begins);
    }

    public static Optional<Value> readDate(String written) {
        byte[] octets = written.getBytes(StandardCharsets.UTF_8);
        byte[] endingInZeros = Arrays.copyOf(octets, octets.length + SourceScanner.PADDING);
        return new ScannedValues(endingInZeros, new LexicalClasses()).scanDate(0, octets.length);
    }

    public static List<SourceSpan> findTopLevelSpans(String source) {
        if (source == null) {
            throw new IllegalArgumentException("nothing to read: source was null");
        }
        Transcoder reader = new Transcoder(source, new OnlyFindingWhereValuesAre(), 1, Optional.empty());
        try {
            reader.scanner.scanWholeSource();
        } catch (ScanFailure unreadable) {
            return List.of();
        }
        List<SourceSpan> spans = new ArrayList<>();
        int[] codepoints = source.codePoints().toArray();
        for (int at = 0; at < reader.scanner.topStarts().size(); at++) {
            int from = reader.readCodepointAt(reader.scanner.topStarts().get(at));
            int to = reader.readCodepointAt(reader.scanner.topEnds().get(at));
            spans.add(new SourceSpan(new String(codepoints, from, to - from), from, to));
        }
        return List.copyOf(spans);
    }

    public static Reading read(String source, long firstLine, Extent extent, Construction construction) {
        return read(source, firstLine, extent, construction, Errors.STOP_READ);
    }

    public static Reading read(String source, long firstLine, Extent extent, Construction construction,
            Errors errors) {
        return read(source, firstLine, extent, construction, errors, Optional.empty());
    }

    public static Reading read(String source, long firstLine, Extent extent, Construction construction,
            Errors errors, Optional<SourceOrigin> origin) {
        if (source == null) {
            throw new IllegalArgumentException("nothing to read: source was null");
        }
        Transcoder reader = new Transcoder(source, construction, (int) firstLine, origin);
        if (extent != Extent.WHOLE_SOURCE) {
            reader.scanner.stopAfterOneValue();
        }
        if (extent == Extent.FIRST_VALUE_AT_EVERY_DEPTH) {
            reader.scanner.stopAtEveryDepth();
        }
        if (errors == Errors.STAND_IN_FOR_VALUE) {
            reader.scanner.relax();
        }
        return reader.beginReading();
    }

    public enum Errors {
        STOP_READ,
        STAND_IN_FOR_VALUE
    }

    public enum Extent {
        WHOLE_SOURCE,
        FIRST_VALUE,
        FIRST_VALUE_AT_EVERY_DEPTH
    }

    public record Reading(
            List<Value> valuesReadBeforeStopping,
            Optional<TranscodeResult.Failure> whyItStopped,
            int endedAtCodePoint,
            int lineEndedOn,
            Set<Integer> lineStartPositions,
            Optional<SourceLines> sourceLines) {

        public AnyBlockValue asBlock() {
            return markWhereLinesStart(BlockValue.of(valuesReadBeforeStopping));
        }

        /**
         * Marks the positions the source started a line at, so the block this reading becomes
         * molds back the way it was written.
         */
        public AnyBlockValue markWhereLinesStart(AnyBlockValue block) {
            for (int position : lineStartPositions) {
                block.storage().markFreshlyReadAt(position);
            }
            sourceLines.ifPresent(block.storage()::keepSourceLines);
            return block;
        }
    }

    public static TranscodeResult transcode(String source) {
        return transcode(source, Construction.refused());
    }

    public static TranscodeResult transcode(String source, Construction construction) {
        return transcode(source, 1, construction);
    }

    public static TranscodeResult transcode(String source, Construction construction, Optional<SourceOrigin> origin) {
        return conclude(read(source, 1, Extent.WHOLE_SOURCE, construction, Errors.STOP_READ, origin));
    }

    public static TranscodeResult transcode(String source, long firstLine, Construction construction) {
        return conclude(read(source, firstLine, Extent.WHOLE_SOURCE, construction));
    }

    private static TranscodeResult conclude(Reading reading) {
        return reading.whyItStopped()
                .<TranscodeResult>map(failure -> failure)
                .orElseGet(() -> new TranscodeResult.Success(reading.asBlock()));
    }

    private final SourceScanner scanner;

    private final int[] codepointAtByte;

    private Transcoder(String source, Construction construction, int firstLine, Optional<SourceOrigin> origin) {
        byte[] encoded = source.getBytes(StandardCharsets.UTF_8);
        this.scanner = new SourceScanner(encoded, firstLine, construction, MAXIMUM_NESTING, origin);
        this.codepointAtByte = new int[encoded.length + 1];
        int codepoint = 0;
        for (int at = 0; at < encoded.length; at++) {
            codepointAtByte[at] = codepoint;
            if ((encoded[at] & 0xC0) != 0x80) {
                codepoint++;
            }
        }
        codepointAtByte[encoded.length] = codepoint;
    }

    private int readCodepointAt(int byteOffset) {
        return codepointAtByte[Math.max(0, Math.min(byteOffset, codepointAtByte.length - 1))];
    }

    private Reading beginReading() {
        try {
            SourceScanner.ScannedBlock whole = scanner.scanWholeSource();
            return new Reading(whole.values(), Optional.empty(), readCodepointAt(scanner.end()),
                    scanner.lineCount(), scanner.topLineStarts(), whole.sourceLines());
        } catch (ScanFailure malformed) {
            return new Reading(List.copyOf(scanner.topValues()), Optional.of(malformed.asFailure()),
                    readCodepointAt(scanner.end()), scanner.lineCount(), scanner.topLineStarts(), Optional.empty());
        }
    }

    private static final class OnlyFindingWhereValuesAre implements Construction {

        @Override
        public Value make(Datatype datatype, Value specification) {
            return NoneValue.none();
        }

        @Override
        public Value makeFunction(AnyBlockValue spec, AnyBlockValue body) {
            return NoneValue.none();
        }
    }
}
