package org.jebol.debug.dap;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class FollowedRuns {

    private final Set<RunFollower> followers = new LinkedHashSet<>();
    private Optional<String> ending = Optional.empty();
    private boolean isStartDue = true;
    private int newestStart;
    private int run;

    public synchronized void willStartAgain() {
        newestStart++;
        isStartDue = true;
    }

    public synchronized int newestStart() {
        return newestStart;
    }

    public synchronized void began() {
        began(newestStart);
    }

    synchronized void began(int start) {
        if (start < newestStart) {
            return;
        }
        run++;
        isStartDue = false;
        ending = Optional.empty();
        followers.forEach(told -> told.began(run));
    }

    public synchronized void ended(String how) {
        if (isStartDue || ending.isPresent()) {
            return;
        }
        ending = Optional.of(how);
        followers.forEach(told -> told.ended(run, how));
    }

    public synchronized RunningCopy describe(RunFollower told, List<String> problems, boolean isOpen) {
        followers.add(told);
        return isStartDue
                ? new RunningCopy(run + 1, false, Optional.empty(), problems, isOpen)
                : new RunningCopy(run, true, ending, problems, isOpen);
    }

    public synchronized void forgetFollower(RunFollower leaving) {
        followers.remove(leaving);
    }
}
