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
class ThePostgresSchemeTest {

    private final PostgresServer server;

    private final AnInterpreterForPostgres script = AnInterpreterForPostgres.create();

    ThePostgresSchemeTest(PostgresServer server) {
        this.server = server;
        script.answerTo("system/options/log/postgres: 0");
        openPort("");
    }

    private void openPort(String options) {
        assertThat(script.answerTo("pg: open " + server.url() + options + " port? pg")).isEqualTo("#(true)");
    }

    private String write(String data, String wanted) {
        return script.answerTo("r: write pg " + data + " " + wanted);
    }

    @Nested
    @DisplayName("open and close")
    class Opening {

        @Test
        @DisplayName("the port's ref is the url without its password")
        void hidesPassword() {
            assertThat(script.answerTo("pg/spec/ref"))
                    .isEqualTo("postgres://postgres@localhost:" + server.port());
        }

        @Test
        @DisplayName("the database is the url's path")
        void opensTheDatabaseNamed() {
            assertThat(script.answerTo("e: try [open postgres://postgres:password@localhost:" + server.port()
                    + "/nowhere] reduce [e/type e/id e/arg1/sql-state]")).isEqualTo("""
                    [Access protocol "3D000"]""");
        }

        @Test
        @DisplayName("a wrong password is the server's error, with its fields")
        void reportsWrongPassword() {
            assertThat(script.answerTo("e: try [open postgres://postgres:wrong@localhost:" + server.port()
                    + "] reduce [e/id e/arg1/sql-state e/arg1/severity]")).isEqualTo("""
                    [protocol "28P01" "FATAL"]""");
        }

        @Test
        @DisplayName("close ends it, a write then is not-open, and open opens it again")
        void reopens() {
            assertThat(script.answerTo("""
                    was: open? pg
                    close pg
                    e: try [write pg "SELECT 1"]
                    closed: open? pg
                    open pg
                    r: write pg "SELECT 1"
                    reduce [was e/id closed r/rows]""")).isEqualTo("""
                    [#(true) not-open #(false) ["1"]]""");
        }

        @Test
        @DisplayName("open on an open port returns it, and its connection stays")
        void opensOnce() {
            assertThat(script.answerTo("""
                    db: pg/extra/db
                    reduce [same? pg open pg same? db pg/extra/db]""")).isEqualTo("[#(true) #(true)]");
        }

        @Test
        @DisplayName("insert, take and pick are no actions of this port")
        void hasNoOtherActions() {
            assertThat(script.answerTo("""
                    collect [
                        foreach action [[insert pg "SELECT 1"] [take pg] [pick pg 1]] [
                            e: try action
                            keep e/id
                        ]
                    ]""")).isEqualTo("[no-port-action no-port-action no-port-action]");
        }

        @Test
        @DisplayName("SECURE is asked about the url without its password")
        void asksSecure() {
            assertThat(script.answerTo("""
                    secure [net throw]
                    e: try [open postgres://ann:hidden@localhost:1/shop]
                    reduce [e/type e/id not none? find mold e "ann" find mold e "hidden"]"""))
                    .isEqualTo("[Access security #(true) _]");
        }

        @Test
        @DisplayName("TERMINATE closes the port and returns it, and SYNC returns none")
        void terminates() {
            assertThat(script.answerTo("reduce [write pg 'SYNC same? pg write pg 'TERMINATE open? pg]"))
                    .isEqualTo("[_ #(true) #(false)]");
        }
    }

    @Nested
    @DisplayName("write with a string")
    class Writing {

        @Test
        @DisplayName("gives the rows as text, flat, with the tag and its count")
        void givesResult() {
            assertThat(write("{SELECT 42 AS answer, NULL, ''}",
                    "reduce [r/rows r/command-tag r/row-count r/more? r/row-mode r/decode r/notices]"))
                    .isEqualTo("""
                            [["42" _ ""] "SELECT 1" 1 #(false) flat off []]""");
        }

