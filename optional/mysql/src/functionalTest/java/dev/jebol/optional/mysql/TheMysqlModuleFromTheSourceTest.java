package dev.jebol.optional.mysql;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HostService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class TheMysqlModuleFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.withBounds(Bounds.standard().grant(HostService.CLOCK));
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the module is stored at boot and not evaluated, so its words and scheme are absent")
    void waitsForImport() {
        assertThat(answerTo("""
                reduce [
                    block? system/modules/mysql
                    value? 'send-sql
                    none? find words-of system/schemes 'mysql
                    none? find words-of system/catalog/errors 'MySQL
                ]""")).isEqualTo("[#(true) #(false) #(true) #(true)]");
    }

    @Test
    @DisplayName("importing it registers the scheme, the error category in its own case, and the words it exports")
    void importBringsEverything() {
        assertThat(answerTo("""
                import 'mysql
                reduce [
                    module? system/modules/mysql
                    object? system/schemes/mysql
                    find words-of system/catalog/errors 'MySQL
                    all [value? 'connect-sql value? 'send-sql value? 'sql-escape value? 'to-sql-binary value? 'to-sql]
                ]""")).isEqualTo("[#(true) #(true) [MySQL] #(true)]");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "none | NULL",
            "{o'neil} | 'o\\'neil'",
            "27-May-2020 | '2020-5-27'",
            "27-May-2020/10:20:30 | '2020-5-27 10:20:30'",
            "12.5 | 12.5",
            "[1 {a} #(none)] | (1,'a',NULL)"})
    @DisplayName("TO-SQL writes a value as R3 writes it")
    void writesValuesAsSql(String value, String sql) {
        assertThat(answerTo(String.format("import 'mysql {%s} == to-sql %s", sql, value))).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("SQL-ESCAPE puts a backslash before a quote, a double quote and a backslash")
    void escapesText() {
        assertThat(answerTo("""
                import 'mysql {it\\'s \\"a\\" \\\\b} == sql-escape {it's "a" \\b}""")).isEqualTo("#(true)");
    }
}
