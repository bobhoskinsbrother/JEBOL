package org.jebol.extension.postgres;

import org.jebol.application.Command;
import org.jebol.application.CommandNetwork;
import org.postgresql.PGProperty;
import org.postgresql.core.ConnectionFactory;
import org.postgresql.core.QueryExecutor;
import org.postgresql.util.HostSpec;

import java.sql.SQLException;
import java.time.Duration;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class PostgresSession {

    private static final String PLACEHOLDER_HOST = "127.0.0.1";

    private static final String SERVER_HAS_NO_TLS = "08004";

    private static final String NO_LIMIT = "0";

    private static final Duration PATIENCE_WITH_CANCELLING = Duration.ofSeconds(10);

    private static final Duration PATIENCE_WITH_CLOSING = Duration.ofSeconds(5);

    private final HostRoute route;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            work -> makeDaemon(work, "jebol-postgres"));

    private volatile QueryExecutor engine;

    private volatile CompletableFuture<Void> cancelling = CompletableFuture.completedFuture(null);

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
        CompletableFuture<Void> signedIn = session.submit(call, () -> {
            session.signIn(address);
            return null;
        });
        boolean finished = false;
        try {
            finished = awaitWithin(call, signedIn, Optional.of(address.connectLimit()));
            if (!finished) {
                throw PostgresFailure.cannotConnect("no connection to " + address.host() + ":" + address.port()
                        + " within " + address.connectLimit().toSeconds() + " seconds");
            }
            takeAnswer(signedIn);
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
            throw route.explainFailure().orElseGet(() -> PostgresFailure.from(failed));
        }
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
        PGProperty.REQUIRE_AUTH.set(info, address.allowedSignIns());
        PGProperty.CONNECT_TIMEOUT.set(info, NO_LIMIT);
        PGProperty.SSL_RESPONSE_TIMEOUT.set(info, NO_LIMIT);
        PGProperty.APPLICATION_NAME.set(info, address.applicationName().orElse(""));
        address.searchPath().ifPresent(path -> PGProperty.CURRENT_SCHEMA.set(info, path));
        return ConnectionFactory.openConnection(
                new HostSpec[]{new HostSpec(PLACEHOLDER_HOST, address.port())}, info);
    }

    <T> T ask(Command call, Optional<Duration> limit, Work<T> work) {
        if (isClosed()) {
            throw PostgresFailure.of(PostgresFailure.CONNECTION_CLOSED, "The connection is closed!");
        }
        CompletableFuture<T> answer = submit(call, () -> work.perform(engine));
        if (!awaitOrCancel(call, answer, limit)) {
            cancelQuery();
            if (!awaitOrCancel(call, answer, Optional.of(PATIENCE_WITH_CANCELLING))) {
                abandon();
            }
            if (!answer.isDone() || answer.isCompletedExceptionally()) {
                throw PostgresFailure.of(PostgresFailure.QUERY_CANCELLED, "no answer within "
                        + limit.orElseThrow().toSeconds() + " seconds, so the query was cancelled");
            }
        }
        return takeAnswer(answer);
    }

    private boolean awaitOrCancel(Command call, CompletableFuture<?> answer, Optional<Duration> limit) {
        try {
            return awaitWithin(call, answer, limit);
        } catch (RuntimeException stopping) {
            cancelQuery();
            throw stopping;
        }
    }

    private static boolean awaitWithin(Command call, CompletableFuture<?> answer, Optional<Duration> limit) {
        long started = System.nanoTime();
        call.waitUntil(() -> answer.isDone()
                || limit.filter(allowed -> System.nanoTime() - started >= allowed.toNanos()).isPresent());
        return answer.isDone();
    }

    private static <T> T takeAnswer(CompletableFuture<T> answer) {
        try {
            return answer.join();
        } catch (CompletionException failed) {
            if (failed.getCause() instanceof RuntimeException reason) {
                throw reason;
            }
            throw failed;
        }
    }

    @FunctionalInterface
    private interface Step<T> {
        T take() throws SQLException;
    }

    private <T> CompletableFuture<T> submit(Command call, Step<T> step) {
        CompletableFuture<T> answer = new CompletableFuture<>();
        worker.execute(() -> {
            cancelling.join();
            try {
                answer.complete(step.take());
            } catch (SQLException failed) {
                answer.completeExceptionally(PostgresFailure.from(failed));
            } catch (RuntimeException | Error failed) {
                answer.completeExceptionally(failed);
            }
            call.wake();
        });
        return answer;
    }

    private void cancelQuery() {
        CompletableFuture<Void> sent = new CompletableFuture<>();
        cancelling = sent;
        makeDaemon(() -> {
            try {
                engine.sendQueryCancel();
            } catch (SQLException unsent) {
                route.abandon();
            } finally {
                sent.complete(null);
            }
        }, "jebol-postgres-cancel").start();
    }

    private static Thread makeDaemon(Runnable work, String name) {
        Thread thread = new Thread(work, name);
        thread.setDaemon(true);
        return thread;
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
        if (isClosed()) {
            worker.shutdown();
            return;
        }
        CompletableFuture<Void> ended = submit(call, () -> {
            engine.close();
            return null;
        });
        worker.shutdown();
        if (!awaitWithin(call, ended, Optional.of(PATIENCE_WITH_CLOSING))) {
            abandon();
        }
    }

    void closeWithoutWaiting() {
        if (!worker.isShutdown()) {
            worker.execute(engine::close);
            worker.shutdown();
        }
    }

    void tidy(Work<Void> work) {
        if (!isClosed()) {
            worker.execute(() -> {
                try {
                    work.perform(engine);
                } catch (SQLException untidied) {
                    route.abandon();
                }
            });
        }
    }

    private void abandon() {
        if (engine != null) {
            engine.abort();
        }
        route.abandon();
        worker.shutdown();
    }
}
