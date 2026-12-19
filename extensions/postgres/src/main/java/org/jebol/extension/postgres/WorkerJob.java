package org.jebol.extension.postgres;

import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

final class WorkerJob<T> {

    private static final int MILLISECONDS_BETWEEN_CANCELS = 200;

    @FunctionalInterface
    interface Step<T> {
        T take() throws SQLException;
    }

    private final Step<T> step;

    private final Runnable whenDone;

    private final CompletableFuture<T> answer = new CompletableFuture<>();

    private final AtomicBoolean claimed = new AtomicBoolean();

    private volatile boolean cancelled;

    WorkerJob(Step<T> step, Runnable whenDone) {
        this.step = step;
        this.whenDone = whenDone;
    }

    CompletableFuture<T> answer() {
        return answer;
    }

    void run() {
        if (!claimed.compareAndSet(false, true)) {
            return;
        }
        try {
            answer.complete(step.take());
        } catch (SQLException failed) {
            answer.completeExceptionally(PostgresFailure.from(failed));
        } catch (RuntimeException | Error failed) {
            answer.completeExceptionally(failed);
        }
        whenDone.run();
    }

    boolean isDroppedUnstarted() {
        cancelled = true;
        if (!claimed.compareAndSet(false, true)) {
            return false;
        }
        answer.completeExceptionally(cancelledByUser());
        whenDone.run();
        return true;
    }

    boolean isCancelled() {
        return cancelled;
    }

    static PostgresFailure cancelledByUser() {
        return PostgresFailure.of(PostgresFailure.QUERY_CANCELLED, "canceling statement due to user request");
    }

    void awaitBriefly() throws InterruptedException {
        try {
            answer.get(MILLISECONDS_BETWEEN_CANCELS, TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException notAnswered) {
            return;
        }
    }
}
