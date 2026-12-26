package dev.jebol.extension.postgres;

import dev.jebol.application.Command;
import dev.jebol.application.ExtensionCommand;
import dev.jebol.application.HandleType;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.GetWordValue;
import dev.jebol.domain.value.HandleValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.UnsetValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;
import org.postgresql.core.Tuple;
import org.postgresql.util.DriverInfo;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

final class PostgresCommands {

    static final String DATABASE_HANDLE = "postgres-db";

    static final String STATEMENT_HANDLE = "postgres-stmt";

    private static final String INVALID_HANDLE = "Invalid Postgres handle!";

    private PostgresCommands() {
    }

    static List<HandleType> handleTypes() {
        return List.of(
                new HandleType(DATABASE_HANDLE, PostgresDatabase.class),
                new HandleType(STATEMENT_HANDLE, PostgresStatement.class));
    }

    static List<ExtensionCommand> commands() {
        return List.of(
                new ExtensionCommand("info", "{Returns info about the Postgres extension and its driver}"
                        + " /of handle [handle!] {postgres-db or postgres-stmt}", PostgresCommands::info),
                new ExtensionCommand("open", "{Opens a new database connection} url [url!]"
                        + " {postgres://user:password@host:port/database}"
                        + " /with {Signs in with these in place of the url's} sign-in [block!]"
                        + " {the user and the password, as strings or words}", PostgresCommands::open),
                new ExtensionCommand("exec", "{Runs any number of SQL statements and prints their rows}"
                        + " db [handle!] {postgres-db} sql [string!] {statements}", PostgresCommands::exec),
                new ExtensionCommand("eval", "{Evaluates one SQL statement with optional parameters}"
                        + " db [handle!] {postgres-db} query [string! block! handle!]"
                        + " {a statement, a statement and its parameters, or a prepared statement}", PostgresCommands::eval),
                new ExtensionCommand("prepare", "{Prepares an SQL statement} db [handle!] {postgres-db}"
                        + " sql [string!] {statement}", PostgresCommands::prepare),
                new ExtensionCommand("step", "{Executes a prepared statement} stmt [handle!] {postgres-stmt}"
                        + " /rows {Returns this many rows, or all that are left when below one} count [integer!]"
                        + " /with parameters [block!]", PostgresCommands::step),
                new ExtensionCommand("reset", "{Resets a prepared statement} stmt [handle!] {postgres-stmt}",
                        PostgresCommands::reset),
                new ExtensionCommand("columns", "{Returns the names of the columns a statement returns}"
                        + " stmt [handle!] {postgres-stmt}", PostgresCommands::columns),
                new ExtensionCommand("finalize", "{Deletes a prepared statement} stmt [handle!] {postgres-stmt}",
                        PostgresCommands::finalizeStatement),
                new ExtensionCommand("close", "{Closes a database connection} db [handle!] {postgres-db}",
                        PostgresCommands::close));
    }

    static PostgresDatabase resolveDatabase(Command call, Value handle) {
        if (!isHandle(call, handle, DATABASE_HANDLE)) {
            throw PostgresFailure.withoutState(INVALID_HANDLE);
        }
        return call.unwrap(handle, PostgresDatabase.class);
    }

    private static PostgresStatement resolveStatement(Command call, Value handle) {
        if (isHandle(call, handle, STATEMENT_HANDLE)) {
            PostgresStatement statement = call.unwrap(handle, PostgresStatement.class);
            if (!statement.isFinalized()) {
                return statement;
            }
        }
        throw PostgresFailure.withoutState(INVALID_HANDLE);
    }

    private static boolean isHandle(Command call, Value value, String kind) {
        return call.handleKind(value).filter(kind::equals).isPresent();
    }

    private static Value open(Command call) {
        String url = ((AnyStringValue) call.arguments().getFirst()).text();
        PostgresAddress address = call.refinements().contains("with")
                ? PostgresAddress.parse(url, readSignIn(call, (AnyBlockValue) call.arguments().get(1)))
                : PostgresAddress.parse(url);
        return connect(call, address, UrlValue.of(PostgresAddress.withoutPassword(url)));
    }

    private static SignIn readSignIn(Command call, AnyBlockValue given) {
        return SignIn.from(given.remaining().stream().map(value -> resolve(call, value)).toList());
    }

    static Value connect(Command call, PostgresAddress address, UrlValue shown) {
        return call.makeHandle(DATABASE_HANDLE,
                new PostgresDatabase(PostgresSession.open(call, address, call.network(shown)), address));
    }

    private static Value exec(Command call) {
        PostgresDatabase database = resolveDatabase(call, call.arguments().getFirst());
        QueryAnswer answer = database.runScript(call, readText(call.arguments().get(1)));
        answer.results().forEach(result -> printRows(call, result));
        answer.failure().ifPresent(failed -> {
            throw failed;
        });
        return UnsetValue.unset();
    }

    private static void printRows(Command call, QueryAnswer.Result result) {
        List<String> names = result.columnNames();
        for (Tuple row : result.rows()) {
            for (int column = 0; column < names.size(); column++) {
                byte[] value = row.get(column);
                call.writeLine(names.get(column) + " = "
                        + (value == null ? "NULL" : new String(value, StandardCharsets.UTF_8)));
            }
            call.writeLine("");
        }
    }

    private static Value eval(Command call) {
        PostgresDatabase database = resolveDatabase(call, call.arguments().getFirst());
        Value given = call.arguments().get(1);
        if (!(given instanceof AnyBlockValue block)) {
            return evaluate(call, database, given, List.of());
        }
        List<Value> parts = block.remaining();
        Value query = parts.isEmpty() ? NoneValue.none() : resolve(call, parts.getFirst());
        return evaluate(call, database, query, parts.subList(Math.min(1, parts.size()), parts.size()));
    }

