package org.jebol.extension.vault;

import org.jebol.adapter.host.ExtensionDescriptors;
import org.jebol.adapter.host.FileSystemPort;
import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.application.ScriptOutcome;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.value.StringValue;

import java.nio.file.Path;
import java.time.Duration;

final class AScriptWithVault implements AutoCloseable {

    private static final String CATCHING = """
            failed: try [%s]
            either error? failed [form reduce [failed/type failed/id failed/arg1]] [{no error}]""";

    private final StandInVault vault = new StandInVault();

    private final Interpreter interpreter;

    AScriptWithVault() {
        this(AnInterpreter.standardPorts());
    }

    AScriptWithVault(Path folder) {
        this(AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(folder)));
    }

    private AScriptWithVault(HostPorts ports) {
        Bounds bounds = Bounds.standard()
                .grant(HostService.NETWORK).grant(HostService.CLOCK).grant(HostService.FILES);
        interpreter = Interpreter.createOn(ports.withNetwork(AnInterpreter.socket()), OutputPort.discard(),
                AnInterpreter.stretchForThePlatform(
                        new ExtensionDescriptors(AScriptWithVault.class.getClassLoader()).addJvmSetupsTo(bounds)));
        prepare("""
                vault: import 'vault
                skipped: 0:00
                vault/read-clock: does [now/precise + skipped]
                address: %s
                role: ["%s" "%s"]""".formatted(vault.address(), StandInVault.ROLE_ID, StandInVault.SECRET_ID));
    }

    StandInVault vault() {
        return vault;
    }

    void prepare(String source) {
        ScriptOutcome outcome = run(source);
        if (!outcome.succeeded()) {
            throw new AssertionError(source + "\n" + interpreter.display(outcome));
        }
    }

    String answerTo(String source) {
        ScriptOutcome outcome = run(source);
        return outcome.value() instanceof StringValue string ? string.text() : interpreter.display(outcome);
    }

    String failureOf(String source) {
        return answerTo(CATCHING.formatted(source));
    }

    void openWithAppRole() {
        prepare("session: vault/open address role");
        vault.forgetWhatWasAsked();
    }

    void openWithToken(Duration lasts, Duration longest, boolean renewable) {
        prepare("session: vault/open address {" + vault.makeToken(lasts, longest, renewable) + "}");
        vault.forgetWhatWasAsked();
    }

    void passTime(Duration passing) {
        vault.passTime(passing);
        prepare("skipped: skipped + to time! " + passing.toSeconds());
    }

    private ScriptOutcome run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.run(source);
    }

    @Override
    public void close() {
        vault.close();
    }
}
