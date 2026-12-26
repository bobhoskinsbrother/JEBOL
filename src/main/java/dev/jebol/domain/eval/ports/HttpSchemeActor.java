package dev.jebol.domain.eval.ports;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.eval.security.PolicyClass;
import dev.jebol.domain.host.HttpPort;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.EndValue;
import dev.jebol.domain.value.ErrorCategory;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.MapValue;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public final class HttpSchemeActor extends DefaultNative implements ServesPortActions {

    private static final String ARGUMENT_NOTHING_CAN_FILL = "internal";

    private static final String OCTETS_CONTENT_TYPE = "application/octet-stream";

    private static final String MAP_CONTENT_TYPE = "application/json; charset=utf-8";

    private static final String FORM_CONTENT_TYPE = "application/x-www-form-urlencoded; charset=utf-8";

    private final String scheme;
    private final HttpPort host;

    public HttpSchemeActor(String scheme, HttpPort host) {
        this.scheme = scheme;
        this.host = host;
        declare(BlockValue.of(List.of(NoneValue.none(), WordValue.of(ARGUMENT_NOTHING_CAN_FILL))),
                parametersAsWritten());
    }

    @Override
    public String nativeName() {
        return "the " + scheme + " actor";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of(ARGUMENT_NOTHING_CAN_FILL, Set.of(EndValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            throw Raised.of(EvaluationFailure.CANNOT_USE, WordValue.of(nativeName()));
        };
    }

    @Override
    public Optional<Value> answers(String action, List<Value> arguments,
            Set<String> refinements, Evaluator evaluator) {

        if (!(arguments.get(0) instanceof PortValue port)) {
            return Optional.empty();
        }
        return switch (action) {
            case "read" -> Optional.of(fetchThroughHost(port, arguments, refinements, evaluator));
            case "write" -> Optional.of(sendThroughHost(port, arguments.get(1), refinements, evaluator));
            case "open" -> Optional.of(open(port));
            case "close" -> Optional.of(close(port));
            default -> Optional.empty();
        };
    }

    private Value open(PortValue port) {
        port.findEventQueue();
        port.markOpen(true);
        return port;
    }

    private Value close(PortValue port) {
        port.markOpen(false);
        return port;
    }

    private Value fetchThroughHost(
            PortValue port, List<Value> arguments, Set<String> refinements, Evaluator evaluator) {

        WhatWasAsked asked = WhatWasAsked.readFrom(arguments, refinements);
        HttpPort.Answer answer = fetch(port, asked, evaluator);
        port.markOpen(true);
        port.setField("data", BinaryValue.ofBytes(answer.body()));
        if (asked.all()) {
            return BlockValue.of(List.of(
                    IntegerValue.of(answer.status()),
                    headersAsBlock(answer),
                    answerBody(answer, asked)));
        }
        requireAnswerRatherThanErrorPage(answer, evaluator);
        return answerBody(answer, asked);
    }

    private Value sendThroughHost(
            PortValue port, Value data, Set<String> refinements, Evaluator evaluator) {

        OutgoingRequest sent = readOutgoing(data, evaluator);
        WhatWasAsked asked = WhatWasAsked.readFrom(List.of(port), refinements);
        HttpPort.Answer answer = send(port, sent, evaluator);
        port.markOpen(true);
        port.setField("data", BinaryValue.ofBytes(answer.body()));
        Value body = sent.isAnsweredInText() && !asked.binary()
                ? answerBody(answer, asked)
                : BinaryValue.ofBytes(answer.body());
        if (asked.all()) {
            return BlockValue.of(List.of(IntegerValue.of(answer.status()), headersAsBlock(answer), body));
        }
        requireAnswerRatherThanErrorPage(answer, evaluator);
        return body;
    }

    private OutgoingRequest readOutgoing(Value data, Evaluator evaluator) {
        return switch (data) {
            case BinaryValue octets -> new OutgoingRequest(OCTETS_CONTENT_TYPE, octets.octetsFromHere());
            case MapValue fields -> new OutgoingRequest(MAP_CONTENT_TYPE, encodeAsJson(fields, evaluator));
            case AnyBlockValue dialect -> readWriteDialect(dialect.remaining(), evaluator);
            default -> new OutgoingRequest(FORM_CONTENT_TYPE,
                    Molder.form(data).getBytes(StandardCharsets.UTF_8));
        };
    }

    private OutgoingRequest readWriteDialect(List<Value> items, Evaluator evaluator) {
        int at = 0;
        String method = "POST";
        if (at < items.size() && items.get(at) instanceof WordValue named) {
            method = named.spelling();
            at++;
        }
        Optional<String> path = Optional.empty();
        if (at < items.size() && (items.get(at) instanceof FileValue || items.get(at) instanceof UrlValue)) {
            path = Optional.of(((AnyStringValue) items.get(at)).text());
            at++;
        }
        List<Value> headers = List.of();
        if (at < items.size() && items.get(at) instanceof AnyBlockValue written) {
            headers = written.remaining();
            at++;
        } else if (at < items.size() && items.get(at) instanceof MapValue written) {
            headers = written.flatten();
            at++;
        }
        byte[] content = at < items.size() ? readContent(items.get(at), evaluator) : new byte[0];
        return new OutgoingRequest(method, path, readHeaderPairs(headers), content);
    }

    private byte[] readContent(Value given, Evaluator evaluator) {
        return switch (given) {
            case AnyStringValue text -> text.asOctets();
            case BinaryValue octets -> octets.octetsFromHere();
            case MapValue fields -> encodeAsJson(fields, evaluator);
            default -> new byte[0];
        };
    }

    private byte[] encodeAsJson(MapValue fields, Evaluator evaluator) {
        Value encode = evaluator.systemContext().findSlotFor("encode").value();
        Value written = evaluator.applyFunction(encode, List.of(WordValue.of("JSON"), fields));
        return written.asOctets();
    }

    private List<String> readHeaderPairs(List<Value> written) {
        List<String> flat = new ArrayList<>();
        for (Value each : written) {
            if (each instanceof AnyWordValue word) {
                flat.add(word.spelling());
            } else if (each instanceof AnyStringValue text) {
                flat.add(text.text());
            }
        }
        return flat;
    }

    private void requireNetPolicy(String url, Evaluator evaluator) {
        evaluator.policies().require(
                PolicyClass.NET, PolicyAccess.EXECUTE, Optional.of(WebAddress.asTcpAddress(url)));
    }

    private HttpPort.Answer send(PortValue port, OutgoingRequest sent, Evaluator evaluator) {
        String url = sent.path().map(path -> path.contains("://") ? path : findOrigin(requestUrl(port)) + path)
                .orElseGet(() -> requestUrl(port));
        requireNetPolicy(url, evaluator);
        try {
            return host.fetch(new HttpPort.Request(url, sent.method(), sent.headerNames(), sent.headerValues(),
                    sent.content(), followsRedirects(port), httpTimeout(port)));
        } catch (HttpPort.Refused refused) {
            throw new Raised(ErrorValue.of(ErrorCategory.ACCESS,
                    refused.errorId(), refused.getMessage(),
                    StringValue.of(refused.subject())));
        }
    }

    private String findOrigin(String url) {
        int afterScheme = url.indexOf("://") + "://".length();
        int pathStarts = url.indexOf('/', afterScheme);
        return pathStarts < 0 ? url : url.substring(0, pathStarts);
    }

    private HttpPort.Answer fetch(PortValue port, WhatWasAsked asked, Evaluator evaluator) {
        requireNetPolicy(requestUrl(port), evaluator);
        HttpPort.Request request = new HttpPort.Request(
                requestUrl(port),
                httpMethod(port),
                listHeaderNamesFrom(port, asked),
                listHeaderValuesFrom(port, asked),
                contentBytes(port),
                followsRedirects(port),
                httpTimeout(port));
        try {
            return host.fetch(request);
        } catch (HttpPort.Refused refused) {
            throw new Raised(ErrorValue.of(ErrorCategory.ACCESS,
                    refused.errorId(), refused.getMessage(),
                    StringValue.of(refused.subject())));
        }
    }

    private void requireAnswerRatherThanErrorPage(HttpPort.Answer answer, Evaluator evaluator) {
        if (answer.status() < 400 && answer.status() != 300) {
            return;
        }
        String phrase = findPhraseFor(answer.status(), evaluator).orElse("Unknown error response");
        throw new Raised(ErrorValue.of(ErrorCategory.ACCESS,
                "protocol", phrase, StringValue.of(phrase)));
    }

    private Value answerBody(HttpPort.Answer answer, WhatWasAsked asked) {
        if (asked.binary()) {
            return trimOf(BinaryValue.ofBytes(answer.body()), asked, answer);
        }
        Value body = readTextFrom(answer)
                .<Value>map(StringValue::of)
                .orElseGet(() -> BinaryValue.ofBytes(answer.body()));
        if (asked.string() || asked.lines()) {
            body = StringValue.of(asTextOf(body));
        }
        if (asked.lines()) {
            return BlockValue.ofLines(((StringValue) body).linesDroppingOneTrailingEmptyLine());
        }
        return trimOf(body, asked, answer);
    }

    private Optional<String> readTextFrom(HttpPort.Answer answer) {
        Optional<String> contentType = answer.readHeaderNamed("Content-Type");
        if (contentType.isEmpty()) {
            return Optional.empty();
        }
        Optional<String> charset = findCharsetIn(contentType.orElseThrow());
        if (charset.isPresent()) {
            return decodeAs(charset.orElseThrow(), answer.body());
        }
        String type = contentType.orElseThrow().trim().toLowerCase(Locale.ROOT);
        return type.startsWith("text/") || type.startsWith("application/json")
                ? Optional.of(asTextOf(BinaryValue.ofBytes(answer.body())))
                : Optional.empty();
    }

    private static Optional<String> findCharsetIn(String contentType) {
        int named = contentType.toLowerCase(Locale.ROOT).indexOf("charset=");
        if (named < 0) {
            return Optional.empty();
        }
        String after = contentType.substring(named + "charset=".length()).trim();
        if (after.startsWith("\"")) {
            int closed = after.indexOf('"', 1);
            return closed < 0 ? Optional.empty() : Optional.of(after.substring(1, closed));
        }
        int ended = after.indexOf(';');
        String name = (ended < 0 ? after : after.substring(0, ended)).trim();
        return name.isEmpty() ? Optional.empty() : Optional.of(name);
    }

    private static Optional<String> decodeAs(String charset, byte[] body) {
        try {
            return Optional.of(Charset.forName(charset).newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(body)).toString());
        } catch (IllegalArgumentException | CharacterCodingException undecodable) {
            return Optional.empty();
        }
    }

    private static String asTextOf(Value body) {
        if (body instanceof AnyStringValue text) {
            return text.text();
        }
        byte[] bytes = ((BinaryValue) body).octetsFromHere();
        return new FileReading.TextBehindItsMark().decode(bytes)
                .orElseGet(() -> new String(bytes, StandardCharsets.UTF_8));
    }

    private Value trimOf(Value body, WhatWasAsked asked, HttpPort.Answer answer) {
        if (answer.status() == 206) {
            return body;
        }
        RebolSeries octetsOrText = (RebolSeries) body;
        RebolSeries from = asked.index() == 0
                ? octetsOrText
                : octetsOrText.atIndex((int) Math.min(asked.index() + 1, octetsOrText.storageLength() + 1));
        if (asked.length().isEmpty()) {
            return from;
        }
        return from.copyFront((int) Math.min(asked.length().orElseThrow(), from.lengthFromHere()),
                false, Set.of());
    }

    private Value headersAsBlock(HttpPort.Answer answer) {
        List<Value> flat = new ArrayList<>();
        for (int at = 0; at < answer.headerNames().size(); at++) {
            flat.add(StringValue.of(answer.headerNames().get(at)));
            flat.add(StringValue.of(answer.headerValues().get(at)));
        }
        return BlockValue.of(flat);
    }

    private Optional<String> findPhraseFor(int status, Evaluator evaluator) {
        Value system = evaluator.systemContext().findSlotFor("system").value();
        Value codes = system.readFieldValue("catalog").readFieldValue("http-status-codes");
        if (!(codes instanceof MapValue phrases)) {
            return Optional.empty();
        }
        return Optional.ofNullable(phrases.select(IntegerValue.of(status)))
                .filter(AnyStringValue.class::isInstance)
                .map(phrase -> ((AnyStringValue) phrase).text());
    }

    private String requestUrl(PortValue port) {
        Value spec = port.readFieldValue("spec");
        Value reference = spec.readFieldValue("ref");
        if (reference instanceof AnyStringValue written && !(reference instanceof FileValue)) {
            return written.text();
        }
        String hostName = readAnyStringIn(spec, "host");
        long portNumber = readIntegerIn(spec, "port").orElse(0L);
        String path = readAnyStringIn(spec, "path");
        String namedPort = portNumber == 0 ? "" : ":" + portNumber;
        return scheme + "://" + hostName + namedPort + (path.isEmpty() ? "/" : path);
    }

    private String httpMethod(PortValue port) {
        Value method = port.readFieldValue("spec").readFieldValue("method");
        return method instanceof AnyWordValue word ? word.spelling() : "GET";
    }

    private List<String> listHeaderNamesFrom(PortValue port, WhatWasAsked asked) {
        List<Value> flat = flattenHeadersFrom(port);
        List<String> names = new ArrayList<>();
        for (int at = 0; at < flat.size(); at += 2) {
            names.add(((AnyStringValue) flat.get(at)).text());
        }
        asked.range().ifPresent(range -> names.add("Range"));
        return names;
    }

    private List<String> listHeaderValuesFrom(PortValue port, WhatWasAsked asked) {
        List<Value> flat = flattenHeadersFrom(port);
        List<String> values = new ArrayList<>();
        for (int at = 1; at < flat.size(); at += 2) {
            values.add(((AnyStringValue) flat.get(at)).text());
        }
        asked.range().ifPresent(range -> values.add(range));
        return values;
    }

    private List<Value> flattenHeadersFrom(PortValue port) {
        Value headers = port.readFieldValue("spec").readFieldValue("headers");
        if (!(headers instanceof AnyBlockValue written)) {
            return List.of();
        }
        List<Value> flat = new ArrayList<>();
        for (Value each : written.remaining()) {
            if (each instanceof AnyWordValue word) {
                flat.add(StringValue.of(word.spelling()));
            } else if (each instanceof AnyStringValue text) {
                flat.add(StringValue.of(text.text()));
            }
        }
        return flat;
    }

    private byte[] contentBytes(PortValue port) {
        Value content = port.readFieldValue("spec").readFieldValue("content");
        return switch (content) {
            case AnyStringValue written -> written.asOctets();
            case BinaryValue carried -> carried.octetsFromHere();
            default -> new byte[0];
        };
    }

    private boolean followsRedirects(PortValue port) {
        Value redirects = port.readFieldValue("spec").readFieldValue("redirect?");
        return !(redirects instanceof NoneValue) && redirects.isTruthy();
    }

    private Optional<Duration> httpTimeout(PortValue port) {
        return readIntegerIn(port.readFieldValue("spec"), "timeout")
                .filter(seconds -> seconds > 0)
                .map(Duration::ofSeconds);
    }

    private static String readAnyStringIn(Value spec, String field) {
        Value held = spec.readFieldValue(field);
        return held instanceof AnyStringValue written ? written.text() : "";
    }

    private static Optional<Long> readIntegerIn(Value spec, String field) {
        Value held = spec.readFieldValue(field);
        return held instanceof IntegerValue(long magnitude)
                ? Optional.of(magnitude)
                : Optional.empty();
    }

    private record OutgoingRequest(String method, Optional<String> path, List<String> headerPairs, byte[] content) {

        private static final Set<String> TEXT_ANSWERED_METHODS = Set.of("GET", "POST", "PATCH");

        OutgoingRequest(String contentType, byte[] content) {
            this("POST", Optional.empty(), List.of("Content-Type", contentType), content);
        }

        List<String> headerNames() {
            return everyOther(0);
        }

        List<String> headerValues() {
            return everyOther(1);
        }

        boolean isAnsweredInText() {
            return TEXT_ANSWERED_METHODS.contains(method.toUpperCase(Locale.ROOT));
        }

        private List<String> everyOther(int startingAt) {
            List<String> picked = new ArrayList<>();
            for (int pair = 0; pair + 1 < headerPairs.size(); pair += 2) {
                picked.add(headerPairs.get(pair + startingAt));
            }
            return picked;
        }
    }

    private record WhatWasAsked(
            boolean binary, boolean string, boolean lines, boolean all, boolean partial,
            long index, Optional<Long> length) {

        static WhatWasAsked readFrom(List<Value> arguments, Set<String> refinements) {
            if (refinements.contains("lines") && refinements.contains("binary")) {
                throw Raised.of(EvaluationFailure.BAD_REFINE, WordValue.of("binary"));
            }
            if (refinements.contains("string") && refinements.contains("binary")) {
                throw Raised.of(EvaluationFailure.BAD_REFINES);
            }
            boolean string = refinements.contains("string");
            boolean lines = refinements.contains("lines");
            boolean partial = !lines && (refinements.contains("part") || refinements.contains("seek"));
            long index = partial
                    ? readNumberAt(arguments, refinements.contains("part") ? 2 : 1).orElse(0L)
                    : 0L;
            Optional<Long> part = partial ? readNumberAt(arguments, 1) : Optional.empty();
            boolean binary = refinements.contains("binary") || (partial && !string);
            return new WhatWasAsked(binary, string, lines, refinements.contains("all"), partial,
                    index, part.map(count -> count + index));
        }

        private static Optional<Long> readNumberAt(List<Value> arguments, int position) {
            return position < arguments.size() && arguments.get(position) instanceof IntegerValue(long magnitude)
                    ? Optional.of(magnitude)
                    : Optional.empty();
        }

        Optional<String> range() {
            if (!partial) {
                return Optional.empty();
            }
            return Optional.of("bytes=" + index + "-"
                    + length.map(wanted -> String.valueOf(wanted - 1)).orElse(""));
        }
    }
}
