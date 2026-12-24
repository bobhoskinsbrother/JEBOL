package org.jebol.application;

import org.jebol.domain.host.HostService;
import org.jebol.domain.host.LocationMoves;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationPrecision;
import org.jebol.domain.host.LocationRequest;
import org.jebol.domain.host.LocationWatch;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.host.Position;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;

class AScriptReadsWhereItIsTest {

    private static final ZonedDateTime NOON = ZonedDateTime.of(2026, 12, 7, 12, 30, 15, 0, ZoneOffset.ofHours(1));

    private static final Position BRANDENBURG_GATE = new Position(52.5163, 13.3777, 12.5, OptionalDouble.of(34.0),
            NOON, LocationPrecision.FINE);

    private static final class APlatformThatKnowsWhereItIs implements LocationPort {

        private final List<LocationRequest> asked = new ArrayList<>();
        private final List<Duration> waited = new ArrayList<>();
        private Position here = BRANDENBURG_GATE;
        private Optional<RuntimeException> refusal = Optional.empty();
        private Optional<LocationMoves> watching = Optional.empty();
        private int stopped;

        @Override
        public Position read(LocationRequest request, Duration timeout) {
            asked.add(request);
            waited.add(timeout);
            refusal.ifPresent(refused -> {
                throw refused;
            });
            return here;
        }

        @Override
        public LocationWatch watch(LocationRequest request, LocationMoves moves) {
            asked.add(request);
            refusal.ifPresent(refused -> {
                throw refused;
            });
            watching = Optional.of(moves);
            return () -> stopped++;
        }

        private void move(Position to) {
            watching.orElseThrow().moved(to);
        }
    }

    private static Interpreter grantedOn(LocationPort platform, HostService... services) {
        Bounds bounds = Bounds.standard();
        for (HostService service : services) {
            bounds = bounds.grant(service);
        }
        return Interpreter.createOn(AnInterpreter.standardPorts().withLocation(platform), OutputPort.discard(),
                bounds);
    }

    private static Interpreter grantedOn(LocationPort platform) {
        return grantedOn(platform, HostService.LOCATION, HostService.LOCATION_ALWAYS);
    }

    private static String answer(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String errorId(Interpreter interpreter, String source) {
        return answer(interpreter, "e: try [" + source + "] e/id");
    }

    @Nested
    @DisplayName("reading one position")
    class Reading {

        @Test
        @DisplayName("read location:// answers an object of latitude, longitude, accuracy, altitude, time and precision")
        void readAnswersPosition() {
            assertThat(answer(grantedOn(new APlatformThatKnowsWhereItIs()), """
                    here: read location://
                    reduce [here/latitude here/longitude here/accuracy here/altitude here/time here/precision]"""))
                    .isEqualTo("[52.5163 13.3777 12.5 34.0 7-Dec-2026/12:30:15+1:00 fine]");
        }

        @Test
        @DisplayName("a platform that gives no altitude answers none for it")
        void noAltitude() {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            platform.here = new Position(1.5, 2.5, 3000.0, OptionalDouble.empty(), NOON, LocationPrecision.COARSE);
            assertThat(answer(grantedOn(platform), """
                    here: read location://
                    reduce [type? here/altitude here/precision]""")).isEqualTo("[#(none!) coarse]");
        }

        @Test
        @DisplayName("read waits as long as the port's timeout, 30 seconds unless its spec says otherwise")
        void readWaitsForTimeout() {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            answer(grantedOn(platform), """
                    read location://
                    read make port! [scheme: 'location timeout: 5]
                    read make port! [scheme: 'location timeout: 0:01:00]""");
            assertThat(platform.waited).containsExactly(Duration.ofSeconds(30), Duration.ofSeconds(5),
                    Duration.ofMinutes(1));
        }

        @Test
        @DisplayName("no position in time is an access timeout")
        void timeout() {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            platform.refusal = Optional.of(new LocationPort.TimedOut());
            assertThat(answer(grantedOn(platform), """
                    e: try [read location://fine]
                    reduce [e/type e/id e/arg1]""")).isEqualTo("[Access timeout location://fine]");
        }

        @Test
        @DisplayName("location:// is read, never written")
        void neverWritten() {
            assertThat(errorId(grantedOn(new APlatformThatKnowsWhereItIs()), "write location:// 1"))
                    .isEqualTo("no-port-action");
        }
    }

    @Nested
    @DisplayName("the URL")
    class TheUrl {

        @Test
        @DisplayName("each spelling asks for its precision, and always as its last word")
        void eachSpelling() {
            List<String> spellings = List.of("location://", "location://coarse", "location://fine", "location:fine",
                    "location:coarse", "location://always", "location://coarse/always", "location://fine/always",
                    "location:fine/always");
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            Interpreter interpreter = grantedOn(platform);
            for (String spelling : spellings) {
                answer(interpreter, "read " + spelling);
            }
            LocationRequest coarse = new LocationRequest(LocationPrecision.COARSE, false);
            LocationRequest fine = new LocationRequest(LocationPrecision.FINE, false);
            LocationRequest coarseAlways = new LocationRequest(LocationPrecision.COARSE, true);
            LocationRequest fineAlways = new LocationRequest(LocationPrecision.FINE, true);
            assertThat(platform.asked).containsExactly(coarse, coarse, fine, fine, coarse, coarseAlways,
                    coarseAlways, fineAlways, fineAlways);
        }

        @Test
        @DisplayName("any other word, or always anywhere but last, is an invalid spec")
        void otherWords() {
            for (String spelling : List.of("location://exact", "location://always/fine", "location://fine/coarse",
                    "location://fine/always/always")) {
                APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
                assertThat(errorId(grantedOn(platform), "read " + spelling)).as(spelling).isEqualTo("invalid-spec");
                assertThat(platform.asked).as(spelling).isEmpty();
            }
        }
    }

    @Nested
    @DisplayName("hearing moves")
    class HearingMoves {

        private static final String LISTEN = """
                heard: copy []
                p: open location://fine
                p/awake: func [event] [append heard reduce [to word! event/type p/data/latitude] false]
                """;

        @Test
        @DisplayName("each move is a read event with the newest position in port/data")
        void eachMoveIsRead() {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN);
            platform.move(BRANDENBURG_GATE);
            assertThat(answer(interpreter, "wait [p 0.1] heard")).isEqualTo("[read 52.5163]");
            assertThat(platform.asked).containsExactly(new LocationRequest(LocationPrecision.FINE, false));
        }

        @Test
        @DisplayName("wait keeps waiting while the port's awake answers false, and returns when it answers true")
        void awakeDecidesWhenWaitReturns() throws InterruptedException {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            CountDownLatch firstMoveHeard = new CountDownLatch(1);
            Interpreter interpreter = Interpreter.createOn(AnInterpreter.standardPorts().withLocation(platform),
                    printed -> firstMoveHeard.countDown(), Bounds.standard().grant(HostService.LOCATION));
            answer(interpreter, """
                    seen: copy []
                    p: open location://
                    p/awake: func [event] [append seen p/data/latitude prin {heard} 2 = length? seen]""");
            Thread mover = new Thread(() -> {
                platform.move(BRANDENBURG_GATE);
                try {
                    firstMoveHeard.await();
                } catch (InterruptedException abandoned) {
                    return;
                }
                platform.move(new Position(48.8584, 2.2945, 10.0, OptionalDouble.empty(), NOON,
                        LocationPrecision.FINE));
            });
            mover.start();
            assertThat(answer(interpreter, "wait [p 10] seen")).isEqualTo("[52.5163 48.8584]");
            mover.join();
        }

        @Test
        @DisplayName("a move is heard while the script waits on the port and the system's event port")
        void heardBesideEventPort() {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN);
            platform.move(BRANDENBURG_GATE);
            assertThat(answer(interpreter, "wait [system/ports/event p 0.1] heard")).isEqualTo("[read 52.5163]");
        }

