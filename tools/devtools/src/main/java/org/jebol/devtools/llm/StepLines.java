package org.jebol.devtools.llm;

import org.jebol.domain.read.Transcoder;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Construction;
import org.jebol.domain.value.SourceLines;
import org.jebol.domain.value.SourceOrigin;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;

record StepLines(String text) {

    private static final String TEST = "test";
    private static final SourceOrigin FROM_FIRST_LINE = new SourceOrigin("steps", 1);

    Optional<String> describeStep(int step) {
        return read().flatMap(steps -> describeStep(steps, step));
    }

    Optional<String> describeStepOfTest(String name, int step) {
        return read().flatMap(file -> findTest(file.remaining(), name)).flatMap(steps -> describeStep(steps, step));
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

    private Optional<String> describeStep(AnyBlockValue steps, int step) {
        int line = steps.storage().lineAt(step);
        return line == SourceLines.NO_LINE ? Optional.empty()
                : Optional.of("line " + line + ": " + text.lines().skip(line - 1L).findFirst().orElse("").strip());
    }
}