        @Test
        @DisplayName("describes the columns, and gives the server's settings")
        void describesColumns() {
            assertThat(write("{SELECT 1::int4 AS i}", "c: r/columns/1 reduce [c/name c/type-oid c/type-size c/format]"))
                    .isEqualTo("""
                            ["i" 23 4 0]""");
            assertThat(script.answerTo("find/match r/runtime/server_version {18.7}")).isNotEqualTo("_");
        }

        @Test
        @DisplayName("joins the results of several statements under the last one's tag")
        void joinsResults() {
            assertThat(write("{SELECT 42 AS a; SELECT 'x' AS b, 'y' AS c}",
                    "reduce [r/rows length? r/columns r/command-tag]")).isEqualTo("""
                    [["42" "x" "y"] 3 "SELECT 1"]""");
        }

        @Test
        @DisplayName("gives none for an empty string")
        void givesNoneForNothing() {
            assertThat(write("{}", "r")).isEqualTo("_");
        }

        @Test
        @DisplayName("gives the count of an insert, and the notices")
        void givesCountAndNotices() {
            assertThat(write("{CREATE TEMP TABLE t (v text); INSERT INTO t VALUES ('a'), ('b')}",
                    "reduce [r/command-tag r/row-count r/rows]")).isEqualTo("""
                    ["INSERT 0 2" 2 []]""");
            assertThat(write("{DO $$ BEGIN RAISE NOTICE 'hi'; END $$}",
                    "n: r/notices/1 reduce [n/severity n/message]")).isEqualTo("""
                    ["NOTICE" "hi"]""");
        }

        @Test
        @DisplayName("raises access/protocol with the server's fields, and the port goes on")
        void raisesFields() {
            assertThat(script.answerTo("""
                    e: try [write pg {SELEC 1}]
                    m: e/arg1
                    reduce [e/type e/id m/severity m/sql-state m/position m/message
                        same? m pg/extra/last-error open? pg]""")).isEqualTo("""
                    [Access protocol "ERROR" "42601" "1" {syntax error at or near "SELEC"} #(true) #(true)]""");
            assertThat(write("{SELECT 7}", "r/rows")).isEqualTo("""
                    ["7"]""");
        }

        @Test
        @DisplayName("a query that takes too long is access/timeout, and the next is not given its rows")
        void timesOut() {
            openPort("?query-timeout=1");

            assertThat(script.answerTo("""
                    e: try [write pg {SELECT 'late', pg_sleep(600)}]
                    r: write pg {SELECT 'next'}
                    reduce [e/id r/rows]""")).isEqualTo("""
                    [timeout ["next"]]""");
        }
    }

    @Nested
    @DisplayName("row= and decode=")
    class Shaping {

        private static final String TYPED =
                "{SELECT 1::int4 AS i, true AS t, 1.5::float8 AS f, '2023-10-26'::date AS d, '10:00'::time AS c}";

        @Test
        @DisplayName("block and map shape each row")
        void shapesRows() {
            openPort("?row=block");
            assertThat(write("{SELECT 1 AS a, 2 AS b UNION SELECT 3, 4 ORDER BY 1}", "r/rows")).isEqualTo("""
                    [["1" "2"] ["3" "4"]]""");
            openPort("?row=map&decode=basic");
            assertThat(write(TYPED, "m: r/rows/1 reduce [m/i m/t m/f m/d m/c]")).isEqualTo("""
                    [1 #(true) 1.5 26-Oct-2023 "10:00:00"]""");
        }

        @Test
        @DisplayName("decode=basic decodes numbers, logic and dates, and leaves the rest as text")
        void decodesBasicTypes() {
            openPort("?decode=basic");
            assertThat(write("""
                    {SELECT 1::int2, 2::int8, 1.5::real, 2.25::numeric, false, NULL::int,
                        ' a '::text, '2023-10-26 10:00:00'::timestamp}""", "r/rows")).isEqualTo("""
                    [1 2 1.5 2.25 #(false) _ " a " "2023-10-26 10:00:00"]""");
        }

