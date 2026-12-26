package dev.jebol.extension.postgres;

import dev.jebol.adapter.host.ExtensionDescriptors;
import dev.jebol.adapter.host.JavaCertificateAuthority;
import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.application.ScriptOutcome;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.NetworkPort;
import dev.jebol.tls.TestCertificates;

import java.time.Clock;

final class AnInterpreterForPostgres {

    private static final String CATCHING = """
            e: try [%s]
            either error? e [reduce [e/id e/arg1]] [e]""";

    private final StringBuilder printed = new StringBuilder();

    private final Interpreter interpreter;

    private AnInterpreterForPostgres(Bounds bounds, String trustedRoot) {
        this(bounds, trustedRoot, AnInterpreter.socket());
    }

    private AnInterpreterForPostgres(Bounds bounds, String trustedRoot, NetworkPort network) {
        interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withNetwork(network).withCertificateAuthority(
                        new JavaCertificateAuthority(new TestCertificates().trustOnly(trustedRoot),
                                Clock.systemUTC())),
                printed::append,
                AnInterpreter.stretchForThePlatform(new ExtensionDescriptors(
                        AnInterpreterForPostgres.class.getClassLoader()).addJvmSetupsTo(bounds)));
        run("p: import 'postgres");
    }

    static AnInterpreterForPostgres trusting(String root) {
        return new AnInterpreterForPostgres(
                Bounds.standard().grant(HostService.NETWORK).grant(HostService.CERTIFICATES), root);
    }

    static AnInterpreterForPostgres create() {
        return trusting("test-root");
    }

    static AnInterpreterForPostgres bounded(Bounds bounds) {
        return new AnInterpreterForPostgres(bounds, "test-root");
    }

    static AnInterpreterForPostgres reaching(NetworkPort network) {
        return new AnInterpreterForPostgres(Bounds.standard().grant(HostService.NETWORK), "test-root", network);
    }

    static AnInterpreterForPostgres openedOn(PostgresServer server) {
        AnInterpreterForPostgres made = create();
        made.open(server.url());
        return made;
    }

    void open(String url) {
        String outcome = answerTo("""
                db: p/open %s
                'opened""".formatted(url));
        if (!outcome.equals("opened")) {
            throw new AssertionError(outcome);
        }
    }

    Interpreter interpreter() {
        return interpreter;
    }

    ScriptOutcome run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.run(source);
    }

    String answerTo(String source) {
        return interpreter.display(run(source));
    }

    String failureOf(String source) {
        return answerTo(CATCHING.formatted(source));
    }

    String query(String sql) {
        return answerTo("p/eval db {%s}".formatted(sql));
    }

    String printed() {
        return printed.toString();
    }
}
