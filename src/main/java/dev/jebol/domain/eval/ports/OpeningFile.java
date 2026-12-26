package dev.jebol.domain.eval.ports;

import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.FileValue;

import java.util.EnumSet;
import java.util.Set;

record OpeningFile(Set<String> refinements) {

    void refuseNewFileNobodyMayWriteTo(String path) {
        if (refinements.contains("new") && !canWrite()) {
            throw Raised.of(EvaluationFailure.BAD_FILE_MODE, FileValue.of(path));
        }
    }

    boolean canWrite() {
        return refinements.contains("write") || namesNeitherWay();
    }

    private boolean canRead() {
        return refinements.contains("read") || namesNeitherWay();
    }

    private boolean namesNeitherWay() {
        return !refinements.contains("read") && !refinements.contains("write");
    }

    Set<PolicyAccess> listAccessesItAsksFor() {
        Set<PolicyAccess> asked = EnumSet.noneOf(PolicyAccess.class);
        if (canRead()) {
            asked.add(PolicyAccess.READ);
        }
        if (canWrite()) {
            asked.add(PolicyAccess.WRITE);
        }
        return asked;
    }

    boolean emptiesWhatIsThere() {
        return refinements.contains("new") || !(canRead() || refinements.contains("seek"));
    }
}