        @Test
        @DisplayName("a column whose name is no word is a string key in a map")
        void keysByAwkwardNames() {
            openPort("?row=map");
            assertThat(write("""
                    {SELECT 1 AS "my shop", 2 AS b, 3 AS "4"}""",
                    "m: r/rows/1 reduce [select m {my shop} m/b select m {4}]")).isEqualTo("""
                    ["1" "2" "3"]""");
        }

        @Test
        @DisplayName("without decode everything is text")
        void leavesText() {
            assertThat(write(TYPED, "r/rows")).isEqualTo("""
                    ["1" "t" "1.5" "2023-10-26" "10:00:00"]""");
        }
    }

    @Nested
    @DisplayName("write with a block")
    class Forms {

        @Test
        @DisplayName("EXEC sends its values as FORM writes them, and looks no word up")
        void executes() {
            assertThat(write("[EXEC {SELECT $1::text, $2::bool, $3::int, $4::int} [abc #(true) #(none) 5]]",
                    "r/rows")).isEqualTo("""
                    ["abc" "t" _ "5"]""");
        }

        @Test
        @DisplayName("PREPARE, EXECUTE and DEALLOCATE keep a statement by name")
        void preparesByName() {
            assertThat(script.answerTo("""
                    a: write pg [PREPARE st "SELECT $1::int, $2::text" [23 25]]
                    b: write pg [EXECUTE st [2 "two"]]
                    c: try [write pg [PREPARE st "SELECT 1"]]
                    d: write pg [DEALLOCATE st]
                    e: try [write pg [EXECUTE st [2 "two"]]]
                    reduce [a b/rows c/arg1/sql-state d e/arg1/sql-state]""")).isEqualTo("""
                    [_ ["2" "two"] "42P05" _ "26000"]""");
        }

        @Test
        @DisplayName("CURSOR and FETCH read a result in parts inside a transaction")
        void readsInParts() {
            assertThat(script.answerTo("""
                    write pg "BEGIN"
                    r: write pg [CURSOR c "SELECT generate_series(1, 7) AS n" [] 3]
                    got: reduce [copy r/rows r/more? r/command-tag]
                    loop 3 [
                        r: write pg [FETCH c]
                        repend got [copy r/rows r/more? r/command-tag r/columns/1/name]
                    ]
                    write pg [CLOSE-CURSOR c]
                    write pg "COMMIT"
                    got""")).isEqualTo("""
                    [["1" "2" "3"] #(true) _ ["4" "5" "6"] #(true) _ "n" ["7"] #(false) "SELECT 1" "n" [] #(false) "SELECT 0" "n"]""");
        }

        @Test
        @DisplayName("outside a transaction the cursor ends with its statement")
        void losesCursor() {
            assertThat(script.answerTo("""
                    write pg [CURSOR c "SELECT generate_series(1, 7)" [] 3]
                    e: try [write pg [FETCH c]]
                    reduce [e/arg1/sql-state]""")).isEqualTo("""
                    ["34000"]""");
        }

        @Test
        @DisplayName("any other block is refused, with the scheme's message")
        void refusesOtherForms() {
            assertThat(script.answerTo("""
                    e: try [write pg [DROP everything]]
                    f: try [write pg [FETCH nothing]]
                    g: try [write pg [EXEC 1]]
                    reduce [e/id e/arg1/message f/arg1/message g/arg1/message]""")).isEqualTo("""
                    [protocol "Unsupported write block form: [DROP everything]" "Unknown cursor id: nothing" "EXEC expects SQL string as second item"]""");
        }
    }

    @Nested
    @DisplayName("ASYNC, ASYNC-STREAM, LISTEN and cancel")
    class Later {

        private void defineCallbacks() {
            script.answerTo("""
                    seen: copy []
                    ended: 0
                    on-row: func [row] [append seen row]
                    on-done: func [r] [append/only seen r/rows ended: ended + 1]
                    on-error: func [e] [append seen e/sql-state ended: ended + 1]
                    on-complete: func [r] [append seen r/command-tag]""");
        }

