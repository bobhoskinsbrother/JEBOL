package dev.jebol.application;

import dev.jebol.domain.host.CertificateAuthority;
import dev.jebol.domain.host.CertificateMistrust;
import dev.jebol.domain.host.ChainVerdict;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.PausePort;
import dev.jebol.domain.host.VouchedNames;
import dev.jebol.domain.value.ErrorCategory;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;
import dev.jebol.tcp.ACannedPeer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

class CommandsThatReachTheNetworkFromTheSourceTest {

    private static final byte[] A_CERTIFICATE = {1};

    private final ACannedPeer peer = new ACannedPeer();

    private Interpreter makeInterpreter(Bounds bounds, CertificateAuthority authority, ExtensionCommand command) {
        HostPorts ports = AnInterpreter.standardPorts().withNetwork(peer).withCertificateAuthority(authority);
        return Interpreter.createOn(ports, OutputPort.discard(), AnInterpreter.stretchForThePlatform(
                bounds.add(new Extension("reaching", "1.0.0", List.of(command)))));
    }

    private Interpreter makeInterpreter(Bounds bounds, ExtensionCommand command) {
        return makeInterpreter(bounds, chain -> new ChainVerdict.Mistrusted(CertificateMistrust.UNKNOWN_AUTHORITY),
                command);
    }

    private String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Nested
    @DisplayName("a command asks for the network as a tcp port does")
    class AskingForTheNetwork {

        private static final String REFUSAL = """
                e: try [look-up db://localhost]
                either error? e [reduce [e/type e/id e/arg1]] [e]""";

        private final ExtensionCommand lookUp = new ExtensionCommand("look-up", "address [url!]", call ->
                StringValue.of(call.network(Lists.first(call.arguments())).port()
                        .resolveFirstIpv4Address("localhost").orElseThrow()));

        @Test
        @DisplayName("and reaches the host's own")
        void reachesTheHostsNetwork() {
            Interpreter interpreter = makeInterpreter(Bounds.standard().grant(HostService.NETWORK), lookUp);

            assertThat(answerTo(interpreter, "look-up db://localhost"))
                    .isEqualTo(String.format("\"%s\"", ACannedPeer.ITS_ADDRESS));
        }

        @Test
        @DisplayName("without the grant it is no-service, naming the network")
        void refusesWithoutTheGrant() {
            assertThat(answerTo(makeInterpreter(Bounds.standard(), lookUp), REFUSAL))
                    .isEqualTo("[Access no-service network]");
        }

        @Test
        @DisplayName("SECURE's net policy refuses it, naming the address the command gave")
        void refusesWhatSecureRefuses() {
            Interpreter interpreter = makeInterpreter(Bounds.standard().grant(HostService.NETWORK), lookUp);
            answerTo(interpreter, "secure [net throw]");

            assertThat(answerTo(interpreter, REFUSAL)).isEqualTo("[Access security db://localhost]");
        }

