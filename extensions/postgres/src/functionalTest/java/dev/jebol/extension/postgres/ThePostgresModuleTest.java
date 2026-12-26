package dev.jebol.extension.postgres;

import dev.jebol.adapter.host.ExtensionDescriptors;
import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.ExtensionReport;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ThePostgresModuleTest {

    private final Interpreter interpreter = AnInterpreter.withBounds(
            new ExtensionDescriptors(ThePostgresModuleTest.class.getClassLoader()).addJvmSetupsTo(Bounds.standard()));

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the jar's descriptor names its jvm provider, and the extension it provides installs")
    void installsFromDescriptor() {
        assertThat(interpreter.extensions()).containsExactly(new ExtensionReport("postgres", Optional.empty()));
    }

    @Test
    @DisplayName("import gives a module that exports nothing")
    void importsWithoutExporting() {
        assertThat(answerTo("""
                s: spec-of import 'postgres
                reduce [s/name s/type s/version s/exports]""")).isEqualTo("[postgres module 1.0.0 []]");
    }

    @Test
    @DisplayName("importing it leaves the natives of the same names alone")
    void leavesNativesAlone() {
        assertThat(answerTo("""
                before: :open
                import 'postgres
                same? :before :open""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("info names the driver and its version")
    void describesDriver() {
        assertThat(answerTo("""
                p: import 'postgres
                p/info""")).contains("PostgreSQL JDBC Driver 42.7.15");
    }
}
