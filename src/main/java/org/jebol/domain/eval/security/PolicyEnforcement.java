package org.jebol.domain.eval.security;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.QuitRequested;
import org.jebol.domain.host.FilePort;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.FileValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class PolicyEnforcement {

    private static final int QUIT_POLICY_EXIT_CODE = 101;

    private static final String CASE_FOLDING_PLATFORM = "windows";

    private final Evaluator evaluator;

    private SecurityPolicies inForce;

    private boolean mayAskAtConsole;

    private record OpenedFile(FileValue location, Set<PolicyAccess> cleared) {
    }

    private final Map<Context, OpenedFile> openFiles = new IdentityHashMap<>();

    public PolicyEnforcement(Evaluator evaluator) {
        this.evaluator = evaluator;
        this.inForce = SecurityPolicies.allowEverything();
    }

    public void letAskAtConsole(boolean granted) {
        this.mayAskAtConsole = granted;
    }

    public Value copyInForce() {
        return inForce.copyAsObject();
    }

    public void change(Value wanted, Value asked) {
        require(PolicyClass.SECURE, PolicyAccess.WRITE, Optional.of(asked));
        inForce = SecurityPolicies.copyFrom(wanted, areFileNamesCaseless());
    }

    private boolean areFileNamesCaseless() {
        return evaluator.ports().machine().operatingSystem().equalsIgnoreCase(CASE_FOLDING_PLATFORM);
    }

    public void requireFile(String path, PolicyAccess access) {
        require(PolicyClass.FILE, access, Optional.of(locate(path)));
    }

    public void rememberOpenFile(PortValue port, String path, Set<PolicyAccess> cleared) {
        openFiles.put(port.context(), new OpenedFile(locate(path), Set.copyOf(cleared)));
    }

    public void forgetOpenFile(PortValue port) {
        openFiles.remove(port.context());
    }

    public void requireOpenFile(PortValue port, String path, PolicyAccess access) {
        if (inForce.allowsEvery(PolicyClass.FILE, access)) {
            return;
        }
        FileValue location = locate(path);
        OpenedFile opened = openFiles.get(port.context());
        if (opened == null || !opened.cleared().contains(access) || !opened.location().equals(location)) {
            require(PolicyClass.FILE, access, Optional.of(location));
        }
    }

    private FileValue locate(String path) {
        try {
            return FileValue.of(evaluator.ports().files().locationFor(path));
        } catch (FilePort.Denied refused) {
            throw refused.raise();
        }
    }

    public void require(PolicyClass kind, PolicyAccess access, Optional<Value> subject) {
        switch (inForce.findLevelFor(kind, access, subject)) {
            case ALLOW -> letAccessGoAhead();
            case ASK -> refuseUnlessConfirmed(kind, access, subject);
            case THROW -> throw refuseAsViolation(kind, subject);
            case QUIT -> throw quit();
        }
    }

    private void letAccessGoAhead() {
    }

    private void refuseUnlessConfirmed(PolicyClass kind, PolicyAccess access, Optional<Value> subject) {
        if (!mayAskAtConsole || !evaluator.ports().console().isATerminal()) {
            throw refuseAsViolation(kind, subject);
        }
        switch (new PolicyQuestion(evaluator.ports().console(), evaluator.findOutput()).ask(kind, access, subject)) {
            case YES -> inForce = inForce.remember(kind, access, subject);
            case ONCE -> letAccessGoAhead();
            case NO -> throw refuseAsViolation(kind, subject);
            case QUIT -> throw quit();
        }
    }

    private QuitRequested quit() {
        return new QuitRequested(IntegerValue.of(QUIT_POLICY_EXIT_CODE));
    }

    private Raised refuseAsViolation(PolicyClass kind, Optional<Value> subject) {
        return Raised.of(EvaluationFailure.SECURITY, subject.orElseGet(() -> WordValue.of(kind.word())));
    }
}