        @Test
        @DisplayName("an address SECURE allows by name is let through, and another is not")
        void letsThroughAnAddressAllowedByName() {
            Interpreter interpreter = makeInterpreter(Bounds.standard().grant(HostService.NETWORK), lookUp);
            answerTo(interpreter, "secure [net throw db://localhost allow]");

            assertThat(answerTo(interpreter, "string? look-up db://localhost")).isEqualTo("#(true)");
            assertThat(answerTo(interpreter, "error? try [look-up db://elsewhere]")).isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("a command has a server's certificates judged as https does")
    class JudgingCertificates {

        private final Bounds granted =
                Bounds.standard().grant(HostService.NETWORK).grant(HostService.CERTIFICATES);

        private String judge(CertificateAuthority authority, List<byte[]> chain) {
            return judge(granted, authority, chain);
        }

        private String judge(Bounds bounds, CertificateAuthority authority, List<byte[]> chain) {
            ExtensionCommand judge = new ExtensionCommand("judge", "", call -> {
                Optional<CertificateMistrust> mistrust =
                        call.network(UrlValue.of("db://localhost")).judge("localhost", chain);
                return StringValue.of(mistrust.map(Enum::name).orElse("trusted"));
            });
            return answerTo(makeInterpreter(bounds, authority, judge), """
                    verdict: try [judge]
                    either error? verdict [verdict/id] [to word! verdict]""");
        }

        private CertificateAuthority vouchFor(String name) {
            return chain -> new ChainVerdict.Trusted(new VouchedNames(Set.of(name), Set.of()));
        }

        @Test
        @DisplayName("a trusted chain that names the host is trusted")
        void trustsChainNamingTheHost() {
            assertThat(judge(vouchFor("localhost"), List.of(A_CERTIFICATE))).isEqualTo("trusted");
        }

        @Test
        @DisplayName("a trusted chain that names another host is not")
        void mistrustsAnotherHostsChain() {
            assertThat(judge(vouchFor("elsewhere.test"), List.of(A_CERTIFICATE))).isEqualTo("WRONG_HOST");
        }

        @Test
        @DisplayName("a chain the host's authorities mistrust says why")
        void saysWhyTheAuthoritiesMistrustIt() {
            assertThat(judge(chain -> new ChainVerdict.Mistrusted(CertificateMistrust.EXPIRED),
                    List.of(A_CERTIFICATE))).isEqualTo("EXPIRED");
        }

        @Test
        @DisplayName("without the certificates grant it is no-service, as tls is")
        void refusesWithoutTheCertificatesGrant() {
            assertThat(judge(Bounds.standard().grant(HostService.NETWORK), vouchFor("localhost"),
                    List.of(A_CERTIFICATE))).isEqualTo("no-service");
        }

        @Test
        @DisplayName("a server that sent none is mistrusted without asking the authorities")
        void mistrustsNoCertificate() {
            assertThat(judge(vouchFor("localhost"), List.of())).isEqualTo("NO_CERTIFICATE");
        }
    }

    @Nested
    @DisplayName("a command waits for work on another thread")
    class WaitingForWork {

        private final CountDownLatch waiting = new CountDownLatch(1);

        private final BooleanSupplier never = () -> {
            waiting.countDown();
            return false;
        };

        private final ExtensionCommand hang = new ExtensionCommand("hang", "", call -> {
            call.waitUntil(never);
            return LogicValue.of(true);
        });

        private ScriptOutcome hangWhile(Interpreter interpreter, Runnable stopping) {
            TestThreads.start(() -> {
                try {
                    waiting.await();
                    stopping.run();
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            });
            String source = "try [hang] 'carried-on";
            interpreter.defineNewWordsIn(source);
            return interpreter.run(source);
        }

        @Test
        @DisplayName("and carries on with its answer")
        void answersWhenTheWorkIsDone() {
            ExtensionCommand add = new ExtensionCommand("add-elsewhere", "a [integer!] b [integer!]", call -> {
                AtomicBoolean finished = new AtomicBoolean();
                long[] sum = new long[1];
                TestThreads.start(() -> {
                    sum[0] = magnitude(call.arguments().get(0)) + magnitude(call.arguments().get(1));
                    finished.set(true);
                    call.wake();
                });
                call.waitUntil(finished::get);
                return IntegerValue.of(sum[0]);
            });

            assertThat(answerTo(makeInterpreter(Bounds.standard(), add), "add-elsewhere 40 2")).isEqualTo("42");
        }

        private static long magnitude(Value value) {
            return ((IntegerValue) value).magnitude();
        }

        @Test
        @DisplayName("waking it ends the pause at once, rather than at the next look")
        void looksAgainWhenWoken() {
            CountDownLatch woken = new CountDownLatch(1);
            PausePort pausingUntilWoken = new PausePort() {
                @Override
                public boolean pauseFor(long milliseconds) {
                    waiting.countDown();
                    try {
                        return woken.await(30, TimeUnit.SECONDS);
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }

                @Override
                public void wake() {
                    woken.countDown();
                }
            };
            ExtensionCommand wait = new ExtensionCommand("wait-for-waking", "", call -> {
                TestThreads.start(() -> {
                    try {
                        waiting.await();
                        call.wake();
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                    }
                });
                call.waitUntil(() -> woken.getCount() == 0);
                return LogicValue.of(true);
            });
            Interpreter interpreter = Interpreter.createOn(
                    AnInterpreter.standardPorts().withPause(pausingUntilWoken), OutputPort.discard(),
                    Bounds.standard().withoutTimeLimit().add(new Extension("reaching", "1.0.0", List.of(wait))));

            assertThat(answerTo(interpreter, "wait-for-waking")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("work already done is not waited for")
        void doesNotWaitForFinishedWork() {
            ExtensionCommand done = new ExtensionCommand("done", "", call -> {
                call.waitUntil(() -> true);
                return LogicValue.of(true);
            });

            assertThat(answerTo(makeInterpreter(Bounds.standard(), done), "done")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("the run's time limit ends the wait, and TRY does not catch it")
        void endsAtTheTimeLimit() {
            Interpreter interpreter = makeInterpreter(Bounds.standard().withTimeLimit(Duration.ofMillis(200)), hang);

            assertThat(hangWhile(interpreter, () -> { }).conclusion()).isEqualTo(Conclusion.TIMED_OUT);
        }

        @Test
        @DisplayName("a host that cancels the run ends the wait")
        void endsWhenTheHostCancels() {
            Interpreter interpreter = makeInterpreter(Bounds.standard().withoutTimeLimit(), hang);

            assertThat(hangWhile(interpreter, interpreter::cancel).conclusion()).isEqualTo(Conclusion.CANCELLED);
        }

        @Test
        @DisplayName("Escape ends the wait and halts the script")
        void endsAtEscape() {
            Interpreter interpreter = makeInterpreter(Bounds.standard().withoutTimeLimit(), hang);

            assertThat(hangWhile(interpreter, interpreter::escape).conclusion()).isEqualTo(Conclusion.HALTED);
        }

        @Test
        @DisplayName("an error raised while finding out whether it is done is the command's own")
        void raisesWhatTheQuestionRaises() {
            ExtensionCommand failing = new ExtensionCommand("failing", "", call -> {
                call.waitUntil(() -> {
                    throw call.failure(ErrorCategory.ACCESS, "timeout");
                });
                return LogicValue.of(true);
            });

            assertThat(answerTo(makeInterpreter(Bounds.standard(), failing), """
                    e: try [failing]
                    e/id""")).isEqualTo("timeout");
        }
    }
}
