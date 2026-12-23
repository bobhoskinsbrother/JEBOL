package org.jebol.extension.postgres;

import org.jebol.application.Command;
import org.jebol.application.CommandNetwork;
import org.postgresql.PGNotification;
import org.postgresql.PGProperty;
import org.postgresql.core.ConnectionFactory;
import org.postgresql.core.QueryExecutor;
import org.postgresql.core.TransactionState;
import org.postgresql.util.HostSpec;

import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

final class PostgresSession {

    private static final String PLACEHOLDER_HOST = "127.0.0.1";

    private static final String SERVER_HAS_NO_TLS = "08004";

    private static final String DRIVERS_NAME_FOR_AUTH = "requireAuth";

    private static final String SIGN_IN_REFUSED = "the server asked for a sign-in that auth does not allow";

    private static final String CLEAR_SIGN_IN_REFUSED = SIGN_IN_REFUSED
            + "; without TLS a clear password is sent only if auth=cleartext is given";

    private static final String NO_LIMIT = "0";

    private static final int MILLISECONDS_TO_READ_WHAT_ARRIVED = 1;

    private static final Duration PATIENCE_WITH_CANCELLING = Duration.ofSeconds(10);

    private static final Duration PATIENCE_WITH_CLOSING = Duration.ofSeconds(5);

