package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.ports.TcpPort;

import org.jebol.domain.date.part.DatePart;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.QueriedFields;
import org.jebol.domain.eval.ports.ActionSentToPort;
import org.jebol.domain.eval.ports.ServesPortActions;
import org.jebol.domain.host.FileInformation;
import org.jebol.domain.host.FilePort;
import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.ports.Ports;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.security.PolicyAccess;
import org.jebol.domain.eval.VectorQuery;
import org.jebol.domain.host.HostService;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.UrlValue;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.HandleValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.FileValue;
import org.jebol.domain.value.TimeValue;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.VectorValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.WordValue;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class QueryAction extends PortAction {

    private static final List<String> CONSOLE_MEASUREMENTS =
            List.of("buffer-cols", "buffer-rows", "window-cols", "window-rows", "length");

    private static final int COLUMNS_TERMINAL_IS_ASSUMED_TO_HAVE = 80;

    private static final int SECONDS_MINUTE = 60;

    public QueryAction(GrantedServices granted, Ports ports) {
        super(granted, ports);
    }

    @Override
    public String nativeName() {
        return "query";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("target", Set.of(FileValue.TYPE, DateValue.TYPE,
                        HandleValue.TYPE, PortValue.TYPE, UrlValue.TYPE,
                        BlockValue.TYPE, WordValue.TYPE, VectorValue.TYPE)),
                Parameter.of("field",
                        Set.of(WordValue.TYPE, BlockValue.TYPE, NoneValue.TYPE, Datatype.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("mode");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value target = arguments.get(0);
            Value field = arguments.get(1);
            return switch (target) {
                case VectorValue vector -> new VectorFields(vector).answer(field, evaluator);
                case DateValue date -> new DateFields(date).answer(field, evaluator);
                case HandleValue handle -> new HandleFields(handle).answer(field, evaluator);
                case PortValue console when console.schemeName().equals("console") ->
                        new ConsoleMeasurements().answer(field, evaluator);
                case FileValue file when !(field instanceof NoneValue) ->
                        askFile(file.text(), field, evaluator);
                case PortValue tcp when TcpPort.isTcp(tcp) && !(field instanceof NoneValue) ->
                        ports.tcpPort().query(tcp, field);
                case PortValue port -> field instanceof NoneValue
                        ? portFieldNames(port, evaluator)
                        : askNativelyServedPort(port, field, evaluator);
                default -> askPortNamedBy(target, arguments, refinements, evaluator, context);
            };
        };
    }

    static Value readDateField(DateValue date, AnyWordValue field, Evaluator evaluator) {
        return new DateFields(date).answer(field, evaluator);
    }

    private Value askPortNamedBy(Value target, List<Value> arguments, Set<String> refinements,
            Evaluator evaluator, Context context) {

        PortValue port = ports.makePortFor(target, evaluator, context);
        return ActionSentToPort
                .answerOnPort(port, this, arguments, refinements, evaluator)
                .orElseGet(() -> arguments.get(1) instanceof NoneValue
                        ? portFieldNames(port, evaluator)
                        : askNativelyServedPort(port, arguments.get(1), evaluator));
    }

    private Value askNativelyServedPort(PortValue port, Value field, Evaluator evaluator) {
        if (port.schemeName().equals("udp") && field instanceof AnyWordValue word
                && word.canonical().equals("local-port")) {
            return ports.datagramLocalPort(port);
        }
        if (!port.isAFile()) {
            throw ports.refuseWithNoActionFor(nativeName());
        }
        return askFile(ports.portPath(port), field, evaluator);
    }

    private Value askFile(String path, Value field, Evaluator evaluator) {
        granted.require(HostService.FILES);
        if (path.isEmpty()) {
            return NoneValue.none();
        }
        if (ports.namesDirectory(path, evaluator)) {
            ports.requireFilePolicy(path, evaluator, Set.of(PolicyAccess.READ));
        }
        FilePort files = evaluator.ports().files();
        return ports.runThroughFileSystem(() -> files.describe(path)
                .<Value>map(about -> new FileFields(about,
                                files.locationFor(path))
                        .answer(field, evaluator))
                .orElseGet(NoneValue::none));
    }

    private Value portFieldNames(PortValue port, Evaluator evaluator) {
        return listNamesItsJavaActorGives(port, evaluator)
                .orElseGet(() -> listNamesInSchemesInfo(port));
    }

    private Optional<Value> listNamesItsJavaActorGives(PortValue port, Evaluator evaluator) {
        if (!(port.readFieldValue("actor") instanceof ServesPortActions served)) {
            return Optional.empty();
        }
        return served.answers(nativeName(), List.of(port, NoneValue.none()), Set.of(), evaluator);
    }

    private Value listNamesInSchemesInfo(PortValue port) {
        Value described = port.context().readValueAt("scheme", "info");
        if (!(described instanceof ObjectValue(Context info))) {
            return BlockValue.of(List.of());
        }
        return BlockValue.of(info.slots().stream()
                .<Value>map(slot -> WordValue.of(slot.spelling())).collect(Lists.snapshot()));
    }

    private abstract static class ObjectFieldsWithoutSelf extends QueriedFields {

        @Override
        protected Value gatherEveryFieldIntoObject(Evaluator evaluator) {
            return withEveryFieldIn(new ObjectValue(Context.root()));
        }
    }

    private static final class VectorFields extends QueriedFields {

        private final VectorValue vector;

        VectorFields(VectorValue vector) {
            this.vector = vector;
        }

        @Override
        protected List<String> names() {
            return VectorQuery.FIELDS;
        }

        @Override
        protected Optional<Value> findFieldNamed(String asked) {
            return VectorQuery.readField(vector, asked);
        }

        @Override
        protected Optional<Value> findFieldAmongSeveral(String asked) {
            return VectorQuery.readFieldAmongSeveral(vector, asked);
        }

        @Override
        protected Value answerUnknownAlone(AnyWordValue asked) {
            throw cannotUse(asked, VectorValue.TYPE);
        }
    }

    private static final class DateFields extends QueriedFields {

        private final DateValue date;

        DateFields(DateValue date) {
            this.date = date;
        }

        @Override
        protected List<String> names() {
            return DatePart.partNames();
        }

        @Override
        protected Optional<Value> findFieldNamed(String asked) {
            return names().contains(asked)
                    ? Optional.of(DatePart.readFrom(date, WordValue.of(asked)))
                    : Optional.empty();
        }

        @Override
        protected Value answerUnknownAlone(AnyWordValue asked) {
            return asked.canonical().equals("spec") ? date : UnsetValue.unset();
        }

        @Override
        protected Value answerUnknownInBlock(AnyWordValue asked) {
            return NoneValue.none();
        }

        @Override
        protected boolean answersItsNames() {
            return true;
        }
    }

    private static final class HandleFields extends QueriedFields {

        private final HandleValue handle;

        HandleFields(HandleValue handle) {
            this.handle = handle;
        }

        @Override
        protected List<String> names() {
            return List.of("type");
        }

        @Override
        protected Optional<Value> findFieldNamed(String asked) {
            return names().contains(asked) ? Optional.of(WordValue.of(handle.typeName())) : Optional.empty();
        }

        @Override
        protected Value answerUnknownAlone(AnyWordValue asked) {
            throw cannotUse(asked, HandleValue.TYPE);
        }

        @Override
        protected boolean answersItsNames() {
            return true;
        }
    }

    private static final class ConsoleMeasurements extends ObjectFieldsWithoutSelf {

        private static final int MEASURE_HOST_DOES_NOT_REPORT = 0;

        @Override
        protected List<String> names() {
            return CONSOLE_MEASUREMENTS;
        }

        @Override
        protected Optional<Value> findFieldNamed(String asked) {
            if (!names().contains(asked)) {
                return Optional.empty();
            }
            return Optional.of(IntegerValue.of(asked.equals("window-cols")
                    ? COLUMNS_TERMINAL_IS_ASSUMED_TO_HAVE
                    : MEASURE_HOST_DOES_NOT_REPORT));
        }

        @Override
        protected Value readFieldInObject(String part) {
            return IntegerValue.of(MEASURE_HOST_DOES_NOT_REPORT);
        }

        @Override
        protected Value answerUnknownAlone(AnyWordValue asked) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
        }
    }

    private static final class FileFields extends ObjectFieldsWithoutSelf {

        private final FileInformation about;
        private final String wholePath;

        FileFields(FileInformation about, String wholePath) {
            this.about = about;
            this.wholePath = wholePath;
        }

        @Override
        protected List<String> names() {
            return List.of("name", "size", "type", "date", "modified", "accessed", "created");
        }

        @Override
        protected Optional<Value> findFieldNamed(String asked) {
            return switch (asked) {
                case "name" -> Optional.of(FileValue.of(wholePath));
                case "size" -> Optional.of(about.size().<Value>map(IntegerValue::of).orElseGet(NoneValue::none));
                case "type" -> Optional.of(WordValue.of(about.isDirectory() ? "dir" : "file"));
                case "date", "modified" -> Optional.of(asDateValue(about.modified()));
                case "accessed" -> Optional.of(asDateValue(about.accessed()));
                case "created" -> Optional.of(asDateValue(about.created()));
                default -> Optional.empty();
            };
        }

        @Override
        protected Value answerUnknownAlone(AnyWordValue asked) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
        }

        @Override
        protected Value readFieldInObject(String part) {
            return part.equals("date") ? NoneValue.none() : super.readFieldInObject(part);
        }

        private Value asDateValue(Optional<Instant> moment) {
            return moment.<Value>map(when -> {
                ZonedDateTime here = ZonedDateTime.ofInstant(when, ZoneId.systemDefault());
                return new DateValue(here.getYear(), here.getMonthValue(), here.getDayOfMonth(),
                        Optional.of(TimeValue.ofNanoseconds(here.toLocalTime().toNanoOfDay())),
                        Optional.of(here.getOffset().getTotalSeconds() / SECONDS_MINUTE));
            }).orElseGet(NoneValue::none);
        }
    }
}