        private String seenAfter(int requests) {
            return script.answerTo("while [ended < " + requests + "] [wait pg] seen");
        }

        @Test
        @DisplayName("write returns the request at once, and requests finish in order while the script waits")
        void answersInOrder() {
            defineCallbacks();

            assertThat(script.answerTo("""
                    a: write pg [ASYNC "SELECT 1" :on-done :on-error]
                    write pg [ASYNC "SELECT * FROM nowhere" :on-done :on-error]
                    write pg [ASYNC "SELECT 3" :on-done :on-error]
                    reduce [a/status a/id ended]""")).isEqualTo("[pending 1 0]");
            assertThat(seenAfter(3)).isEqualTo("""
                    [["1"] "42P01" ["3"]]""");
            assertThat(script.answerTo("a/status")).isEqualTo("done");
        }

        @Test
        @DisplayName("a plain write waits for the requests before it, and their callbacks for the next WAIT")
        void writesAfterRequests() {
            defineCallbacks();

            assertThat(script.answerTo("""
                    write pg "CREATE TEMP TABLE steps (n int)"
                    write pg [ASYNC-STREAM "SELECT generate_series(1, 9)" :on-row :on-done :on-error 2]
                    write pg [ASYNC "INSERT INTO steps VALUES (1)" :on-done :on-error]
                    r: write pg "SELECT count(*) FROM steps"
                    reduce [r/rows ended length? seen]""")).isEqualTo("""
                    [["1"] 0 0]""");
            assertThat(seenAfter(2)).isEqualTo("""
                    ["1" "2" "3" "4" "5" "6" "7" "8" "9" [] []]""");
        }

        @Test
        @DisplayName("a stream gives each row, then done, then complete, whole or in parts, in no transaction left open")
        void streams() {
            for (String size : new String[]{"", "4"}) {
                defineCallbacks();
                script.answerTo("write pg [ASYNC-STREAM {SELECT generate_series(1, 5)}"
                        + " :on-row :on-done :on-error :on-complete " + size + "]");

                assertThat(seenAfter(1)).startsWith("""
                        ["1" "2" "3" "4" "5" [] "SELECT""");
                assertThat(write("{SELECT 1}", "p/info/of pg/extra/db")).contains("transaction: idle");
            }
        }

        @Test
        @DisplayName("a stream in parts gives every row at each side of a part's size, and none of none")
        void streamsEverySize() {
            for (int rows : new int[]{0, 1, 2, 3, 4, 6, 7}) {
                defineCallbacks();
                script.answerTo("write pg [ASYNC-STREAM {SELECT generate_series(1, " + rows
                        + ")} :on-row :on-done :on-error 3]");
                seenAfter(1);

                assertThat(script.answerTo("length? seen")).isEqualTo(String.valueOf(rows + 1));
            }
        }

        @Test
        @DisplayName("closing a port with a stream half read does not hang")
        void closesHalfway() {
            defineCallbacks();

            assertThat(script.answerTo("""
                    write pg [ASYNC-STREAM "SELECT generate_series(1, 100)" :on-row :on-done :on-error 2]
                    while [empty? seen] [wait pg]
                    close pg
                    open? pg""")).isEqualTo("#(false)");
        }

        @Test
        @DisplayName("cancel stops a stream that waits between its parts")
        void cancelsBetweenParts() {
            defineCallbacks();

            assertThat(script.answerTo("""
                    write pg [ASYNC-STREAM "SELECT generate_series(1, 100)" :on-row :on-done :on-error 2]
                    while [empty? seen] [wait pg]
                    p/cancel pg""")).isEqualTo("#(true)");
            assertThat(script.answerTo("while [ended < 1] [wait pg] last seen")).contains("57014");
            assertThat(write("{SELECT 7}", "r/rows")).isEqualTo("""
                    ["7"]""");
        }