    private static Value evaluate(Command call, PostgresDatabase database, Value query, List<Value> values) {
        if (query instanceof HandleValue) {
            PostgresStatement statement = resolveStatement(call, query);
            if (statement.database() != database) {
                throw PostgresFailure.withoutState(INVALID_HANDLE);
            }
            return combine(statement.runEachSet(call, readSets(call, values, statement.parameterCount())));
        }
        if (!(query instanceof StringValue)) {
            throw PostgresFailure.withoutState("[POSTGRES] A query is a string or a prepared statement!");
        }
        String sql = readText(query);
        int parameterCount = database.countParameters(sql);
        return combine(database.runUnprepared(call, sql, parameterCount, readSets(call, values, parameterCount)));
    }

    private static Value combine(List<QueryAnswer.Result> results) {
        if (results.stream().noneMatch(result -> result.columns().isPresent())) {
            return IntegerValue.of(results.stream().mapToLong(QueryAnswer.Result::changed).sum());
        }
        return BlockValue.of(results.stream().flatMap(result -> result.flatten().stream()).toList());
    }

    private static List<List<Optional<String>>> readSets(Command call, List<Value> values, int parameterCount) {
        if (parameterCount == 0 && !values.isEmpty()) {
            throw refuseExtraValues(0);
        }
        List<List<Optional<String>>> sets = new ArrayList<>();
        int at = 0;
        while (at < values.size()) {
            Value first = resolve(call, values.get(at));
            if (first instanceof BlockValue row) {
                sets.add(readSet(call, row.remaining(), parameterCount));
                at++;
            } else {
                int end = Math.min(at + parameterCount, values.size());
                sets.add(readSet(call, values.subList(at, end), parameterCount));
                at = end;
            }
        }
        return sets.isEmpty() ? List.of(readSet(call, List.of(), parameterCount)) : sets;
    }

    private static List<Optional<String>> readSet(Command call, List<Value> values, int parameterCount) {
        if (values.size() > parameterCount) {
            throw refuseExtraValues(parameterCount);
        }
        List<Optional<String>> set = new ArrayList<>(parameterCount);
        for (Value value : values) {
            set.add(PostgresValues.write(resolve(call, value)));
        }
        while (set.size() < parameterCount) {
            set.add(Optional.empty());
        }
        return set;
    }

    private static PostgresFailure refuseExtraValues(int parameterCount) {
        return PostgresFailure.of(PostgresFailure.PROTOCOL_VIOLATION, "more values than the statement's parameters, which are "
                + parameterCount);
    }

    private static Value prepare(Command call) {
        PostgresDatabase database = resolveDatabase(call, call.arguments().getFirst());
        return call.makeHandle(STATEMENT_HANDLE, database.prepare(call, readText(call.arguments().get(1))));
    }

    private static Value step(Command call) {
        PostgresStatement statement = resolveStatement(call, call.arguments().getFirst());
        boolean countsRows = call.refinements().contains("rows");
        if (call.refinements().contains("with")) {
            AnyBlockValue values = (AnyBlockValue) call.arguments().get(countsRows ? 2 : 1);
            statement.bind(readSet(call, values.remaining(), statement.parameterCount()));
        }
        long count = countsRows ? ((IntegerValue) call.arguments().get(1)).magnitude() : 1;
        return statement.step(call, count).<Value>map(BlockValue::of).orElseGet(NoneValue::none);
    }

    private static Value reset(Command call) {
        resolveStatement(call, call.arguments().getFirst()).reset();
        return UnsetValue.unset();
    }

    private static Value columns(Command call) {
        return resolveStatement(call, call.arguments().getFirst()).columns()
                .<Value>map(names -> BlockValue.of(names.stream().<Value>map(StringValue::of).toList()))
                .orElseGet(NoneValue::none);
    }

    private static Value finalizeStatement(Command call) {
        resolveStatement(call, call.arguments().getFirst()).finish();
        return UnsetValue.unset();
    }

    private static Value close(Command call) {
        resolveDatabase(call, call.arguments().getFirst()).close(call);
        return UnsetValue.unset();
    }

    private static Value info(Command call) {
        if (!call.refinements().contains("of")) {
            return StringValue.of("driver: " + DriverInfo.DRIVER_FULL_NAME + "\n");
        }
        Value handle = call.arguments().getFirst();
        return StringValue.of(isHandle(call, handle, STATEMENT_HANDLE)
                ? describe(resolveStatement(call, handle))
                : describe(resolveDatabase(call, handle)));
    }

    private static String describe(PostgresStatement statement) {
        return "sql: " + statement.sql() + "\nparameters: " + statement.parameterCount() + "\n";
    }

    private static String describe(PostgresDatabase database) {
        PostgresAddress address = database.address();
        return "server: " + database.engine().getServerVersion()
                + "\nhost: " + address.host()
                + "\nport: " + address.port()
                + "\ndatabase: " + address.database()
                + "\nuser: " + address.user()
                + "\ntls: " + (database.isEncrypted() ? "on" : "off")
                + "\ntransaction: " + (database.isClosed() ? "closed"
                        : database.engine().getTransactionState().name().toLowerCase(Locale.ROOT))
                + "\nprocess: " + database.engine().getBackendPID() + "\n";
    }

    private static Value resolve(Command call, Value value) {
        if (value instanceof AnyWordValue word) {
            return call.evaluate(BlockValue.of(GetWordValue.TYPE.spell(word.spelling(), word.binding())));
        }
        return switch (value.datatype().literalSpelling()) {
            case "path!", "get-path!" -> call.evaluate(BlockValue.of(value));
            default -> value;
        };
    }

    private static String readText(Value text) {
        return ((AnyStringValue) text).text();
    }
}
