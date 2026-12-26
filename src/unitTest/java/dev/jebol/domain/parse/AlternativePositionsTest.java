package dev.jebol.domain.parse;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.WordValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AlternativePositionsTest {

    @Test
    @DisplayName("each branch starts at the same offset and a final empty branch consumes nothing")
    void restoresTheOffset() {
        Context context = Context.root();
        Parser parser = Parser.parseOver(new Evaluator(context, line -> { }), context,
                StringValue.of("#ink").atIndex(2), false);
        WordValue bar = WordValue.of("|");
        StringValue prefix = StringValue.of("in");
        StringValue rest = StringValue.of("voice");
        assertThat(parser.matchSequence(List.of(prefix, rest, bar, rest))).isFalse();
        assertThat(parser.position()).isEqualTo(1);
        assertThat(parser.matchSequence(List.of(prefix, rest, bar))).isTrue();
        assertThat(parser.position()).isEqualTo(1);
        assertThat(parser.matchSequence(List.of(prefix, rest, bar, StringValue.of("ink")))).isTrue();
        assertThat(parser.atEnd()).isTrue();
    }
}
