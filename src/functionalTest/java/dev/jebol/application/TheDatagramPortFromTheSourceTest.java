package dev.jebol.application;

import dev.jebol.domain.host.HostService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TheDatagramPortFromTheSourceTest {

    private static String overLoopback(String source) {
        return answerTo("""
                here: open udp://:0
                there: open join udp://127.0.0.1: query here 'local-port
                """ + source);
    }

    private static String answerTo(String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withNetwork(AnInterpreter.socket()),
                message -> { },
                Bounds.standard().grant(HostService.NETWORK));
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String runWithoutTheGrant(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Nested
    @DisplayName("binding, which is what opening one does")
    class Binding {

        @Test
        @DisplayName("answers a port")
        void answersAPort() {
            assertThat(answerTo("""
                    p: open udp://:0
                    also port? p close p"""))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("it is open once bound and shut once closed")
        void openThenClosed() {
            assertThat(answerTo("""
                    p: open udp://:0
                    was: open? p
                    close p
                    reduce [was open? p]"""))
                    .isEqualTo("[#(true) #(false)]");
        }

        @Test
        @DisplayName("a number another socket already holds is refused")
        void refusesANumberAlreadyHeld() {
            assertThat(answerTo("""
                    first-one: open udp://:0
                    address: join udp://: query first-one 'local-port
                    failure: try [open address]
                    close first-one
                    failure/id""")).isEqualTo("no-connect");
        }

        @Test
        @DisplayName("closing releases the assigned number for another socket")
        void releasesTheNumberOnClose() {
            assertThat(answerTo("""
                    first-one: open udp://:0
                    number: query first-one 'local-port
                    close first-one
                    second-one: open join udp://: number
                    also number = query second-one 'local-port close second-one"""))
                    .isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("sending and receiving, over the loopback")
    class SendingAndReceiving {

        @Test
        @DisplayName("a datagram written at one end arrives at the other")
        void reachesThePeer() {
            assertThat(overLoopback("""
                    write there "hello udp"
                    read here
                    got: copy here/data
                    close here close there
                    to string! got"""))
                    .isEqualTo("\"hello udp\"");
        }

        @Test
        @DisplayName("reading answers the port, not the bytes, as the C does")
        void answersThePortOnReading() {
            assertThat(overLoopback("""
                    write there "x"
                    answered: type? read here
                    close here close there
                    answered""")).isEqualTo("#(port!)");
        }

        @Test
        @DisplayName("what arrived is a binary in the port's data")
        void landsTheDatagramInTheData() {
            assertThat(overLoopback("""
                    write there "AB"
                    read here
                    got: copy here/data
                    close here close there
                    reduce [type? got got]"""))
                    .isEqualTo("[#(binary!) #{4142}]");
        }

        @Test
        @DisplayName("two datagrams append cleanly, with nothing wedged between")
        void landsBothOfTwoDatagrams() {
            assertThat(overLoopback("""
                    write there "one"
                    read here
                    write there "two"
                    read here
                    got: copy here/data
                    close here close there
                    to string! got"""))
                    .isEqualTo("\"onetwo\"");
        }

        @Test
        @DisplayName("an empty datagram is a datagram")
        void carriesAnEmptyDatagram() {
            assertThat(overLoopback("""
                    write there ""
                    read here
                    got: length? here
                    close here close there
                    got""")).isEqualTo("0");
        }
    }

    @Nested
    @DisplayName("writing")
    class Writing {

        @Test
        @DisplayName("answers the port so writes chain")
        void answersThePort() {
            assertThat(overLoopback("""
                    answered: port? write there "x"
                    close here close there
                    answered""")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("and leaves none in the data, because the write is done")
        void leavesNoneInTheData() {
            assertThat(overLoopback("""
                    write there "x"
                    left: type? there/data
                    close here close there
                    left""")).isEqualTo("#(none!)");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"5", "0", "-1", "1.5", "[a b]", "none", "true",
                "quote word", "10:30"})
        void refusesAnythingButTextAndBytes(String written) {
            assertThat(overLoopback(String.format("""
                    failure: try [write there %s]
                    close here close there
                    failure/id""", written)))
                    .isEqualTo("invalid-port-arg");
        }
    }

    @Nested
    @DisplayName("what the port reports about itself")
    class WhatItReports {

        @Test
        @DisplayName("nothing buffered is a length of zero")
        void reportsZeroWhenNothingIsBuffered() {
            assertThat(answerTo("""
                    p: open udp://:0
                    measured: length? p
                    close p
                    measured""")).isEqualTo("0");
        }

        @Test
        @DisplayName("and after a read it is how many bytes arrived")
        void reportsTheByteCountAfterARead() {
            assertThat(overLoopback("""
                    write there "abcde"
                    read here
                    measured: length? here
                    close here close there
                    measured""")).isEqualTo("5");
        }
    }

    @Nested
    @DisplayName("the network grant, which binding needs as much as connecting")
    class TheGrant {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"open udp://:41999", "read udp://:41999",
                "write udp://:41999 \"x\""})
        void refusesWithoutIt(String written) {
            assertThat(runWithoutTheGrant("failure: try [" + written + "] failure/id"))
                    .isEqualTo("no-service");
        }
    }
}
