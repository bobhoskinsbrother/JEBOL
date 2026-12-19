package org.jebol.extension.postgres;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX,
        because = "the server is a Docker container, and only the Linux test machines have Docker")
@ExtendWith(TheSuitesPostgres.class)
class ThePostgresCommandsTest {

    private final PostgresServer server;

    private final AnInterpreterForPostgres script;

    ThePostgresCommandsTest(PostgresServer server) {
        this.server = server;
        this.script = AnInterpreterForPostgres.openedOn(server);
        script.answerTo("""
                p/exec db {CREATE TEMP TABLE pets (id int PRIMARY KEY, name text)}""");
    }

    @Nested
    @DisplayName("exec")
    class Exec {

        @Test
        @DisplayName("runs every statement and prints each row as SQLite's does")
        void printsRows() {
            assertThat(script.answerTo("""
                    unset? p/exec db {
                        INSERT INTO pets VALUES (1, 'Rex'), (2, NULL);
                        SELECT * FROM pets ORDER BY id;
                        SELECT 3 AS three
                    }""")).isEqualTo("#(true)");
            assertThat(script.printed()).isEqualTo("""
                    id = 1
                    name = Rex

                    id = 2
                    name = NULL

                    three = 3

                    """);
        }

        @Test
        @DisplayName("prints what came before a statement that fails")
        void printsBeforeFailing() {
            assertThat(script.failureOf("""
                    p/exec db {SELECT 1 AS one; SELECT 1/0}""")).isEqualTo("""
                    [command-fail "[POSTGRES] 22012 division by zero"]""");
            assertThat(script.printed()).isEqualTo("one = 1\n\n");
        }

