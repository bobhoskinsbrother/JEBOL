package dev.jebol.devtools.llm;

import dev.jebol.domain.read.Transcoder;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.Construction;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.SourceLines;
import dev.jebol.domain.value.SourceOrigin;
import dev.jebol.domain.value.StringValue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public record MatchedBlock(String dialect, String code) {

    private static final Pattern TOLD = Pattern.compile("^match (read|over|stop|takes) (\\S+) (\\S+) (.*)$",
            Pattern.MULTILINE);
    private static final Pattern LEFT_OUT_AT_END = Pattern.compile("( _)+$");
    private static final String VALUE_ALONE = "type-spec ";
    private static final Map<String, String> THEN = Map.of(
            "draw", "Nothing is painted from there on, and there is no error.",
            "layout", "The GUI halts there.");
    private static final SourceOrigin FROM_FIRST_LINE = new SourceOrigin("code", 1);

    private record Told(String kind, String dialect, String path, String said) {

        boolean is(String asked) {
            return kind.equals(asked);
        }
    }

    String writeCode() {
        return Resource.read("match.txt") + " '" + dialect + " load/all " + Molder.mold(StringValue.of(code));
    }

    public String describe(String printed) {
        List<Told> told = TOLD.matcher(printed.replace("\r", "")).results().map(MatchedBlock::readTold)
                .map(MatchedBlock::passOverForeignCommand).toList();
        String read = told.stream().filter(each -> each.is("read"))
                .map(each -> "\n  " + describeLine(each.path()) + shorten(each.said())).collect(Collectors.joining());
        String over = told.stream().filter(each -> each.is("over"))
                .map(each -> "\n  " + describeLine(each.path()) + each.said()).collect(Collectors.joining());
        String passedOver = over.isEmpty() ? "" : "Passed over, with no error:" + over + "\n\n";
        Optional<Told> stop = told.stream().filter(each -> each.is("stop")).findFirst();
        if (stop.isEmpty()) {
            return passedOver + (over.isEmpty() ? dialect + " reads all of it:" : "Read:")
                    + (read.isEmpty() ? " there is nothing in it." : read);
        }
        String takes = told.stream().filter(each -> each.is("takes")).map(Told::said).findFirst()
                .map(said -> "\nBefore it, " + said + ", in any order.").orElse("");
        return "It stops at " + describeLine(stop.get().path()) + stop.get().said() + "." + takes + "\n"
                + THEN.get(dialect.equals("layout") ? "layout" : "draw") + "\n\n" + passedOver
                + (read.isEmpty() ? "Nothing is read before it." : "Read before it:" + read);
    }

    private static Told readTold(MatchResult found) {
        return new Told(found.group(1), found.group(2), found.group(3), found.group(4));
    }

    private static Told passOverForeignCommand(Told told) {
        String command = told.said().split(" ", 2)[0].replaceFirst("^'", "");
        boolean isForeign = told.is("read") && List.of("draw", "shape").contains(told.dialect())
                && !(command + " ").equals(VALUE_ALONE)
                && DialectNotes.read(told.dialect()).commands().stream()
                        .noneMatch(each -> each.names().contains(command));
        return isForeign ? new Told("over", told.dialect(), told.path(),
                command + " is not a command of " + told.dialect()) : told;
    }

    private static String shorten(String said) {
        String shown = said.startsWith(VALUE_ALONE) ? said.substring(VALUE_ALONE.length()) : said;
        return LEFT_OUT_AT_END.matcher(shown).replaceFirst("");
    }

    private String describeLine(String path) {
        OptionalInt line = findLine(path);
        return line.isEmpty() ? "" : "line " + line.getAsInt() + ": ";
    }

    private OptionalInt findLine(String path) {
        int[] steps = Pattern.compile("/").splitAsStream(path).mapToInt(Integer::parseInt).toArray();
        Optional<AnyBlockValue> block = readBlock();
        for (int step : IntStream.of(steps).limit(steps.length - 1L).toArray()) {
            block = block.flatMap(around -> findBlockAt(around, step));
        }
        int line = block.map(around -> around.storage().lineAt(steps[steps.length - 1])).orElse(SourceLines.NO_LINE);
        return line == SourceLines.NO_LINE ? OptionalInt.empty() : OptionalInt.of(line);
    }

    private Optional<AnyBlockValue> readBlock() {
        Optional<AnyBlockValue> whole = Transcoder.transcode(code, Construction.refused(), Optional.of(FROM_FIRST_LINE))
                .values();
        return whole.filter(block -> block.storage().length() == 1).flatMap(block -> findBlockAt(block, 1)).or(() -> whole);
    }

    private static Optional<AnyBlockValue> findBlockAt(AnyBlockValue around, int at) {
        return at <= around.storage().length() && around.storage().at(at) instanceof AnyBlockValue block
                ? Optional.of(block) : Optional.empty();
    }
}
