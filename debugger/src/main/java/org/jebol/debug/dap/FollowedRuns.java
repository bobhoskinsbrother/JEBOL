package org.jebol.debug.dap;

import java.util.List;
import java.util.Optional;

public final class FollowedRuns {

    private Optional<RunFollower> follower = Optional.empty();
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
        follower.ifPresent(told -> told.began(run));
    }

    public synchronized void ended(String how) {
        if (isStartDue || ending.isPresent()) {
            return;
        }
        ending = Optional.of(how);
        follower.ifPresent(told -> told.ended(run, how));
    }

    public synchronized RunningCopy describe(RunFollower told, List<String> problems, boolean isOpen) {
        follower = Optional.of(told);
        return isStartDue
                ? new RunningCopy(run + 1, Optional.empty(), problems, isOpen)
                : new RunningCopy(run, ending, problems, isOpen);
    }

    synchronized void forgetFollower() {
        follower = Optional.empty();
    }
}
