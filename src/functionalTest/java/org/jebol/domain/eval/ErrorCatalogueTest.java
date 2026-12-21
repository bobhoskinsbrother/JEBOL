package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.domain.host.HostService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorCatalogueTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the catalogue holds the ten categories R3 has, and any a module added")
    void holdsTheCategories() {
        assertThat(answerTo("mold words-of system/catalog/errors"))
                .startsWith("{[Throw Note Syntax Script Math Access Command "
                        + "resv700 User Internal");
        assertThat(answerTo("none? find words-of system/catalog/errors 'MySQL"))
                .as("the MySQL protocol is a delayed module, so its category waits for its import")
                .isEqualTo("#(true)");
        Interpreter clocked = AnInterpreter.withBounds(Bounds.standard().grant(HostService.CLOCK));
        assertThat(clocked.display(clocked.run("import 'mysql find words-of system/catalog/errors 'MySQL")))
                .as("the module's own category keeps the case it was written in")
                .isEqualTo("[MySQL]");
    }

    @Test
    @DisplayName("each category carries the code its first id gets")
    void holdsTheRightCategoryCodes() {
        assertThat(answerTo("mold reduce [system/catalog/errors/Throw/code "
                + "system/catalog/errors/Syntax/code system/catalog/errors/Script/code "
                + "system/catalog/errors/Math/code system/catalog/errors/Access/code]"))
                .isEqualTo("\"[0 200 300 400 500]\"");
    }

    @Test
    @DisplayName("the first id in a category gets the category's own code")
    void givesTheFirstIdTheBase() {
        assertThat(answerTo("e: try [1 / 0] e/code")).isEqualTo("400");
    }

    @Test
    @DisplayName("a later id is offset by its position")
    void offsetsALaterId() {
        assertThat(answerTo("e: try/all [throw 5] e/code")).isEqualTo("2");
    }

    @Test
    @DisplayName("the type field is not counted as an id")
    void leavesTheCodesUnshiftedByTheTypeField() {
        assertThat(answerTo("e: try [1 / 0] e/code = system/catalog/errors/Math/code"))
                .isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a category names itself in its type field, as errors.reb writes it")
    void letsEachCategoryNameItself() {
        assertThat(answerTo("system/catalog/errors/Math/type"))
                .isEqualTo("\"math error\"");
    }

    @Test
    @DisplayName("an id JEBOL raises is in the catalogue under its own category")
    void holdsEveryRaisedId() {
        assertThat(answerTo("true? system/catalog/errors/Script/not-defined"))
                .isEqualTo("#(true)");
    }
}
