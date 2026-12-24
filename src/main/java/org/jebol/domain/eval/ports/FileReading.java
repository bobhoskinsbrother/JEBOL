package org.jebol.domain.eval.ports;

import org.jebol.domain.eval.Arithmetic;
import org.jebol.domain.host.FilePort;
import org.jebol.domain.eval.Wildcards;
import org.jebol.domain.value.BinaryStorage;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.FileValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.UtfStringDecoder;
import org.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

final class FileReading {

    private static final int NO_FILE_NAMED = 7;

    private final String path;
    private final Optional<Value> bound;
    private final Optional<Value> position;
    private final boolean answersText;
    private final boolean answersLines;

    FileReading(String path, PortRequest asked) {
        this.path = path;
        this.bound = asked.part();
        this.position = refuseNegative(asked.seek());
        this.answersText = asked.refinements().contains("string");
        this.answersLines = asked.refinements().contains("lines");
    }

    private Optional<Value> refuseNegative(Optional<Value> asked) {
        if (asked.isPresent() && wholeMagnitude(asked.get()) < 0) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, asked.get());
        }
        return asked;
    }

    private long wholeMagnitude(Value number) {
        return (long) Arithmetic.asMagnitude(number);
    }

    Value answerThrough(FilePort files) {
        if (path.isEmpty()) {
            throw new FilePort.Denied(EvaluationFailure.READ_ERROR.errorId(),
                    "no file has an empty name", path, Optional.of(NO_FILE_NAMED));
        }
        Wildcard wildcard = new Wildcard(path);
        if (wildcard.isPresent()) {
            return wildcard.isInDirectory()
                    ? BlockValue.of(List.of())
                    : listNamesMatchingPattern(wildcard, files);
        }
        if (path.endsWith("/") || files.isDirectory(path)) {
            return asFiles(files.listFileNames(path));
        }
        byte[] chosen = takeBytesAskedFor(files.readBytes(path));
        if (answersLines || answersText) {
            Optional<String> text = new TextBehindItsMark().decode(chosen);
            if (text.isPresent()) {
                return answersLines ? linesOf(text.orElseThrow()) : StringValue.of(text.orElseThrow());
            }
        }
        return new BinaryValue(new BinaryStorage(chosen), 1);
    }

    private Value listNamesMatchingPattern(Wildcard wildcard, FilePort files) {
        try {
            return asFiles(wildcard.listNamesMatchingIn(files));
        } catch (RuntimeException nothingThere) {
            return BlockValue.of(List.of());
        }
    }

    private Value asFiles(List<String> names) {
        return BlockValue.of(names.stream()
                .<Value>map(FileValue::of).collect(Lists.snapshot()));
    }

    private byte[] takeBytesAskedFor(byte[] whole) {
        int from = (int) Math.min(position.map(this::wholeMagnitude).orElse(0L), whole.length);
        if (bound.isEmpty()) {
            return Arrays.copyOfRange(whole, from, whole.length);
        }
        long asked = wholeMagnitude(bound.get());
        if (asked >= 0) {
            return Arrays.copyOfRange(whole, from, (int) Math.min(from + asked, whole.length));
        }
        long backwards = -asked;
        if (backwards > from) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, bound.get());
        }
        return Arrays.copyOfRange(whole, (int) (from - backwards), from);
    }

    private Value linesOf(String text) {
        List<Value> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (int at = 0; at < text.length(); at++) {
            char letter = text.charAt(at);
            if (letter == '\n' || letter == '\r') {
                lines.add(StringValue.of(line.toString()));
                line.setLength(0);
            } else {
                line.append(letter);
            }
        }
        if (line.length() != 0) {
            lines.add(StringValue.of(line.toString()));
        }
        return BlockValue.ofLines(lines);
    }

    static final class Wildcard {

        private static final String CURRENT_DIRECTORY = "./";

        private final String path;
        private final String directory;
        private final String pattern;
        private final boolean present;

        Wildcard(String path) {
            this.path = path;
            int lastSeparator = path.lastIndexOf('/');
            this.directory = path.substring(0, lastSeparator + 1);
            this.pattern = path.substring(lastSeparator + 1);
            this.present = holdsWildcard(path);
        }

        boolean isPresent() {
            return present;
        }

        boolean isInDirectory() {
            return holdsWildcard(directory);
        }

        List<String> listNamesMatchingIn(FilePort files) {
            boolean mindingCase = !files.ignoresCaseInNames();
            return files.listFileNames(directory.isEmpty() ? "." : directory).stream()
                    .filter(listed -> Wildcards.STARS_AND_QUESTION_MARKS.matchesWhole(
                            withoutItsSlash(listed), pattern, mindingCase)).collect(Lists.snapshot());
        }

        String locateThrough(FilePort files) {
            int firstWildcard = Math.min(indexOrEnd(path, '*'), indexOrEnd(path, '?'));
            int lastSeparatorBefore = path.lastIndexOf('/', firstWildcard);
            String fixedPart = path.substring(0, lastSeparatorBefore + 1);
            String location = files.locationFor(fixedPart.isEmpty() ? CURRENT_DIRECTORY : fixedPart);
            String asDirectory = location.endsWith("/") ? location : location + "/";
            return asDirectory + path.substring(lastSeparatorBefore + 1);
        }

        private static int indexOrEnd(String written, char wanted) {
            int at = written.indexOf(wanted);
            return at < 0 ? written.length() : at;
        }

        private boolean holdsWildcard(String written) {
            return written.indexOf('*') >= 0 || written.indexOf('?') >= 0;
        }

        private String withoutItsSlash(String name) {
            return name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
        }
    }

    static final class TextBehindItsMark {

        Optional<String> decode(byte[] bytes) {
            return switch (UtfStringDecoder.decode(bytes, 0)) {
                case UtfStringDecoder.Text decoded ->
                        Optional.of(StringValue.of(decoded.text()).withOneLineFeedPerEnding().text());
                case UtfStringDecoder.Refused refused -> Optional.empty();
            };
        }
    }
}