        @Test
        @DisplayName("a stream that fails gives the rows before it, then the error")
        void failsMidStream() {
            defineCallbacks();
            script.answerTo("""
                    write pg [ASYNC-STREAM "SELECT 1 / (3 - n) FROM generate_series(1, 5) n" :on-row :on-done :on-error 1]""");

            assertThat(seenAfter(1)).isEqualTo("""
                    ["0" "1" "22012"]""");
            assertThat(write("{SELECT 7}", "r/rows")).isEqualTo("""
                    ["7"]""");
        }

        @Test
        @DisplayName("a callback may be a function as well as a word that has one")
        void takesFunctions() {
            defineCallbacks();
            script.answerTo("""
                    write pg reduce ['ASYNC-STREAM "SELECT 1" :on-row :on-done :on-error]
                    write pg reduce ['ASYNC "SELECT 2" 'on-done 'on-error]""");

            assertThat(seenAfter(2)).isEqualTo("""
                    ["1" [] ["2"]]""");
        }

        @Test
        @DisplayName("a callback that fails is dropped, and the next one runs")
        void dropsACallbacksFailure() {
            defineCallbacks();
            script.answerTo("""
                    failing: func [r] [1 / 0]
                    write pg [ASYNC "SELECT 1" :failing :on-error]
                    write pg [ASYNC "SELECT 2" :on-done :on-error]""");

            assertThat(seenAfter(1)).isEqualTo("""
                    [["2"]]""");
        }

        @Test
        @DisplayName("a block form can be given with ASYNC")
        void runsFormsLater() {
            defineCallbacks();
            script.answerTo("""
                    write pg [ASYNC [PREPARE st "SELECT $1::int + 1"] :on-complete :on-error]
                    write pg [ASYNC [EXECUTE st [41]] :on-done :on-error]
                    write pg [ASYNC [EXEC "SELECT $1::text" ["later"]] :on-done :on-error]""");

            assertThat(script.answerTo("while [ended < 2] [wait pg] skip tail seen -2")).isEqualTo("""
                    [["42"] ["later"]]""");
        }

        @Test
        @DisplayName("cancel on a closed port is false")
        void cancelsNothingWhenClosed() {
            assertThat(script.answerTo("close pg p/cancel pg")).isEqualTo("#(false)");
        }

        @Test
        @DisplayName("cancel ends the running query with 57014, and the port goes on")
        void cancels() {
            defineCallbacks();

            assertThat(script.answerTo("""
                    before: p/cancel pg
                    write pg [ASYNC "SELECT pg_sleep(600)" :on-done :on-error]
                    reduce [before p/cancel pg]""")).isEqualTo("[#(false) #(true)]");
            assertThat(seenAfter(1)).isEqualTo("""
                    ["57014"]""");
            assertThat(write("{SELECT 7}", "r/rows")).isEqualTo("""
                    ["7"]""");
        }

        @Test
        @DisplayName("listen calls back for a NOTIFY from this session or another, with no query running")
        void listens() {
            assertThat(script.answerTo("""
                    heard: copy []
                    on-note: func [n] [append heard n/payload append heard n/channel]
                    p/listen pg "news" :on-note
                    other: open %s
                    p/notify other "news" "it's one"
                    while [empty? heard] [wait pg]
                    p/notify pg "news" "two"
                    while [4 > length? heard] [wait pg]
                    heard""".formatted(server.url()))).isEqualTo("""
                    ["it's one" "news" "two" "news"]""");
        }

        @Test
        @DisplayName("unlisten forgets the handlers")
        void unlistens() {
            defineCallbacks();

            assertThat(script.answerTo("""
                    p/listen pg "news" :on-row
                    p/unlisten pg "news"
                    p/notify pg "news" "unheard"
                    write pg [ASYNC "SELECT 1" :on-done :on-error]
                    while [ended < 1] [wait pg]
                    seen""")).isEqualTo("""
                    [["1"]]""");
        }
    }
}
