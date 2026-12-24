package org.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TheCommandLineAsRebolsHostReadsItEndToEndTest {

    @TempDir
    Path directory;

    private record Ran(int exitStatus, String printed, String reported) {
    }

    private Ran type(String typed, String... arguments) {
        ByteArrayOutputStream printed = new ByteArrayOutputStream();
        ByteArrayOutputStream reported = new ByteArrayOutputStream();
        int status = Repl.runCommandLine(arguments,
                new ByteArrayInputStream(typed.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(printed, true, StandardCharsets.UTF_8),
                new PrintStream(reported, true, StandardCharsets.UTF_8),
                directory.toString());
        return new Ran(status, printed.toString(StandardCharsets.UTF_8),
                reported.toString(StandardCharsets.UTF_8));
    }

    private Ran run(String... arguments) {
        return type("", arguments);
    }

    private String writeAScript(String named, String source) throws IOException {
        Files.writeString(directory.resolve(named), source);
        return directory.resolve(named).toString();
    }

    @Nested
    @DisplayName("a script works in the user context start made")
    class TheScriptsOwnContext {

        @Test
        @DisplayName("a delivery report includes the first row appended after a missing count")
        void printsTheAppendedDelivery() throws IOException {
            String script = writeAScript("deliveries.r3", """
                    Rebol []
                    orders: [header pens 4 paper]
                    foreach [here: item count] next orders [
                        if item = 'paper [append orders [tape 8]]
                        print [index? here item any [count "missing"]]
                    ]
                    """);

            Ran result = run(script);
            assertThat(result.exitStatus()).isZero();
            assertThat(result.reported()).isEmpty();
            assertThat(result.printed()).isEqualTo("""
                    2 pens 4
                    4 paper missing
                    5 tape 8
                    """);
        }

        @Test
        @DisplayName("a dispatch report deduplicates labels and applies each matching rate once")
        void printsEachMatchingRate() throws IOException {
            String script = writeAScript("rates.r3", """
                    Rebol []
                    labels: unique ["SHIP" "ship" "collect"]
                    rate: func [name [string!] /priority charge [integer!] /zone code [string!]] [
                        print [name code charge]
                    ]
                    foreach label labels [
                        if parse label ["shipping" | "ship" | "collect"] [rate/zone/priority label "NW" 3]
                    ]
                    """);

            Ran result = run(script);
            assertThat(result.exitStatus()).isZero();
            assertThat(result.reported()).isEmpty();
            assertThat(result.printed()).isEqualTo("""
                    SHIP NW 3
                    collect NW 3
                    """);
        }

        @Test
        @DisplayName("a stock report inserts a duplicate row and resumes after a cancelled order")
        void printsTheStockReport() throws IOException {
            String script = writeAScript("stock.r3", """
                    Rebol []
                    rate: 3
                    invoice: func [name quantity /local amount] [
                        if negative? quantity [return rejoin [name ": cancelled"]]
                        amount: quantity * rate
                        rejoin [name ": " amount]
                    ]
                    lines: copy []
                    foreach [name count] ["Pens" 4 "Paper" -1 "Tape" 2] [
                        append lines invoice name count
                    ]
                    insert next lines copy/part lines 1
                    foreach line lines [print line]
                    """);

            Ran result = run(script);
            assertThat(result.exitStatus()).isZero();
            assertThat(result.reported()).isEmpty();
            assertThat(result.printed()).isEqualTo("""
                    Pens: 12
                    Pens: 12
                    Paper: cancelled
                    Tape: 6
                    """);
        }

        @Test
        @DisplayName("an invoice script dispatches a formatter and reports a rejected amount by name")
        void formatsAnInvoiceAndReportsTheFailedCall() throws IOException {
            String script = writeAScript("invoice.r3", """
                    Rebol []
                    catalogue: object [quote-row: func [label amount [integer!]] [
                        rejoin [uppercase copy label ": " amount]
                    ]]
                    dispatch: :do
                    invoice: object [line: none]
                    invoice/line: saved: dispatch 'catalogue/quote-row "paper" (length? [A B C]) * 15
                    print invoice/line
                    print saved
                    problem: try [catalogue/quote-row "ink" "missing"]
                    print [problem/id problem/arg1 problem/arg2]
                    """);

            Ran result = run(script);
            assertThat(result.reported()).isEmpty();
            assertThat(result.exitStatus()).isZero();
            assertThat(result.printed()).isEqualTo("""
                    PAPER: 45
                    PAPER: 45
                    expect-arg quote-row amount
                    """);
        }

        @Test
        @DisplayName("a recursive directory report resumes with the path of each parent")
        void reportsPathsFromNestedFolders() throws IOException {
            String script = writeAScript("report.r3", """
                    Rebol []
                    report: func [tree prefix /local path] [
                        foreach [label children] tree [
                            path: rejoin [prefix label]
                            either block? children [
                                report children join path {/}
                            ] [print [path children]]
                        ]
                    ]
                    report [docs [guide 12 api 9] src [main 31] readme 5] {}
                    """);

            Ran result = run(script);
            assertThat(result.reported()).isEmpty();
            assertThat(result.exitStatus()).isZero();
            assertThat(result.printed()).isEqualTo("""
                    docs/guide 12
                    docs/api 9
                    src/main 31
                    readme 5
                    """);
        }

        @Test
        @DisplayName("a word DO of a string sets is set for the script")
        void holdsAWordThatDoOfAStringSets() throws IOException {
            String script = writeAScript("d.r3", """
                    Rebol []
                    do {zz: 5}
                    probe select system/contexts/user 'zz
                    probe value? 'zz
                    """);

            assertThat(run(script).printed()).isEqualTo("""
                    5
                    #(true)
                    """);
        }

        @Test
        @DisplayName("self is the user context, written in the script or in a string it does")
        void selfIsTheUserContext() throws IOException {
            String script = writeAScript("u.r3", """
                    Rebol []
                    probe same? self system/contexts/user
                    probe same? self lib-local
                    probe same? system/contexts/user do {self}
                    probe find words-of system/contexts/user 'self
                    probe error? try [set 'self 5]
                    """);

            assertThat(run(script).printed()).isEqualTo("""
                    #(true)
                    #(true)
                    #(true)
                    _
                    #(true)
                    """);
        }
    }

    @Nested
    @DisplayName("a script sees the system object as r3's start leaves it")
    class WhatAScriptSees {

        @Test
        @DisplayName("flags, boot level, quiet, its arguments, its title, and the boot finished")
        void includesTheSystemAfterStart() throws IOException {
            String script = writeAScript("s.r3", """
                    Rebol [Title: "Sweep"]
                    probe system/options/flags
                    probe system/options/boot-level
                    probe system/options/quiet
                    probe system/options/args
                    probe system/options/do-arg
                    probe system/script/title
                    probe system/script/args
                    probe equal? ~ system/options/data
                    probe error? try [system/product: 1]
                    probe error? try [system/build/os: 1]
                    probe error? try [system/options/boot-level: 1]
                    probe sys/boot-mezz
                    probe sys/start
                    probe equal? what-dir first split-path system/options/script
                    """);

            Ran ran = run(script, "a", "b c");

            assertThat(ran.printed()).isEqualTo("""
                    [#(true)]
                    full
                    #(true)
                    ["a" "b c"]
                    _
                    "Sweep"
                    ["a" "b c"]
                    #(true)
                    #(true)
                    #(true)
                    #(true)
                    done
                    done
                    #(true)
                    """);
            assertThat(ran.reported()).isEmpty();
            assertThat(ran.exitStatus()).isZero();
        }
    }

    @Nested
    @DisplayName("--do and a script")
    class DoAndAScript {

        @Test
        @DisplayName("a word after --do's code is the script, so a missing one is reported after the code ran")
        void takeTheWordAfterTheCodeAsTheScript() {
            Ran ran = run("--do",
                    "probe system/options/flags probe system/options/quiet "
                            + "probe system/options/script probe system/options/args",
                    "x");

            assertThat(ran.printed()).isEqualTo("""
                    [do #(true)]
                    #(true)
                    %x
                    []
                    """);
            assertThat(ran.reported()).isEqualTo("""

                    ** access error: script not found: %x

                    """);
            assertThat(ran.exitStatus()).isEqualTo(1);
        }

        @Test
        @DisplayName("-- ends the options, and what follows is only arguments")
        void leaveOnlyArgumentsAfterADoubleDash() {
            Ran ran = run("--do", "probe system/options/args", "--", "x", "y");

            assertThat(ran.printed()).isEqualTo("""
                    ["x" "y"]
                    """);
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("the code runs first and then the script")
        void runTheCodeBeforeTheScript() throws IOException {
            String script = writeAScript("n.r3", """
                    Rebol [Title: "T"]
                    print system/script/title
                    """);

            Ran ran = run("--do", "print 1", script);

            assertThat(ran.printed()).isEqualTo("1\nT\n");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("flags come in boot-flags order and --args comes first among the arguments")
        void orderTheFlagsAsBootFlags() {
            Ran ran = run("-s", "--args", "a b", "--do",
                    "probe system/options/flags probe system/options/args", "--", "c");

            assertThat(ran.printed()).isEqualTo("""
                    [args do secure-min #(true)]
                    ["a b" "c"]
                    """);
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("an empty script name is reported molded, with its quotes")
        void acceptAnEmptyScriptName() {
            Ran ran = run("");

            assertThat(ran.reported()).isEqualTo("""

                    ** access error: script not found: %""

                    """);
            assertThat(ran.exitStatus()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("--trace")
    class Traced {

        @Test
        @DisplayName("shows each value from the first of start's to the end of the script, where errors go")
        void tracesFromStart() throws IOException {
            String script = writeAScript("traced.r3", """
                    Rebol []
                    double: func [n] [n * 2]
                    print double 21
                    """);

            Ran ran = run("--trace", "-q", script);

            assertThat(ran.exitStatus()).isZero();
            assertThat(ran.printed()).isEqualTo("42\n");
            assertThat(ran.reported()).startsWith("""
                        1: if : native! [condition true-branch /only]
                        2: any : native! [block]
                        3: [no-color no-color: get-env 'NO_COLOR]
                          --> any
                    """.indent(0));
            assertThat(ran.reported().replaceAll("(?m)^ +", "")).contains("""
                    --> double
                    1: n : 21
                    2: * : op! [value1 value2]
                    3: 2
                    --> *
                    <-- * == 42
                    <-- double == 42
                    --> print
                    """);
        }

        @Test
        @DisplayName("ends where the script turns it off")
        void endsWhereScriptTurnsItOff() throws IOException {
            String script = writeAScript("off.r3", """
                    Rebol []
                    trace off
                    print 1
                    """);

            Ran ran = run("-t", "-q", script);

            assertThat(ran.printed()).isEqualTo("1\n");
            assertThat(ran.reported()).contains("--> trace").doesNotContain("--> print\n");
        }
    }

    @Nested
    @DisplayName("what the host does after start")
    class AfterStart {

        @Test
        @DisplayName("--halt opens the console after the script, in the context the script set its words in")
        void halts() throws IOException {
            String script = writeAScript("xs.r3", """
                    Rebol []
                    x: 5 f: does [x]
                    """);

            Ran ran = type("""
                    x
                    x: 6
                    f
                    foo: 3 foo
                    """, "-h", script);

            assertThat(ran.printed()).isEqualTo(
                    ">> == 5\n\n>> == 6\n\n>> == 6\n\n>> == 3\n\n>> ");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("a boot level below mods never reaches start, so --do does not run and the console opens")
        void skipsStartBelowMods() {
            Ran ran = run("--boot", "base", "--do", "print 1");

            assertThat(ran.printed()).isEqualTo(">> ");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("--cgi reports an error and still leaves with nought")
        void cgiLeavesWithNought() {
            Ran ran = run("--cgi", "--do", "1 / 0");

            assertThat(ran.reported()).isEqualTo("""

                    ** Math error: attempt to divide by zero
                    ** Where: / do if -apply-
                    ** Near: / 0

                    """);
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("--halt after an error opens the console rather than leaving")
        void opensTheConsoleOnAnErrorWithHalt() throws IOException {
            String script = writeAScript("n.r3", """
                    Rebol []
                    """);

            Ran ran = type("print 2\n", "-h", "--do", "1 / 0", script);

            assertThat(ran.reported()).isEqualTo("""

                    ** Math error: attempt to divide by zero
                    ** Where: / do if -apply-
                    ** Near: / 0

                    """);
            assertThat(ran.printed()).isEqualTo(">> 2\n>> ");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("SECURE's bulk form works, its policy words being bound to their object")
        void secureAllowWorks() {
            Ran ran = run("--do", "secure allow probe 1");

            assertThat(ran.printed()).isEqualTo("1\n");
            assertThat(ran.exitStatus()).isZero();
        }
    }

    @Nested
    @DisplayName("JEBOL's own switches")
    class JebolsOwnSwitches {

        @Test
        @DisplayName("a relative script under --root is found, wherever the directory's real path lies")
        void findARelativeScriptUnderARoot() throws IOException {
            writeAScript("r.r3", """
                    Rebol []
                    print {found}
                    """);

            Ran ran = run("--root", directory.toString(), "r.r3");

            assertThat(ran.printed()).isEqualTo("found\n");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("the launcher is visible and readable inside a root, so start resolves it and says nothing")
        void readTheLauncherInsideARoot() {
            Ran ran = run("-s", "--root", directory.toString(), "--do", """
                    b: system/options/boot
                    probe exists? b
                    probe (file-checksum b 'md5) = checksum read b 'md5
                    probe 0 < length? read b""");

            assertThat(ran.printed()).isEqualTo("file\n#(true)\n#(true)\n");
            assertThat(ran.exitStatus()).isZero();
        }

        @Test
        @DisplayName("--data reaches start as REBOL_HOME, so the data folder is the one named")
        void setRebolHomeWithTheDataSwitch() throws IOException {
            Files.createDirectories(directory.resolve("kept"));

            Ran ran = run("--root", directory.toString(), "--data", "/kept/", "--do", """
                    probe system/options/data probe system/options/modules""");

            assertThat(ran.printed()).isEqualTo("%/kept/\n%/kept/modules/\n");
        }
    }
}