    private final HostRoute route;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            work -> makeDaemon(work, "jebol-postgres"));

    private final ScriptsTurn scriptsTurn = new ScriptsTurn();

    private volatile QueryExecutor engine;

    private volatile CompletableFuture<Void> cancelling = CompletableFuture.completedFuture(null);

    private volatile Optional<Consumer<List<PGNotification>>> watcher = Optional.empty();

    @FunctionalInterface
    interface Work<T> {
        T perform(QueryExecutor engine) throws SQLException;
    }

    private PostgresSession(HostRoute route) {
        this.route = route;
    }

    static PostgresSession open(Command call, PostgresAddress address, CommandNetwork network) {
        HostRoute route = new HostRoute(network, address.host(), address.port());
        PostgresSession session = new PostgresSession(route);
        WorkerJob<Void> signingIn = new WorkerJob<>(() -> {
            session.signIn(address);
            return null;
        }, call::wake);
        session.submit(signingIn);
        try {
            if (!awaitWithin(call, signingIn, Optional.of(address.connectLimit()))) {
                throw PostgresFailure.cannotConnect("no connection to " + address.host() + ":" + address.port()
                        + " within " + address.connectLimit().toSeconds() + " seconds");
            }
            takeAnswer(signingIn);
            route.forgetAuthorities();
            return session;
        } catch (RuntimeException failed) {
            session.abandon();
            throw failed;
        }
    }

    private void signIn(PostgresAddress address) throws SQLException {
        try {
            engine = signInTrying(address);
        } catch (SQLException failed) {
            throw route.explainFailure().orElseGet(() -> isRefusedSignIn(failed)
                    ? PostgresFailure.of(failed.getSQLState(), route.isEncrypted() ? SIGN_IN_REFUSED : CLEAR_SIGN_IN_REFUSED)
                    : PostgresFailure.from(failed));
        }
    }

    private static boolean isRefusedSignIn(SQLException failed) {
        return SERVER_HAS_NO_TLS.equals(failed.getSQLState())
                && Objects.requireNonNullElse(failed.getMessage(), "").contains(DRIVERS_NAME_FOR_AUTH);
    }

    private QueryExecutor signInTrying(PostgresAddress address) throws SQLException {
        if (address.tls() == TlsMode.DISABLE) {
            return signInWith(address, "disable");
        }
        try {
            return signInWith(address, "require");
        } catch (SQLException failed) {
            if (address.tls() == TlsMode.PREFER && !route.isEncrypted()
                    && SERVER_HAS_NO_TLS.equals(failed.getSQLState())) {
                return signInWith(address, "disable");
            }
            throw failed;
        }
    }

    private QueryExecutor signInWith(PostgresAddress address, String sslMode) throws SQLException {
        Properties info = new Properties();
        route.addTo(info);
        PGProperty.USER.set(info, address.user());
        PGProperty.PASSWORD.set(info, address.password());
        PGProperty.PG_DBNAME.set(info, address.database());
        PGProperty.SOCKET_FACTORY.set(info, HostSocketFactory.class.getName());
        PGProperty.SSL_FACTORY.set(info, JudgedTlsFactory.class.getName());
        PGProperty.SSL_MODE.set(info, sslMode);
        PGProperty.GSS_ENC_MODE.set(info, "disable");
        PGProperty.REQUIRE_AUTH.set(info, address.signInsAllowed(!sslMode.equals("disable")));
        PGProperty.CONNECT_TIMEOUT.set(info, NO_LIMIT);
        PGProperty.SSL_RESPONSE_TIMEOUT.set(info, NO_LIMIT);
        PGProperty.APPLICATION_NAME.set(info, address.applicationName().orElse(""));
        address.searchPath().ifPresent(path -> PGProperty.CURRENT_SCHEMA.set(info, path));
        return ConnectionFactory.openConnection(
                new HostSpec[]{new HostSpec(PLACEHOLDER_HOST, address.port())}, info);
    }

    <T> T ask(Command call, Optional<Duration> limit, Work<T> work) {
        WorkerJob<T> job = new WorkerJob<>(() -> work.perform(engine), call::wake);
        scriptsTurn.startWaiting();
        try {
            enqueue(job);
            if (!awaitOrCancel(call, job, limit)) {
                cancel(job);
                if (!awaitOrCancel(call, job, Optional.of(PATIENCE_WITH_CANCELLING))) {
                    abandon();
                }
                if (isEndedByCancelling(job)) {
                    throw PostgresFailure.timedOut(limit.orElseThrow());
                }
            }
            return takeAnswer(job);
        } finally {
            scriptsTurn.stopWaiting();
        }
    }

    private static boolean isEndedByCancelling(WorkerJob<?> job) {
        return !job.answer().isDone() || job.answer().isCompletedExceptionally()
                || job.answer().join() instanceof QueryAnswer answer
                        && answer.failure().filter(PostgresFailure::isCancelled).isPresent();
    }

    void enqueue(WorkerJob<?> job) {
        if (isClosed()) {
            throw PostgresFailure.of(PostgresFailure.CONNECTION_CLOSED, "The connection is closed!");
        }
        submit(job);
    }

    ScriptsTurn scriptsTurn() {
        return scriptsTurn;
    }

    private boolean awaitOrCancel(Command call, WorkerJob<?> job, Optional<Duration> limit) {
        try {
            return awaitWithin(call, job, limit);
        } catch (RuntimeException stopping) {
            cancel(job);
            throw stopping;
        }
    }

    private static boolean awaitWithin(Command call, WorkerJob<?> job, Optional<Duration> limit) {
        long started = System.nanoTime();
        call.waitUntil(() -> job.answer().isDone()
                || limit.filter(allowed -> System.nanoTime() - started >= allowed.toNanos()).isPresent());
        return job.answer().isDone();
    }

    private static <T> T takeAnswer(WorkerJob<T> job) {
        try {
            return job.answer().join();
        } catch (CompletionException failed) {
            if (failed.getCause() instanceof RuntimeException reason) {
                throw reason;
            }
            throw failed;
        }
    }

    private void submit(WorkerJob<?> job) {
        worker.execute(() -> {
            cancelling.join();
            route.forgetWhenReadable();
            job.run();
            watchWhileIdle();
        });
    }

    void cancel(WorkerJob<?> job) {
        if (job.isDroppedUnstarted()) {
            return;
        }
        CompletableFuture<Void> finished = new CompletableFuture<>();
        cancelling = finished;
        makeDaemon(() -> {
            try {
                while (!job.answer().isDone()) {
                    engine.sendQueryCancel();
                    job.awaitBriefly();
                }
            } catch (SQLException unsent) {
                route.abandon();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } finally {
                finished.complete(null);
            }
        }, "jebol-postgres-cancel").start();
    }

    private static Thread makeDaemon(Runnable work, String name) {
        Thread thread = new Thread(work, name);
        thread.setDaemon(true);
        return thread;
    }

    void watch(Consumer<List<PGNotification>> wanted) {
        watcher = Optional.of(wanted);
    }

    private void watchWhileIdle() {
        if (watcher.isEmpty() || isClosed()) {
            return;
        }
        try {
            PGNotification[] arrived = engine.getNotifications();
            if (arrived.length > 0) {
                watcher.get().accept(List.of(arrived));
            }
        } catch (SQLException unread) {
            abandon();
            return;
        }
        if (engine.getTransactionState() == TransactionState.IDLE) {
            route.whenReadable(this::readNotificationsOnWorker);
        }
    }

    private void readNotificationsOnWorker() {
        if (worker.isShutdown()) {
            return;
        }
        worker.execute(() -> {
            try {
                engine.processNotifies(MILLISECONDS_TO_READ_WHAT_ARRIVED);
            } catch (SQLException lost) {
                abandon();
                watcher.ifPresent(told -> told.accept(List.of()));
            }
            watchWhileIdle();
        });
    }

    boolean isClosed() {
        return worker.isShutdown() || engine == null || engine.isClosed();
    }

    boolean isEncrypted() {
        return route.isEncrypted();
    }

    QueryExecutor engine() {
        return engine;
    }

    void close(Command call) {
        scriptsTurn.giveUp();
        if (isClosed()) {
            worker.shutdown();
            return;
        }
        WorkerJob<Void> closing = new WorkerJob<>(() -> {
            engine.close();
            return null;
        }, call::wake);
        submit(closing);
        worker.shutdown();
        if (!awaitWithin(call, closing, Optional.of(PATIENCE_WITH_CLOSING))) {
            abandon();
        }
    }

    void closeWithoutWaiting() {
        scriptsTurn.giveUp();
        if (!worker.isShutdown()) {
            worker.execute(engine::close);
            worker.shutdown();
        }
    }

    void tidy(Work<Void> work) {
        if (!isClosed()) {
            submit(new WorkerJob<>(() -> work.perform(engine), () -> {
            }));
        }
    }

    private void abandon() {
        scriptsTurn.giveUp();
        if (engine != null) {
            engine.abort();
        }
        route.abandon();
        worker.shutdown();
    }
}