        @Test
        @DisplayName("takes an empty string")
        void takesNothing() {
            assertThat(script.answerTo("unset? p/exec db {}")).isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("eval")
    class Eval {

        @Test
        @DisplayName("gives rows flat in one block, and an empty block for none")
        void givesRows() {
            assertThat(script.query("SELECT * FROM (VALUES (1, 'a'), (2, 'b')) t")).isEqualTo("""
                    [1 "a" 2 "b"]""");
            assertThat(script.query("SELECT * FROM pets")).isEqualTo("[]");
        }

        @Test
        @DisplayName("gives how many rows changed, and 0 for a statement that changes none")
        void givesCount() {
            assertThat(script.query("INSERT INTO pets VALUES (1, 'a'), (2, 'b')")).isEqualTo("2");
            assertThat(script.query("UPDATE pets SET name = 'c' WHERE id = 9")).isEqualTo("0");
            assertThat(script.query("CREATE TEMP TABLE more (id int)")).isEqualTo("0");
            assertThat(script.query("")).isEqualTo("0");
        }

        @Test
        @DisplayName("binds values, words and paths, and one value twice")
        void bindsValues() {
            assertThat(script.answerTo("""
                    n: 20
                    o: make object! [s: "x"]
                    p/eval db [{SELECT $1::int + 1, $2::text, $1::int, $3::text IS NULL} n o/s none]"""))
                    .isEqualTo("""
                            [21 "x" 20 #(true)]""");
        }

        @Test
        @DisplayName("runs once for each set of values, in blocks or one after another, and adds the counts")
        void runsForEachSet() {
            assertThat(script.answerTo("""
                    p/eval db [{INSERT INTO pets VALUES ($1, $2)} [1 "a"] [2 "b"] 3 "c" 4]""")).isEqualTo("4");
            assertThat(script.query("SELECT * FROM pets ORDER BY id")).isEqualTo("""
                    [1 "a" 2 "b" 3 "c" 4 _]""");
        }

        @Test
        @DisplayName("joins the rows every set returns")
        void joinsReturnedRows() {
            assertThat(script.answerTo("""
                    p/eval db [{INSERT INTO pets VALUES ($1) RETURNING id} 7 8 9]""")).isEqualTo("[7 8 9]");
        }

        @Test
        @DisplayName("a question mark is an operator, and $1 in a string is text")
        void leavesOtherTextAlone() {
            assertThat(script.answerTo("""
                    p/eval db [{SELECT '{"a":1}'::jsonb ? 'a', '$2', $1::int} 5]""")).isEqualTo("""
                    [#(true) "$2" 5]""");
        }

        @Test
        @DisplayName("a string goes to a uuid, a json and a date column")
        void sendsUntyped() {
            script.query("CREATE TEMP TABLE typed (u uuid, j json, d date)");

            assertThat(script.answerTo("""
                    p/eval db [{INSERT INTO typed VALUES ($1, $2, $3)}
                        "0b2f3c4e-0000-4000-8000-000000000000" "[1]" "2026-12-19"]
                    p/eval db {SELECT * FROM typed}""")).isEqualTo("""
                    ["0b2f3c4e-0000-4000-8000-000000000000" "[1]" 19-Dec-2026]""");
        }

        @Test
        @DisplayName("each datatype comes back as it went")
        void returnsWhatItSent() {
            assertThat(script.answerTo("""
                    sent: reduce [
                        1 1.5 true #{00FF} 19-Dec-2026 19-Dec-2026/10:11:12.5+5:45 10:11:12 "h^(E9)^(1F600)"
                    ]
                    got: p/eval db append reduce [{SELECT $1::int, $2::float8, $3::bool, $4::bytea,
                        $5::date, $6::timestamptz, $7::time, $8::text}] sent
                    equal? sent got""")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("refuses two statements, with the server's own error")
        void refusesTwoStatements() {
            assertThat(script.failureOf("p/eval db {SELECT 1; SELECT 2}"))
                    .contains("[POSTGRES] 42601 cannot insert multiple commands into a prepared statement");
        }

        @Test
        @DisplayName("refuses more values than parameters and values it cannot send, sending nothing")
        void refusesValues() {
            assertThat(script.failureOf("p/eval db [{SELECT 1} 5]")).contains("[POSTGRES] 08P01 ");
            assertThat(script.failureOf("p/eval db [{INSERT INTO pets VALUES ($1)} [1 2]]"))
                    .contains("[POSTGRES] 08P01 ");
            assertThat(script.failureOf("p/eval db [{INSERT INTO pets VALUES ($1)} 1 2 #{00} 1x1]"))
                    .isEqualTo("""
                            [command-fail "[POSTGRES] Unsupported value type!"]""");
            assertThat(script.query("SELECT count(*) FROM pets")).isEqualTo("[0]");
        }

        @Test
        @DisplayName("a null character is 22021, in the query or in a value, and the connection goes on")
        void refusesNullCharacter() {
            assertThat(script.failureOf("p/eval db {SELECT '^(null)'}")).contains("[POSTGRES] 22021 ");
            assertThat(script.failureOf("p/eval db [{SELECT $1::text} {a^(null)b}]"))
                    .contains("[POSTGRES] 22021 ");
            assertThat(script.query("SELECT 1")).isEqualTo("[1]");
        }
    }

    @Nested
    @DisplayName("prepare and step")
    class Prepared {

        private void prepareThreeRows() {
            script.answerTo("stmt: p/prepare db {SELECT generate_series(1, $1::int) AS n}");
        }

        @Test
        @DisplayName("gives a handle of its own kind, and the names of its columns")
        void prepares() {
            prepareThreeRows();

            assertThat(script.answerTo("reduce [stmt/type p/columns stmt]")).isEqualTo("""
                    [postgres-stmt ["n"]]""");
            assertThat(script.answerTo("p/info/of stmt"))
                    .contains("sql: SELECT generate_series").contains("parameters: 1");
        }

        @Test
        @DisplayName("asks the server at once, so a mistake is prepare's")
        void refusesBadSql() {
            assertThat(script.failureOf("p/prepare db {SELEC 1}")).contains("[POSTGRES] 42601 syntax error");
        }

        @Test
        @DisplayName("step gives one row, /rows several, then none until reset")
        void stepsThroughRows() {
            prepareThreeRows();

            assertThat(script.answerTo("""
                    reduce [p/step/with stmt [4] p/step/rows stmt 2 p/step/rows stmt 0 p/step stmt p/step stmt]"""))
                    .isEqualTo("[[1] [2 3] [4] _ _]");
            assertThat(script.answerTo("p/reset stmt p/step stmt")).isEqualTo("[1]");
        }

        @Test
        @DisplayName("step/with binds for the next run, and rows unread stay until reset")
        void bindsForNextRun() {
            prepareThreeRows();

            assertThat(script.answerTo("""
                    reduce [p/step/with stmt [2] p/step/with stmt [1] p/step stmt]""")).isEqualTo("[[1] [2] _]");
            assertThat(script.answerTo("p/reset stmt p/step/rows stmt 0")).isEqualTo("[1]");
        }

        @Test
        @DisplayName("a statement that returns no columns runs at every step")
        void runsAtEveryStep() {
            assertThat(script.answerTo("""
                    stmt: p/prepare db {INSERT INTO pets VALUES ($1, $2)}
                    reduce [p/columns stmt p/step/with stmt [1 "a"] p/step/with stmt [2 "b"]]"""))
                    .isEqualTo("[_ _ _]");
            assertThat(script.query("SELECT count(*) FROM pets")).isEqualTo("[2]");
        }

        @Test
        @DisplayName("eval runs a prepared statement, with values and without")
        void evaluatesStatement() {
            prepareThreeRows();

            assertThat(script.answerTo("reduce [p/eval db reduce [stmt 2] p/eval db stmt]"))
                    .isEqualTo("[[1 2] []]");
        }

        @Test
        @DisplayName("a finalized statement is refused, and may outlive its database")
        void finalizes() {
            prepareThreeRows();
            assertThat(script.answerTo("unset? p/finalize stmt")).isEqualTo("#(true)");
            assertThat(script.failureOf("p/step stmt")).isEqualTo("""
                    [command-fail "Invalid Postgres handle!"]""");

            prepareThreeRows();
            assertThat(script.answerTo("p/close db unset? p/finalize stmt")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a handle of another kind is refused")
        void refusesOtherHandles() {
            prepareThreeRows();

            for (String call : new String[]{"p/step db", "p/eval stmt {SELECT 1}", "p/close stmt"}) {
                assertThat(script.failureOf(call)).isEqualTo("""
                        [command-fail "Invalid Postgres handle!"]""");
            }
        }
    }

    @Nested
    @DisplayName("errors and transactions")
    class Transactions {

        @Test
        @DisplayName("an error leaves the connection usable, with the server's state and message")
        void survivesError() {
            script.query("INSERT INTO pets VALUES (1)");

            assertThat(script.failureOf("p/eval db {INSERT INTO pets VALUES (1)}"))
                    .contains("[POSTGRES] 23505 duplicate key value violates unique constraint");
            assertThat(script.query("SELECT 1")).isEqualTo("[1]");
        }

        @Test
        @DisplayName("an error inside BEGIN fails the transaction until ROLLBACK")
        void failsTransaction() {
            script.query("BEGIN");
            assertThat(script.answerTo("p/info/of db")).contains("transaction: open");
            script.query("SELECT 1/0");
            assertThat(script.answerTo("p/info/of db")).contains("transaction: failed");
            assertThat(script.failureOf("p/eval db {SELECT 1}")).contains("[POSTGRES] 25P02 ");
            script.query("ROLLBACK");

            assertThat(script.query("SELECT 1")).isEqualTo("[1]");
        }

        @Test
        @DisplayName("a connection the server ends is 08006, and then closed")
        void losesConnection() {
            AnInterpreterForPostgres other = AnInterpreterForPostgres.openedOn(server);
            String process = script.query("SELECT pg_backend_pid()").replaceAll("\\D", "");
            assertThat(other.query("SELECT pg_terminate_backend(" + process + ", 10000)")).isEqualTo("[#(true)]");

            assertThat(script.failureOf("p/eval db {SELECT 1}")).containsAnyOf("08006", "57P01");
            assertThat(script.failureOf("p/eval db {SELECT 1}")).contains("[POSTGRES] 08003 ");
        }

        @Test
        @DisplayName("COPY is refused both ways, and the connection goes on")
        void refusesCopy() {
            assertThat(script.failureOf("p/exec db {COPY pets FROM STDIN}")).contains("[POSTGRES] ").contains("COPY");
            assertThat(script.failureOf("p/exec db {COPY pets TO STDOUT}")).contains("[POSTGRES] ").contains("COPY");
            assertThat(script.query("SELECT 1")).isEqualTo("[1]");
        }
    }
}
