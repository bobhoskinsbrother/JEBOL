package org.jebol.application;

import org.jebol.domain.host.HostService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class TheDatagramPortFromTheSourceTest {

    private static final AtomicInteger NEXT = new AtomicInteger(41_500);

    private static int findAFreePortNumber() {
        return NEXT.incrementAndGet();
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
            assertThat(answerTo("port? open udp://:" + findAFreePortNumber()))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("it is open once bound and shut once closed")
        void openThenClosed() {
            assertThat(answerTo(String.format("""
                    p: open udp://:%d
                    was: open? p
                    close p
                    reduce [was open? p]""", findAFreePortNumber())))
                    .isEqualTo("[#(true) #(false)]");
        }

        @Test
        @DisplayName("a number another socket already holds is refused")
        void refusesANumberAlreadyHeld() {
            int held = findAFreePortNumber();
            assertThat(answerTo(String.format("""
                    first-one: open udp://:%d
                    failure: try [open udp://:%d]
                    close first-one
                    failure/id""", held, held))).isEqualTo("no-connect");
        }
    }

    @Nested
    @DisplayName("sending and receiving, over the loopback")
    class SendingAndReceiving {

        @Test
        @DisplayName("a datagram written at one end arrives at the other")
        void reachesThePeer() {
            int listening = findAFreePortNumber();
            assertThat(answerTo(String.format("""
                    here: open udp://:%d
                    there: open udp://127.0.0.1:%d
                    write there "hello udp"
                    read here
                    got: copy here/data
                    close here close there
                    to string! got""", listening, listening)))
                    .isEqualTo("\"hello udp\"");
        }

        @Test
        @DisplayName("reading answers the port, not the bytes, as the C does")
        void answersThePortOnReading() {
            int listening = findAFreePortNumber();
            assertThat(answerTo(String.format("""
                    here: open udp://:%d
                    there: open udp://127.0.0.1:%d
                    write there "x"
                    answered: type? read here
                    close here close there
                    answered""", listening, listening))).isEqualTo("#(port!)");
        }

        @Test
        @DisplayName("what arrived is a binary in the port's data")
        void landsTheDatagramInTheData() {
            int listening = findAFreePortNumber();
            assertThat(answerTo(String.format("""
                    here: open udp://:%d
                    there: open udp://127.0.0.1:%d
                    write there "AB"
                    read here
                    got: copy here/data
                    close here close there
                    reduce [type? got got]""", listening, listening)))
                    .isEqualTo("[#(binary!) #{4142}]");
        }

        @Test
        @DisplayName("two datagrams append cleanly, with nothing wedged between")
        void landsBothOfTwoDatagrams() {
            int listening = findAFreePortNumber();
            assertThat(answerTo(String.format("""
                    here: open udp://:%d
                    there: open udp://127.0.0.1:%d
                    write there "one"
                    read here
                    write there "two"
                    read here
                    got: copy here/data
                    close here close there
                    to string! got""", listening, listening)))
                    .isEqualTo("\"onetwo\"");
        }

        @Test
        @DisplayName("an empty datagram is a datagram")
        void carriesAnEmptyDatagram() {
            int listening = findAFreePortNumber();
            assertThat(answerTo(String.format("""
                    here: open udp://:%d
                    there: open udp://127.0.0.1:%d
                    write there ""
                    read here
                    got: length? here
                    close here close there
                    got""", listening, listening))).isEqualTo("0");
        }
    }

    @Nested
    @DisplayName("writing")
    class Writing {

        @Test
        @DisplayName("answers the port so writes chain")
        void answersThePort() {
            assertThat(answerTo(String.format("""
                    p: open udp://127.0.0.1:%d
                    answered: port? write p "x"
                    close p
                    answered""", findAFreePortNumber()))).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("and leaves none in the data, because the write is done")
        void leavesNoneInTheData() {
            assertThat(answerTo(String.format("""
                    p: open udp://127.0.0.1:%d
                    write p "x"
                    left: type? p/data
                    close p
                    left""", findAFreePortNumber()))).isEqualTo("#(none!)");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"5", "0", "-1", "1.5", "[a b]", "none", "true",
                "quote word", "10:30"})
        void refusesAnythingButTextAndBytes(String written) {
            assertThat(answerTo(String.format("""
                    p: open udp://127.0.0.1:%d
                    failure: try [write p %s]
                    close p
                    failure/id""", findAFreePortNumber(), written)))
                    .isEqualTo("invalid-port-arg");
        }
    }

    @Nested
    @DisplayName("what the port reports about itself")
    class WhatItReports {

        @Test
        @DisplayName("nothing buffered is a length of zero")
        void reportsZeroWhenNothingIsBuffered() {
            assertThat(answerTo(String.format("""
                    p: open udp://:%d
                    measured: length? p
                    close p
                    measured""", findAFreePortNumber()))).isEqualTo("0");
        }

        @Test
        @DisplayName("and after a read it is how many bytes arrived")
        void reportsTheByteCountAfterARead() {
            int listening = findAFreePortNumber();
            assertThat(answerTo(String.format("""
                    here: open udp://:%d
                    there: open udp://127.0.0.1:%d
                    write there "abcde"
                    read here
                    measured: length? here
                    close here close there
                    measured""", listening, listening))).isEqualTo("5");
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
