package dev.jebol.devtools.llm;

import dev.jebol.domain.read.Transcoder;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Construction;
import dev.jebol.domain.value.SourceLines;
import dev.jebol.domain.value.SourceOrigin;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;

record StepLines(String text) {

    private static final String TEST = "test";
    private static final SourceOrigin FROM_FIRST_LINE = new SourceOrigin("steps", 1);

    Optional<SourceLine> findStep(int step) {
        return read().flatMap(steps -> findStep(steps, step));
    }

    Optional<SourceLine> findStepOfTest(String name, int step) {
        return read().flatMap(file -> findTest(file.remaining(), name)).flatMap(steps -> findStep(steps, step));
    }

    private Optional<AnyBlockValue> read() {
        return Transcoder.transcode(text, Construction.refused(), Optional.of(FROM_FIRST_LINE)).values();
    }

    private static Optional<AnyBlockValue> findTest(List<Value> values, String name) {
        for (int at = 0; at + 2 < values.size(); at++) {
            if (values.get(at) instanceof WordValue word && word.canonical().equals(TEST)
                    && values.get(at + 1) instanceof StringValue named && named.text().equals(name)
                    && values.get(at + 2) instanceof BlockValue steps) {
                return Optional.of(steps);
            }
        }
        return Optional.empty();
    }

    private Optional<SourceLine> findStep(AnyBlockValue steps, int step) {
        int line = steps.storage().lineAt(step);
        return line == SourceLines.NO_LINE ? Optional.empty()
                : Optional.of(new SourceLine(line, text.lines().skip(line - 1L).findFirst().orElse("").strip()));
    }
}