        @Test
        @DisplayName("losing location is an error event, and the port is closed")
        void losingIsError() {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, """
                    heard: copy []
                    p: open location://
                    p/awake: func [event] [append heard to word! event/type false]""");
            platform.watching.orElseThrow().lost("location is off");
            assertThat(answer(interpreter, "wait [p 0.1] reduce [heard open? p]")).isEqualTo("[[error] #(false)]");
        }

        @Test
        @DisplayName("close stops the platform's moves, and open? says so")
        void closeStops() {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            Interpreter interpreter = grantedOn(platform);
            assertThat(answer(interpreter, "p: open location:// open? p")).isEqualTo("#(true)");
            assertThat(answer(interpreter, "close p open? p")).isEqualTo("#(false)");
            assertThat(platform.stopped).isEqualTo(1);
        }

        @Test
        @DisplayName("opening an open port is already-open")
        void alreadyOpen() {
            assertThat(errorId(grantedOn(new APlatformThatKnowsWhereItIs()), "p: open location:// open p"))
                    .isEqualTo("already-open");
        }
    }

    @Nested
    @DisplayName("refusing")
    class Refusing {

        @Test
        @DisplayName("without the grant nothing is asked and the answer is no-service")
        void withoutTheGrant() {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            Interpreter interpreter = Interpreter.createOn(AnInterpreter.standardPorts().withLocation(platform),
                    OutputPort.discard(), Bounds.standard());
            assertThat(errorId(interpreter, "read location://")).isEqualTo("no-service");
            assertThat(errorId(interpreter, "open location://")).isEqualTo("no-service");
            assertThat(platform.asked).isEmpty();
        }

        @Test
        @DisplayName("always without its own grant is no-service, and in-use location still reads")
        void alwaysNeedsItsGrant() {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            Interpreter interpreter = grantedOn(platform, HostService.LOCATION);
            assertThat(answer(interpreter, "e: try [open location://fine/always] reduce [e/id e/arg1]"))
                    .isEqualTo("[no-service location-always]");
            assertThat(answer(interpreter, "here: read location://fine here/latitude")).isEqualTo("52.5163");
        }

        @Test
        @DisplayName("a platform that cannot give location answers no-service, saying why")
        void unreachable() {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            platform.refusal = Optional.of(new LocationPort.Unreachable("location is off"));
            Interpreter interpreter = grantedOn(platform);
            assertThat(errorId(interpreter, "read location://")).isEqualTo("no-service");
            assertThat(errorId(interpreter, "open location://")).isEqualTo("no-service");
            assertThat(answer(interpreter, "read location://")).contains("location is off");
        }

        @Test
        @DisplayName("the user's refusal is cannot-open, saying the user refused")
        void userRefused() {
            APlatformThatKnowsWhereItIs platform = new APlatformThatKnowsWhereItIs();
            platform.refusal = Optional.of(new LocationPort.RefusedByUser());
            assertThat(answer(grantedOn(platform), """
                    e: try [read location://fine]
                    reduce [e/id e/arg1 e/arg2]""")).isEqualTo("""
                    [cannot-open location://fine "the user refused"]""");
        }

        @Test
        @DisplayName("an interpreter given no location answers no-service")
        void noPlatform() {
            Interpreter interpreter = Interpreter.createOn(AnInterpreter.standardPorts(), OutputPort.discard(),
                    Bounds.standard().grant(HostService.LOCATION));
            assertThat(errorId(interpreter, "read location://")).isEqualTo("no-service");
        }
    }
}
