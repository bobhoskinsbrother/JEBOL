package dev.jebol.extension.postgres;

import dev.jebol.application.Command;
import dev.jebol.application.ExtensionCommand;
import dev.jebol.domain.eval.Postbox;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.MapValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.TimeValue;
import dev.jebol.domain.value.UnsetValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;
import org.postgresql.core.Field;
import org.postgresql.core.Tuple;
import org.postgresql.util.ServerErrorMessage;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class SchemeCommands {

    private static final int REQUEST = 1;

    private static final int LIMIT = 2;

    private static final int NUMBER = 2;

    private static final int LATER_FORM = 3;

    private static final int ROWS = 4;

    private SchemeCommands() {
    }

    static List<ExtensionCommand> commands() {
        return List.of(
                new ExtensionCommand("scheme-open", "{Connects for the scheme: a handle, or a map of what failed}"
                        + " spec [block!] {user password host port path query} ref [url!]", SchemeCommands::open),
                new ExtensionCommand("scheme-request", "{Runs one of the scheme's requests} db [handle!]"
                        + " form [block!] limit [number! time!]", SchemeCommands::request),
                new ExtensionCommand("scheme-request-later", "{Queues one of the scheme's requests} db [handle!]"
                        + " port [port!] id [integer!] form [block!] rows [integer!]", SchemeCommands::requestLater),
                new ExtensionCommand("scheme-collect", "{Takes what has arrived since it was last asked}"
                        + " db [handle!]", SchemeCommands::collect),
                new ExtensionCommand("scheme-watch", "{Wakes the port for each notification} db [handle!]"
                        + " port [port!]", SchemeCommands::watch),
                new ExtensionCommand("scheme-cancel", "{Cancels the request that is running} db [handle!]",
                        SchemeCommands::cancel),
                new ExtensionCommand("scheme-open?", "{Is the connection open?} db [handle!]",
                        SchemeCommands::isOpen),
                new ExtensionCommand("scheme-runtime", "{Returns the settings the server reported} db [handle!]",
                        SchemeCommands::runtime));
    }

    private static PostgresDatabase database(Command call) {
        return PostgresCommands.resolveDatabase(call, call.arguments().getFirst());
    }

    private static Value open(Command call) {
        List<Value> spec = ((AnyBlockValue) call.arguments().getFirst()).remaining();
        try {
            PostgresAddress address = PostgresAddress.fromSpec(readText(spec.get(0)), readText(spec.get(1)),
                    readText(spec.get(2)).orElse(""), (int) ((IntegerValue) spec.get(3)).magnitude(),
                    readText(spec.get(4)).orElse(""), readText(spec.get(5)).orElse(""));
            UrlValue shown = (UrlValue) call.arguments().get(1);
            return PostgresCommands.connect(call, address, shown);
        } catch (PostgresFailure failed) {
            return describe(failed);
        }
    }

    private static Optional<String> readText(Value value) {
        return value instanceof AnyStringValue text ? Optional.of(text.text()) : Optional.empty();
    }

    private static Value request(Command call) {
        SchemeForm form = SchemeForm.read((AnyBlockValue) call.arguments().get(REQUEST));
        Duration limit = readLimit(call.arguments().get(LIMIT));
        try {
            return describe(database(call).requests().perform(call, form, limit));
        } catch (PostgresFailure failed) {
            return failed.isTimeout() ? NoneValue.none() : describe(QueryAnswer.failed(failed));
        }
    }

    private static Duration readLimit(Value limit) {
        return limit instanceof TimeValue time
                ? Duration.ofNanos(time.nanoseconds())
                : Duration.ofMillis(Math.round(Double.parseDouble(limit.toString()) * 1000));
    }

    private static Value requestLater(Command call) {
        List<Value> arguments = call.arguments();
        SchemeForm form = SchemeForm.read((AnyBlockValue) arguments.get(LATER_FORM));
        int rows = (int) ((IntegerValue) arguments.get(ROWS)).magnitude();
        PortValue port = (PortValue) arguments.get(REQUEST);
        Postbox postbox = call.postbox();
        database(call).requests().performLater(rows > 0 ? SchemeForm.streamOf(form, rows) : form,
                ((IntegerValue) arguments.get(NUMBER)).magnitude(), () -> {
                    postbox.post(port, "read");
                    call.wake();
                });
        return UnsetValue.unset();
    }

    private static Value collect(Command call) {
        List<Value> taken = new ArrayList<>();
        for (SchemeRequests.Arrival arrival : database(call).requests().takeArrivals()) {
            taken.add(switch (arrival) {
                case SchemeRequests.Answered answered -> BlockValue.of(List.of(IntegerValue.of(answered.request()),
                        LogicValue.of(answered.last()), describe(answered.answer())));
                case SchemeRequests.Notified notified -> MapValue.of(List.of(
                        WordValue.of("pid"), notified.about().get(0),
                        WordValue.of("channel"), notified.about().get(1),
                        WordValue.of("payload"), notified.about().get(2)));
            });
        }
        return BlockValue.of(taken);
    }

    private static Value watch(Command call) {
        WeakReference<PortValue> port = new WeakReference<>((PortValue) call.arguments().get(1));
        Postbox postbox = call.postbox();
        database(call).requests().watch(call, () -> Optional.ofNullable(port.get()).ifPresent(woken -> {
            postbox.post(woken, "read");
            call.wake();
        }));
        return UnsetValue.unset();
    }

    private static Value cancel(Command call) {
        return LogicValue.of(database(call).requests().cancelRunning());
    }

    private static Value isOpen(Command call) {
        return LogicValue.of(!database(call).isClosed());
    }

    private static Value runtime(Command call) {
        List<Value> settings = new ArrayList<>();
        for (Map.Entry<String, String> each : database(call).engine().getParameterStatuses().entrySet()) {
            settings.add(WordValue.of(each.getKey()));
            settings.add(StringValue.of(each.getValue()));
        }
        return MapValue.of(settings);
    }

    private static Value describe(QueryAnswer answer) {
        return BlockValue.of(List.of(
                answer.failure().<Value>map(SchemeCommands::describe).orElseGet(NoneValue::none),
                BlockValue.of(answer.columns().stream().map(SchemeCommands::describe).toList()),
                BlockValue.of(answer.rows().stream().map(SchemeCommands::describe).toList()),
                answer.tag().<Value>map(StringValue::of).orElseGet(NoneValue::none),
                LogicValue.of(answer.cursor().isPresent()),
                BlockValue.of(answer.notices().stream().map(SchemeCommands::describe).toList())));
    }

    private static Value describe(Field column) {
        return BlockValue.of(List.of(StringValue.of(column.getColumnLabel()), IntegerValue.of(column.getTableOid()),
                IntegerValue.of(column.getPositionInTable()), IntegerValue.of(column.getOID()),
                IntegerValue.of(column.getLength()), IntegerValue.of(column.getMod()),
                IntegerValue.of(column.getFormat())));
    }

    private static Value describe(Tuple row) {
        List<Value> values = new ArrayList<>(row.fieldCount());
        for (int column = 0; column < row.fieldCount(); column++) {
            byte[] text = row.get(column);
            values.add(text == null ? NoneValue.none() : StringValue.of(new String(text, StandardCharsets.UTF_8)));
        }
        return BlockValue.of(values);
    }

    private static Value describe(PostgresFailure failure) {
        return failure.fields().map(SchemeCommands::describe).orElseGet(() -> MapValue.of(List.of(
                WordValue.of("sql-state"), StringValue.of(failure.state()),
                WordValue.of("message"), StringValue.of(failure.reason()))));
    }

    private static Value describe(ServerErrorMessage sent) {
        List<Value> fields = new ArrayList<>();
        addField(fields, "severity", sent.getSeverity());
        addField(fields, "sql-state", sent.getSQLState());
        addField(fields, "message", sent.getMessage());
        addField(fields, "detail", sent.getDetail());
        addField(fields, "hint", sent.getHint());
        addField(fields, "position", writeUnlessZero(sent.getPosition()));
        addField(fields, "internal-position", writeUnlessZero(sent.getInternalPosition()));
        addField(fields, "internal-query", sent.getInternalQuery());
        addField(fields, "where", sent.getWhere());
        addField(fields, "schema-name", sent.getSchema());
        addField(fields, "table-name", sent.getTable());
        addField(fields, "column-name", sent.getColumn());
        addField(fields, "datatype-name", sent.getDatatype());
        addField(fields, "constraint-name", sent.getConstraint());
        addField(fields, "file", sent.getFile());
        addField(fields, "line", writeUnlessZero(sent.getLine()));
        addField(fields, "routine", sent.getRoutine());
        return MapValue.of(fields);
    }

    private static void addField(List<Value> fields, String name, String text) {
        if (text != null) {
            fields.add(WordValue.of(name));
            fields.add(StringValue.of(text));
        }
    }

    private static String writeUnlessZero(int number) {
        return number == 0 ? null : String.valueOf(number);
    }
}
