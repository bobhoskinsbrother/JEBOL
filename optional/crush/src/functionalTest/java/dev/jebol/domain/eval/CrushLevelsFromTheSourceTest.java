package dev.jebol.domain.eval;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CrushLevelsFromTheSourceTest extends CompressionLevelsOfOneMethod {

    @Override
    protected String method() {
        return "crush";
    }

    @Override
    protected int top() {
        return 2;
    }

    @Override
    protected int levelNobodyAskedFor() {
        return 2;
    }

    @Test
    @DisplayName("with no level, below zero and at two it writes the bytes a real Rebol writes, which are not level zero's")
    void compressesHardestUnlessAskedForLess() {
        String source = """
                text: {the quick brown fox jumps over the lazy dog, the quick brown fox again and again and again}
                hardest: #{DF8922ED0B453CA7B884F271E2EC7B3E}
                fastest: #{589E6C0F27A2B48A38EB8C51D77CF00D}
                reduce [
                    hardest = checksum compress text 'crush 'md5
                    hardest = checksum compress/level text 'crush -2 'md5
                    hardest = checksum compress/level text 'crush 2 'md5
                    fastest = checksum compress/level text 'crush 0 'md5
                ]""";
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);

        assertThat(interpreter.display(interpreter.run(source))).isEqualTo("[#(true) #(true) #(true) #(true)]");
    }
}
