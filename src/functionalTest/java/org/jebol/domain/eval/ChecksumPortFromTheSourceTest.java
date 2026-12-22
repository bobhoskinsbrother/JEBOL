package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChecksumPortFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String readTheErrorIdFrom(String source) {
        return answerTo("raised: try [" + source + "] raised/id");
    }

    @Test
    @DisplayName("the port opens, and opens open")
    void opens() {
        assertThat(answerTo("""
                port: open checksum://
                reduce [port? port open? port]""")).isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("the method defaults to MD5 however the port is named")
    void defaultsToMd5() {
        assertThat(answerTo("""
                bare: open checksum://
                named: open checksum:md5
                worded: open 'checksum
                reduce [bare/spec/method named/spec/method worded/spec/method]"""))
                .isEqualTo("[md5 md5 md5]");
    }

    @Test
    @DisplayName("a method in the URL is the method the port uses")
    void usesAMethodInTheUrl() {
        assertThat(answerTo("""
                first-port: open checksum:sha1
                second-port: open checksum:sha256
                third-port: open checksum:xxh128
                reduce [
                    first-port/spec/method
                    second-port/spec/method
                    third-port/spec/method
                ]""")).isEqualTo("[sha1 sha256 xxh128]");
    }

    @Test
    @DisplayName("WRITE answers the port, so writes chain")
    void writeAnswersThePort() {
        assertThat(answerTo("""
                port? write open checksum:// #{0BAD}""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("one write sums what CHECKSUM sums")
    void matchesChecksumAfterOneWrite() {
        assertThat(answerTo("""
                port: open checksum://
                write port #{0BAD}
                (checksum #{0BAD} 'md5) = read port""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("two writes sum the two runs joined, which is the point of the port")
    void sumsTheJoinOfTwoWrites() {
        assertThat(answerTo("""
                port: open checksum://
                write port #{0BAD}
                write port #{0BAD}
                (checksum #{0BAD0BAD} 'md5) = read port""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("reading twice answers the same thing, because READ copies the state")
    void answersTheSameReadTwice() {
        assertThat(answerTo("""
                port: open checksum://
                write port #{0BAD}
                first-read: read port
                reduce [first-read = read port first-read = read port]"""))
                .isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("and writing after a read carries on rather than starting again")
    void carriesOnWritingAfterARead() {
        assertThat(answerTo("""
                port: open checksum://
                write port #{0BAD}
                read port
                write port #{0BAD}
                (checksum #{0BAD0BAD} 'md5) = read port""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("CLOSE shuts the port")
    void closeShutsThePort() {
        assertThat(answerTo("""
                port: open checksum://
                not open? close port""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("reading a closed port answers nothing rather than raising")
    void answersNothingWhenClosed() {
        assertThat(answerTo("""
                port: open checksum://
                write port #{0BAD}
                close port
                none? read port""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("opening an open port throws away what was written to it")
    void restartsTheSumWhenOpenedAgain() {
        assertThat(answerTo("""
                port: open checksum://
                write port #{CAFE}
                write open port #{0BAD}
                (checksum #{0BAD} 'md5) = read port""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("UPDATE answers the port and leaves the sum in port/data")
    void updateLeavesTheSumInData() {
        assertThat(answerTo("""
                port: open checksum://
                write port #{0BAD}
                reduce [port? update port (checksum #{0BAD} 'md5) = port/data]"""))
                .isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("READ gives the one binary in port/data, so a later READ changes what an earlier one gave")
    void readGivesTheBinaryInTheDataField() {
        assertThat(answerTo("""
                port: open checksum:md5
                write port {ab}
                first-read: read port
                write port {c}
                second-read: read port
                reduce [same? first-read second-read same? first-read port/data first-read]"""))
                .isEqualTo("[#(true) #(true) #{900150983CD24FB0D6963F7D28E17F72}]");
        assertThat(answerTo("""
                port: open checksum:sha1
                write port {ab}
                first-read: read port
                write port {c}
                update port
                first-read""")).isEqualTo("#{A9993E364706816ABA3E25717850C26C9CD0D89D}");
    }

    @Test
    @DisplayName("opening it again keeps that binary, and closing it lets the binary go unchanged")
    void openKeepsTheBinaryAndCloseLetsItGo() {
        assertThat(answerTo("""
                port: open checksum:md5
                write port {ab}
                first-read: read port
                open port
                reduce [same? first-read read port first-read]"""))
                .isEqualTo("[#(true) #{D41D8CD98F00B204E9800998ECF8427E}]");
        assertThat(answerTo("""
                port: open checksum:md5
                write port {ab}
                first-read: read port
                close port
                reduce [first-read port/data]"""))
                .isEqualTo("[#{187EF4436122D1CC2F40DC2B92F0EBA0} _]");
    }

    @Test
    @DisplayName("the digest goes over what port/data holds, from its position, leaving any bytes past it")
    void writesOverWhatDataHolds() {
        assertThat(answerTo("""
                port: open checksum:md5
                write port {ab}
                port/data: #{0102030405060708090A0B0C0D0E0F101112}
                read port""")).isEqualTo("#{187EF4436122D1CC2F40DC2B92F0EBA01112}");
        assertThat(answerTo("""
                port: open checksum:md5
                write port {ab}
                read port
                port/data: next port/data
                read port
                reduce [index? port/data length? head port/data port/data]"""))
                .isEqualTo("[2 17 #{187EF4436122D1CC2F40DC2B92F0EBA0}]");
        assertThat(answerTo("""
                port: open checksum:md5
                write port {ab}
                first-read: read port
                clear first-read
                read port
                first-read""")).isEqualTo("#{187EF4436122D1CC2F40DC2B92F0EBA0}");
    }

    @Test
    @DisplayName("even when the binary is protected, and a value of another type is replaced")
    void writesOverAProtectedBinaryAndReplacesAnotherType() {
        assertThat(answerTo("""
                port: open checksum:md5
                write port {ab}
                protect read port
                write port {c}
                read port""")).isEqualTo("#{900150983CD24FB0D6963F7D28E17F72}");
        assertThat(answerTo("""
                port: open checksum:md5
                write port {ab}
                port/data: {x}
                read port""")).isEqualTo("#{187EF4436122D1CC2F40DC2B92F0EBA0}");
    }

    @Test
    @DisplayName("every digest method this build has works through the port")
    void worksForEveryMethod() {
        assertThat(answerTo("""
                collect [
                    foreach method [
                        md5 sha1 sha224 sha256 sha384 sha512
                        xxh3 xxh32 xxh64 xxh128
                    ][
                        port: open to url! join "checksum:" form method
                        write port #{0BAD}
                        keep (checksum #{0BAD} method) = read port
                    ]
                ]""")).isEqualTo(
                "[#(true) #(true) #(true) #(true) #(true)"
                        + " #(true) #(true) #(true) #(true) #(true)]");
    }

    @Test
    @DisplayName("WRITE/PART sums only what it counts")
    void writePartCountsBytes() {
        assertThat(answerTo("""
                port: open checksum://
                write/part port #{0BAD} 1
                (checksum #{0B} 'md5) = read port""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("WRITE starts from the value's own index, not from its head")
    void writeStartsAtTheIndex() {
        assertThat(answerTo("""
                port: open checksum://
                write/part port next #{0BAD} 1
                (checksum #{AD} 'md5) = read port""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("two counted writes together sum the whole")
    void sumsTheWholeOfTwoCountedWrites() {
        assertThat(answerTo("""
                port: open checksum://
                write/part port #{0BAD} 1
                write/part port next #{0BAD} 1
                (checksum #{0BAD} 'md5) = read port""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a count of nothing adds nothing")
    void addsNothingForACountOfNothing() {
        assertThat(answerTo("""
                port: open checksum://
                write port #{0BAD}
                before: read port
                before = read write/part port #{CAFE} 0""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a negative count reaches backwards, and stops at the head")
    void reachesBackwardsForANegativeCount() {
        assertThat(answerTo("""
                port: open checksum://
                write port #{0BAD}
                before: read port
                reduce [
                    before = read write/part port #{0BAD} -1
                    (checksum #{0BAD0BAD} 'md5) = read write/part port tail #{0BAD} -2
                ]""")).isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("WRITE/SEEK moves the start, and /PART counts from there")
    void seekMovesTheStart() {
        assertThat(answerTo("""
                port: open checksum://
                (checksum #{0BAD} 'md5)
                    = read write/seek/part port #{CAFE0BAD} 2 2""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a seek backwards from the tail lands in the same place")
    void seekBackwardsFromTheTail() {
        assertThat(answerTo("""
                port: open checksum://
                (checksum #{0BAD} 'md5)
                    = read write/seek/part port tail #{CAFE0BAD} -2 2"""))
                .isEqualTo("#(true)");
    }

    @Test
    @DisplayName("writing something that carries no bytes is an invalid argument")
    void raisesWhenWrittenANumber() {
        assertThat(readTheErrorIdFrom("""
                write checksum:md5 1""")).isEqualTo("invalid-arg");
    }

    @Test
    @DisplayName("a URL may be written to directly, port and all")
    void acceptsAWriteThroughAUrl() {
        assertThat(answerTo("""
                port? write checksum:md5 #{0BAD}""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a scheme nothing serves has no scheme, whichever verb asks")
    void findsNoSchemeForAnUnknownOne() {
        assertThat(readTheErrorIdFrom("""
                read 'nowhere""")).isEqualTo("no-scheme");
        assertThat(readTheErrorIdFrom("""
                write 'nowhere #{00}""")).isEqualTo("no-scheme");
    }
}
