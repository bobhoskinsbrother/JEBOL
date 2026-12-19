package org.jebol.extension.postgres;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SqlParametersTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
            "SELECT 1|0",
            "SELECT $1|1",
            "SELECT $2, $1, $2|2",
            "SELECT $12|12",
            "SELECT '$1'|0",
            "SELECT 'it''s $1', $2|2",
            "SELECT E'\\'$1', $2|2",
            "SELECT \"a$1\", \"$3\"|0",
            "SELECT a$1 FROM t|0",
            "SELECT $$ $1 $$, $2|2",
            "SELECT $body$ $1 $body$|0",
            "SELECT $1 -- $2|1",
            "SELECT /* $3 /* $4 */ */ $1|1",
            "SELECT 4/$1-$2|2",
            "SELECT '{}'::jsonb ? 'a'|0",
    })
    @DisplayName("the count is the highest $n outside strings, names, bodies and comments")
    void countsParameters(String sql, int count) {
        assertThat(SqlParameters.countIn(sql, true)).isEqualTo(count);
    }

    @Test
    @DisplayName("without standard strings a backslash hides a quote in any string")
    void readsOldStrings() {
        assertThat(SqlParameters.countIn("SELECT '\\'$1', $2", false)).isEqualTo(2);
    }
}
