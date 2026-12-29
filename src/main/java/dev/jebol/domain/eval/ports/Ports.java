package dev.jebol.domain.eval.ports;

import dev.jebol.domain.eval.*;
import dev.jebol.domain.host.ClipboardPort;
import dev.jebol.domain.host.DigestPort;
import dev.jebol.domain.host.CertificateAuthority;
import dev.jebol.domain.host.FileInformation;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.NetworkPort;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.ErrorCategory;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.EventCatalogue;
import dev.jebol.domain.value.EventValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.JavaObjectValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.TextLines;
import dev.jebol.domain.value.TupleValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.SetWordValue;
import dev.jebol.domain.value.UtfStringDecoder;

import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.eval.security.PolicyClass;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public final class Ports {

    private static final String CONSOLE_MODE_HEADING = "*console-modes*";

    private static final int OPEN_FAILED = 3;

    private static final boolean NOT_ITS_PARENTS = false;

    private static final int WHATEVER_NUMBER_MACHINE_HAS_FREE = 0;

    private static final Set<String> SCHEMES_CHECKED_AGAINST_NET_POLICY = Set.of("tcp", "udp");

    private static final Set<String> SCHEMES_HOLDING_SOMETHING_OUTSIDE = Set.of("udp", "file");

    private static final Pattern WRITTEN_SLASHES_AT_END = Pattern.compile("/+$");

    private static final Pattern WRITTEN_AS_ADDRESS = Pattern.compile("\\d+(\\.\\d+){2,}");

    private static final int IPV4_PARTS = 4;

    private static final Set<String> UPDATABLE_SCHEMES = Set.of(
            "console", "dns", "clipboard", "tcp", "udp", "event", "system", "callback");

    private static final Set<String> SCHEMES_UPDATED_BEFORE_WAKING = Set.of(
            "file", "dir", "checksum", "crypt");

    private final GrantedServices granted;

    private final ChecksumPort checksumPort;

    private final CryptPort cryptPort = new CryptPort();

    private final TcpPort tcpPort = new TcpPort();

    private final Map<Context, FilePort.Held> heldFiles = new IdentityHashMap<>();

    private final FileSystemCalls fileSystem = new FileSystemCalls();

    private final BootDeclarations declarations = new BootDeclarations();

    private String modeTableSource = "";

    private Set<String> consoleModes = new LinkedHashSet<>();

    public Ports(GrantedServices granted, DigestPort digests) {
        this.granted = granted;
        this.checksumPort = new ChecksumPort(new Encodings(digests));
    }

    public CryptPort cryptPort() {
        return cryptPort;
    }

    public void useModeTable(String source) {
        this.modeTableSource = source;
        this.consoleModes = listConsoleModesInModeTable();
    }

    public Set<String> consoleModes() {
        return consoleModes;
    }

    private Set<String> listConsoleModesInModeTable() {
        List<Value> rows = declarations.rowsBelowHeader(modeTableSource);
        for (int at = 0; at + 1 < rows.size(); at++) {
            if (rows.get(at) instanceof AnyWordValue heading
                    && heading.canonical().equals(CONSOLE_MODE_HEADING)
                    && rows.get(at + 1) instanceof AnyBlockValue listed) {
                return listWordsIn(listed);
            }
        }
        return new LinkedHashSet<>();
    }

    private Set<String> listWordsIn(AnyBlockValue listed) {
        Set<String> named = new LinkedHashSet<>();
        for (Value each : listed.remaining()) {
            if (each instanceof AnyWordValue word) {
                named.add(word.canonical());
            }
        }
        return named;
    }

    public Value runThroughFileSystem(Supplier<Value> operation) {
        return fileSystem.answerOrRaise(operation);
    }

    public void requireFilePolicy(String path, Evaluator evaluator, Set<PolicyAccess> accesses) {
        FilePort files = evaluator.ports().files();
        Value subject = runThroughFileSystem(() -> FileValue.of(locateForPolicy(path, files)));
        for (PolicyAccess access : PolicyAccess.values()) {
            if (accesses.contains(access) && !(access == PolicyAccess.READ && isJudgedByNetRule(path, files))) {
                evaluator.policies().require(PolicyClass.FILE, access, Optional.of(subject));
            }
        }
    }

    private boolean isJudgedByNetRule(String path, FilePort files) {
        return !new FileReading.Wildcard(path).isPresent()
                && runThroughFileSystem(() -> LogicValue.of(files.comesFromUrl(path))).isTruthy();
    }

    public void requireEntryPolicy(String path, Evaluator evaluator) {
        FilePort files = evaluator.ports().files();
        Value entry = runThroughFileSystem(() -> FileValue.of(locateEntry(path, files)));
        evaluator.policies().require(PolicyClass.FILE, PolicyAccess.WRITE, Optional.of(entry));
    }

    private String locateEntry(String path, FilePort files) {
        String bare = WRITTEN_SLASHES_AT_END.matcher(path).replaceFirst("");
        String name = bare.substring(bare.lastIndexOf('/') + 1);
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            return files.locationFor(path);
        }
        String folder = bare.substring(0, bare.length() - name.length());
        Optional<String> within = locateInsideRoot(folder.isEmpty() ? "./" : folder, files);
        if (within.isEmpty()) {
            return files.locationFor(path);
        }
        String entry = WRITTEN_SLASHES_AT_END.matcher(within.get()).replaceFirst("") + "/" + name;
        Optional<String> leadsTo = locateInsideRoot(path, files);
        String asWritten = path.endsWith("/") || leadsTo.filter(place -> place.endsWith("/")).isPresent()
                ? entry + "/"
                : entry;
        return leadsTo.filter(asWritten::equalsIgnoreCase).orElse(asWritten);
    }

    private Optional<String> locateInsideRoot(String path, FilePort files) {
        try {
            return Optional.of(files.locationFor(path));
        } catch (FilePort.Denied leadsOutOfRoot) {
            return Optional.empty();
        }
    }

    private String locateForPolicy(String path, FilePort files) {
        FileReading.Wildcard wildcard = new FileReading.Wildcard(path);
        return wildcard.isPresent() ? wildcard.locateThrough(files) : files.locationFor(path);
    }

    public boolean namesDirectory(String path, Evaluator evaluator) {
        return path.endsWith("/") || runThroughFileSystem(() ->
                LogicValue.of(evaluator.ports().files().isDirectory(path))).isTruthy();
    }

    public boolean routesToScheme(Value source) {
        return source instanceof UrlValue
                || source instanceof BlockValue
                || source instanceof AnyWordValue;
    }

    public PortValue makePortFor(Value target, Evaluator evaluator, Context context) {
        if (target instanceof PortValue already) {
            return already;
        }
        Value built = evaluator.applyFunction(
                context.findSystemFunctionNamed("make-port*"), List.of(target));
        if (!(built instanceof PortValue port)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, target);
        }
        return port;
    }

    public PortValue openPortFor(Value address, Evaluator evaluator, Context context) {
        PortValue port = makePortFor(address, evaluator, context);
        if (port.actorWrittenInRebol().isPresent()) {
            return port;
        }
        requireServiceForScheme(port.schemeName());
        port.markOpen(true);
        return port;
    }

    public Optional<String> findFileNamedByUrl(Value target, Evaluator evaluator, Context context) {
        if (!(target instanceof UrlValue)) {
            return Optional.empty();
        }
        PortValue routed = openPortFor(target, evaluator, context);
        return routed.isAFile() ? Optional.of(portPath(routed)) : Optional.empty();
    }

    public String portPath(PortValue port) {
        return new SeekableFilePort(port).path();
    }

    public Raised refuseWithNoActionFor(String verb) {
        return Raised.of(EvaluationFailure.NO_PORT_ACTION, SetWordValue.of(verb));
    }

    public void requireServiceForScheme(String scheme) {
        switch (scheme) {
            case "console", "system", "callback", "bundled", "checksum", "crypt" ->
                    refuseToReachOutside();
            case "file", "dir" -> granted.require(HostService.FILES);
            case "tcp", "dns", "udp" -> granted.require(HostService.NETWORK);
            case "http", "https", "ws", "wss" -> granted.require(HostService.WEB);
            case "event" -> granted.require(HostService.WINDOWS);
            case "clipboard" -> granted.require(HostService.CLIPBOARD);
            case "midi" -> granted.require(HostService.MIDI);
            case "notification" -> granted.require(HostService.NOTIFICATIONS);
            case "location" -> granted.require(HostService.LOCATION);
            case "camera" -> granted.require(HostService.CAMERA);
            default -> throw Raised.saying(EvaluationFailure.NO_SERVICE,
                    scheme.isEmpty()
                            ? "that port has no scheme"
                            : "nothing here serves the " + scheme + " scheme",
                    schemeNamed(scheme));
        }
    }

    private void refuseToReachOutside() {
    }

    public Value readFrom(PortValue port, Evaluator evaluator, List<Value> arguments, PortRequest asked) {
        return switch (port.schemeName()) {
            case "console" -> lineReadFromConsole(evaluator, asked);
            case "clipboard" -> lastCopiedText(port, evaluator, asked);
            case "bundled" -> bundledModuleSource(port, evaluator);
            case "tcp" -> tcpPort.read(port);
            case "udp" -> readOneDatagramInto(port, evaluator);
            case "dns" -> resolveDnsQuery(port, evaluator);
            case "checksum" -> checksumPort.digestSoFarLeftInDataFieldAsWell(port);
            case "crypt" -> {
                cryptPort.refuseWhenClosed(port);
                yield cryptPort.read(port);
            }
            default -> throw Raised.saying(EvaluationFailure.NO_SERVICE,
                    "nothing here reads the " + port.schemeName() + " scheme",
                    schemeNamed(port.schemeName()));
        };
    }

    private static Value schemeNamed(String scheme) {
        return scheme.isEmpty() ? NoneValue.none() : WordValue.of(scheme);
    }

    private Value lineReadFromConsole(Evaluator evaluator, PortRequest asked) {
        granted.require(HostService.CONSOLE);
        ScreenForm form = new ScreenForm(evaluator);
        if (evaluator.ports().console().isTypedOnScreen() && form.canBeDrawn()) {
            return form.askForLine()
                    .map(line -> shapeConsoleLine(line, asked))
                    .orElseGet(NoneValue::none);
        }
        Value answer = runThroughFileSystem(() -> {
            byte[] line = evaluator.ports().console().readLineBytes();
            return shapeConsoleBytes(line == null ? new byte[0] : line, asked);
        });
        evaluator.haltIfRunIsOver();
        return answer;
    }

    private Value shapeConsoleBytes(byte[] line, PortRequest asked) {
        if (!asked.refinements().contains("string") && !asked.refinements().contains("lines")) {
            return BinaryValue.ofBytes(line);
        }
        return switch (UtfStringDecoder.decode(line, 0)) {
            case UtfStringDecoder.Text decoded -> shapeConsoleLine(decoded.text().replace("\r\n", "\n"), asked);
            case UtfStringDecoder.Refused refused -> NoneValue.none();
        };
    }

    private Value shapeConsoleLine(String line, PortRequest asked) {
        if (asked.refinements().contains("lines")) {
            return BlockValue.ofLines(TextLines.of(line).stream().<Value>map(StringValue::of).collect(Lists.snapshot()));
        }
        if (asked.refinements().contains("string")) {
            return StringValue.of(line);
        }
        return BinaryValue.ofBytes(line.getBytes(StandardCharsets.UTF_8));
    }

    private Value lastCopiedText(PortValue port, Evaluator evaluator, PortRequest asked) {
        granted.require(HostService.CLIPBOARD);
        Optional<String> given = askClipboard(evaluator);
        if (given.isEmpty()) {
            return NoneValue.none();
        }
        String whole = given.orElseThrow();
        String copied = asked.part()
                .filter(IntegerValue.class::isInstance)
                .map(wanted -> whole.substring(0, Math.clamp(
                        ((IntegerValue) wanted).magnitude(), 0, whole.length())))
                .orElse(whole);
        port.setField("data", StringValue.of(copied));
        if (asked.refinements().contains("lines")) {
            return BlockValue.ofLines(TextLines.of(copied).stream().<Value>map(StringValue::of).collect(Lists.snapshot()));
        }
        return StringValue.of(copied);
    }

    private Optional<String> askClipboard(Evaluator evaluator) {
        try {
            Optional<String> copied = evaluator.ports().clipboard().read();
            evaluator.haltIfRunIsOver();
            return copied;
        } catch (ClipboardPort.Unreachable unreachable) {
            throw Raised.of(EvaluationFailure.READ_ERROR,
                    WordValue.of("clipboard"), StringValue.of(unreachable.getMessage()));
        }
    }

    private Value bundledModuleSource(PortValue port, Evaluator evaluator) {
        return readNameBundledUrlAsksFor(port)
                .flatMap(name -> evaluator.bundledModules().readModuleSource(name))
                .map(source -> (Value) BinaryValue.ofBytes(source))
                .orElseThrow(() -> Raised.of(EvaluationFailure.CANNOT_OPEN, portReference(port)));
    }

    private Value portReference(PortValue port) {
        return port.readFieldValue("spec") instanceof ObjectValue spec
                ? spec.readFieldValue("ref")
                : NoneValue.none();
    }

    private Optional<String> readNameBundledUrlAsksFor(PortValue port) {
        if (!(port.readFieldValue("spec") instanceof ObjectValue spec)
                || !(spec.readFieldValue("host") instanceof AnyStringValue host)
                || !(spec.readFieldValue("path") instanceof NoneValue)
                || !(spec.readFieldValue("target") instanceof NoneValue)) {
            return Optional.empty();
        }
        return host.text().isEmpty() ? Optional.empty() : Optional.of(host.text());
    }

    private void requireNetPolicy(PortValue port, Evaluator evaluator) {
        UrlValue address = switch (port.schemeName()) {
            case "tcp" -> TcpPort.addressToOpen(port);
            case "udp" -> UrlValue.of("udp://" + findHostToSendTo(port) + ":" + portNumber(port));
            default -> UrlValue.of("dns://" + readHostNamedBy(port));
        };
        evaluator.policies().require(PolicyClass.NET, PolicyAccess.EXECUTE, Optional.of(address));
    }

    private Value resolveDnsQuery(PortValue port, Evaluator evaluator) {
        granted.require(HostService.NETWORK);
        requireNetPolicy(port, evaluator);
        String host = readHostNamedBy(port);
        NetworkPort network = evaluator.ports().network();
        return runThroughNetwork(() -> {
            if (host.isEmpty()) {
                return StringValue.of(network.hostName());
            }
            if (WRITTEN_AS_ADDRESS.matcher(host).matches()) {
                return hostNameForIpv4(host, network);
            }
            return network.resolveFirstIpv4Address(host)
                    .<Value>map(this::asTuple)
                    .orElseGet(NoneValue::none);
        });
    }

    private Value hostNameForIpv4(String address, NetworkPort network) {
        if (address.split("\\.").length != IPV4_PARTS) {
            return NoneValue.none();
        }
        return network.resolveHostName(address).<Value>map(StringValue::of).orElseGet(NoneValue::none);
    }

    private Value asTuple(String dotted) {
        return TupleValue.of(Arrays.stream(dotted.split("\\.")).mapToInt(Integer::parseInt).toArray());
    }

    private void queueWhatHappenedTo(PortValue port, String happened, Evaluator evaluator) {
        evaluator.queueOnSystemPort(new EventValue(EventCatalogue.findTypeIndexOf(happened).orElseThrow(),
                Set.of(), EventValue.Model.PORT, 0, port));
    }

    public Value readFromFileBehind(PortValue port, Evaluator evaluator, PortRequest asked) {
        granted.require(HostService.FILES);
        SeekableFilePort seekable = new SeekableFilePort(port);
        if (port.schemeName().equals("dir")) {
            requireFilePolicy(seekable.path(), evaluator, Set.of(PolicyAccess.READ));
            return runThroughFileSystem(() -> listNamesIn(evaluator.ports().files(), seekable.path()));
        }
        boolean wasClosed = !port.isOpen();
        if (wasClosed) {
            requireFilePolicy(seekable.path(), evaluator, Set.of(PolicyAccess.READ));
            port.markOpen(true);
            seekable.moveTo(0);
        } else {
            evaluator.policies().requireOpenFile(port, seekable.path(), PolicyAccess.READ);
        }
        asked.seek().filter(IntegerValue.class::isInstance)
                .ifPresent(at -> seekable.moveTo(((IntegerValue) at).magnitude()));
        Optional<Long> howMany = asked.part()
                .filter(IntegerValue.class::isInstance)
                .map(wanted -> ((IntegerValue) wanted).magnitude());
        if (howMany.isPresent() && howMany.get() < 0 && -howMany.get() > seekable.position()) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, asked.part().orElseThrow());
        }
        Value read = runThroughFileSystem(() -> seekable.readFrom(evaluator.ports().files(), howMany));
        if (wasClosed) {
            port.markOpen(false);
        }
        return asTextWhereAskedFor(read, asked.refinements());
    }

    private Value listNamesIn(FilePort files, String path) {
        return BlockValue.of(files.listFileNames(path).stream()
                .<Value>map(FileValue::of).collect(Lists.snapshot()));
    }

    private Value asTextWhereAskedFor(Value read, Set<String> refinements) {
        if (!(read instanceof BinaryValue bytes)
                || !(refinements.contains("string") || refinements.contains("lines"))) {
            return read;
        }
        Optional<String> text = new FileReading.TextBehindItsMark().decode(bytes.octetsFromHere());
        if (text.isEmpty()) {
            return read;
        }
        return refinements.contains("lines")
                ? BlockValue.ofLines(StringValue.of(text.orElseThrow()).linesDroppingOneTrailingEmptyLine())
                : StringValue.of(text.orElseThrow());
    }

    public Optional<byte[]> readOctetsForCommand(String path, Evaluator evaluator) {
        granted.require(HostService.FILES);
        requireFilePolicy(path, evaluator, Set.of(PolicyAccess.READ));
        return answerUnlessRefusedBySecurity(() -> Optional.of(evaluator.ports().files().readBytes(path)),
                Optional.empty());
    }

    public boolean writeOctetsForCommand(String path, byte[] contents, Evaluator evaluator) {
        granted.require(HostService.FILES);
        requireFilePolicy(path, evaluator, Set.of(PolicyAccess.WRITE));
        return answerUnlessRefusedBySecurity(() -> {
            evaluator.ports().files().write(path, contents);
            evaluator.ports().files().finishWriting(path);
            return true;
        }, false);
    }

    public Optional<FileInformation> describeForCommand(String path, Evaluator evaluator) {
        granted.require(HostService.FILES);
        requireFilePolicy(path, evaluator, Set.of(PolicyAccess.READ));
        return answerUnlessRefusedBySecurity(() -> evaluator.ports().files().describe(path), Optional.empty());
    }

    public NetworkPort networkForCommand(Value address, Evaluator evaluator) {
        granted.require(HostService.NETWORK);
        evaluator.policies().require(PolicyClass.NET, PolicyAccess.EXECUTE, Optional.of(address));
        return evaluator.ports().network();
    }

    public CertificateAuthority certificateAuthorityForCommand(Evaluator evaluator) {
        granted.require(HostService.CERTIFICATES);
        return evaluator.ports().certificateAuthority();
    }

    private <T> T answerUnlessRefusedBySecurity(Supplier<T> operation, T unreachable) {
        try {
            return operation.get();
        } catch (FilePort.Denied denied) {
            if (denied.isSecurityRefusal()) {
                throw denied.raise();
            }
            return unreachable;
        }
    }

    public Value readFile(AnyStringValue file, Evaluator evaluator, PortRequest asked) {
        granted.require(HostService.FILES);
        requireFilePolicy(file.text(), evaluator, Set.of(PolicyAccess.READ));
        return fileSystem.answerOrRaiseNaming(file, () ->
                new FileReading(file.text(), asked).answerThrough(evaluator.ports().files()));
    }

    public Value writeFile(AnyStringValue destination, Value data, Evaluator evaluator, PortRequest asked) {
        granted.require(HostService.FILES);
        String path = destination.text();
        requireFilePolicy(path, evaluator, Set.of(PolicyAccess.WRITE));
        return fileSystem.answerOrRaiseNaming(destination, () -> {
            new FileWriting(path, data, asked).performThrough(evaluator.ports().files());
            evaluator.ports().files().finishWriting(path);
            return destination;
        });
    }

    private boolean isFileOpenToWrite(PortValue port) {
        return port.schemeName().equals("file") && port.isOpen()
                && new SeekableFilePort(port).canWriteThrough();
    }

    private void finishWriting(String path, Evaluator evaluator) {
        runThroughFileSystem(() -> {
            evaluator.ports().files().finishWriting(path);
            return NoneValue.none();
        });
    }

    public Value writeTo(PortValue port, Value data, Evaluator evaluator, PortRequest asked) {
        return switch (port.schemeName()) {
            case "console" -> writeToConsole(port, data, evaluator);
            case "clipboard" -> putOnClipboard(port, data, evaluator);
            case "tcp" -> tcpPort.write(port, data);
            case "udp" -> sendOneDatagramFrom(port, data, evaluator);
            case "checksum" -> sumIntoPort(port, data, asked);
            case "crypt" -> encipherIntoPort(port, data);
            case "file" -> {
                boolean writtenInOneGo = !port.isOpen();
                Value written = new OpenFile(port, evaluator, granted)
                        .write(data, asked.seek(), asked.part(), asked.refinements().contains("append"));
                if (writtenInOneGo) {
                    finishWriting(portPath(port), evaluator);
                }
                yield written;
            }
            default -> throw refuseWithNoActionFor("write");
        };
    }

    private Value writeToConsole(PortValue port, Value data, Evaluator evaluator) {
        granted.require(HostService.CONSOLE);
        evaluator.findOutput().write(Molder.form(data));
        return port;
    }

    private Value putOnClipboard(PortValue port, Value data, Evaluator evaluator) {
        granted.require(HostService.CLIPBOARD);
        String text = switch (data) {
            case AnyStringValue written -> written.text();
            case BinaryValue bytes -> new String(bytes.octetsFromHere(), StandardCharsets.UTF_8);
            default -> throw Raised.of(EvaluationFailure.INVALID_PORT_ARG, data);
        };
        try {
            boolean written = evaluator.ports().clipboard().write(text);
            evaluator.haltIfRunIsOver();
            return written ? port : NoneValue.none();
        } catch (ClipboardPort.Unreachable unreachable) {
            throw Raised.of(EvaluationFailure.WRITE_ERROR,
                    WordValue.of("clipboard"), StringValue.of(unreachable.getMessage()));
        }
    }

    private Value sumIntoPort(PortValue port, Value data, PortRequest asked) {
        if (!(data instanceof BinaryValue || data instanceof AnyStringValue)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, data);
        }
        if (!port.isOpen()) {
            port.markOpen(true);
            checksumPort.startEvenOnAlreadyOpenPort(port, checksumPort.checksumMethod(port));
        }
        RebolSeries written = (RebolSeries) data;
        byte[] whole = written.head().asOctets();
        long from = checksumPort.seekFrom(whole, written.index() - 1,
                readWholeNumberIn(asked.seek()).orElse(0L));
        readWholeNumberIn(asked.part()).ifPresentOrElse(
                wanted -> checksumPort.addPart(port, whole, from, wanted),
                () -> checksumPort.add(port, whole, from));
        return port;
    }

    private Optional<Long> readWholeNumberIn(Optional<Value> asked) {
        return asked.filter(Comparison::isNumeric).map(number -> (long) Comparison.asDouble(number));
    }

    private Value encipherIntoPort(PortValue port, Value data) {
        cryptPort.refuseWhenClosed(port);
        if (!(data instanceof BinaryValue octets)) {
            throw Raised.of(EvaluationFailure.FEATURE_NA, portReference(port));
        }
        cryptPort.write(port, octets.octetsFromHere());
        return port;
    }

    public Value open(PortValue port, Evaluator evaluator, Set<String> refinements) {
        requireServiceForScheme(port.schemeName());
        if (SCHEMES_CHECKED_AGAINST_NET_POLICY.contains(port.schemeName())) {
            requireNetPolicy(port, evaluator);
        }
        if (port.schemeName().equals("tcp")) {
            evaluator.leftOpen().rememberPort(port);
            return tcpPort.open(port, evaluator);
        }
        switch (port.schemeName()) {
            case "udp" -> bindDatagramPort(port, evaluator);
            case "crypt" -> startCipherBehindBlankingKeyInSpec(port);
            case "checksum" -> checksumPort.startEvenOnAlreadyOpenPort(port, checksumPort.checksumMethod(port));
            case "clipboard" -> refuseWhenAlreadyOpen(port, portReference(port));
            case "file" -> refuseWhenAlreadyOpen(port, fileReference(port));
            default -> refuseToReachOutside();
        }
        if (port.isAFile()) {
            openFileBehind(port, evaluator, refinements);
        }
        if (SCHEMES_HOLDING_SOMETHING_OUTSIDE.contains(port.schemeName())) {
            evaluator.leftOpen().rememberPort(port);
        }
        return markOpen(port);
    }

    private void refuseWhenAlreadyOpen(PortValue port, Value named) {
        if (port.isOpen()) {
            throw Raised.of(EvaluationFailure.ALREADY_OPEN, named);
        }
    }

    public void refuseWhenFileIsOpen(PortValue port, EvaluationFailure refusal) {
        if (port.schemeName().equals("file") && port.isOpen()) {
            throw Raised.of(refusal, fileReference(port));
        }
    }

    public void refuseWhenDirectoryIsOpen(PortValue port) {
        if (port.schemeName().equals("dir") && port.isOpen()) {
            throw Raised.of(EvaluationFailure.ALREADY_OPEN, fileReference(port));
        }
    }

    public Value fileReference(PortValue port) {
        if (!(port.readFieldValue("spec") instanceof ObjectValue spec)) {
            return NoneValue.none();
        }
        Value reference = spec.readFieldValue("ref");
        if (reference instanceof UrlValue && spec.readFieldValue("path") instanceof FileValue path) {
            return path;
        }
        return reference;
    }

    private PortValue markOpen(PortValue port) {
        port.findEventQueue();
        if (!port.isOpen()) {
            port.markOpen(true);
        }
        return port;
    }

    private void openFileBehind(PortValue port, Evaluator evaluator, Set<String> refinements) {
        SeekableFilePort seekable = new SeekableFilePort(port);
        String path = seekable.path();
        if (port.schemeName().equals("dir") && refinements.contains("new")) {
            createDirectory(port, evaluator);
            seekable.moveTo(0);
            return;
        }
        if (port.schemeName().equals("dir")) {
            requireFilePolicy(path, evaluator, Set.of(PolicyAccess.READ));
            if (!runThroughFileSystem(() -> LogicValue.of(
                    isSomethingThereFor(path, evaluator.ports().files()))).isTruthy()) {
                throw Raised.of(EvaluationFailure.CANNOT_OPEN,
                        FileValue.of(path), IntegerValue.of(OPEN_FAILED));
            }
            seekable.moveTo(0);
            return;
        }
        OpeningFile asked = new OpeningFile(refinements);
        asked.refuseNewFileNobodyMayWriteTo(path);
        if (path.isEmpty()) {
            throw refuseToOpen(port);
        }
        requireFilePolicy(path, evaluator, asked.listAccessesItAsksFor());
        boolean alreadyThere = runThroughFileSystem(() ->
                LogicValue.of(evaluator.ports().files().exists(path))).isTruthy();
        if (!asked.canWrite()) {
            if (!alreadyThere) {
                throw refuseToOpen(port);
            }
        } else if (!alreadyThere || asked.emptiesWhatIsThere()) {
            makeEmptyFileOrRefuseToOpen(port, path, evaluator);
        }
        seekable.openAt(0, asked.canWrite());
        letGoOfHeldFile(port, evaluator);
        evaluator.policies().rememberOpenFile(port, path, asked.listAccessesItAsksFor());
        try {
            heldFiles.put(port.context(), evaluator.ports().files().holdOpen(path));
        } catch (FilePort.Denied refused) {
            throw refused.raise();
        }
    }

    private void letGoOfHeldFile(PortValue port, Evaluator evaluator) {
        evaluator.policies().forgetOpenFile(port);
        FilePort.Held held = heldFiles.remove(port.context());
        if (held != null) {
            held.close();
        }
    }

    public void createDirectory(PortValue port, Evaluator evaluator) {
        refuseWhenDirectoryIsOpen(port);
        String path = portPath(port);
        requireFilePolicy(path, evaluator, Set.of(PolicyAccess.WRITE));
        FilePort files = evaluator.ports().files();
        try {
            if (files.exists(path)) {
                throw Raised.of(EvaluationFailure.NO_CREATE, fileReference(port));
            }
            files.makeDirectory(path, NOT_ITS_PARENTS);
        } catch (FilePort.Denied refused) {
            if (refused.isRefusedByHost()) {
                throw refused.raise();
            }
            throw Raised.of(EvaluationFailure.NO_CREATE, fileReference(port));
        }
        port.markOpen(true);
    }

    private void makeEmptyFileOrRefuseToOpen(PortValue port, String path, Evaluator evaluator) {
        try {
            evaluator.ports().files().write(path, new byte[0]);
        } catch (FilePort.Denied denied) {
            if (denied.isRefusedByHost()) {
                throw denied.raise();
            }
            throw refuseToOpen(port);
        }
    }

    private Raised refuseToOpen(PortValue port) {
        return Raised.of(EvaluationFailure.CANNOT_OPEN, portReference(port), IntegerValue.of(OPEN_FAILED));
    }

    private boolean isSomethingThereFor(String path, FilePort files) {
        FileReading.Wildcard wildcard = new FileReading.Wildcard(path);
        if (!wildcard.isPresent()) {
            return files.exists(path);
        }
        if (wildcard.isInDirectory()) {
            return false;
        }
        try {
            return !wildcard.listNamesMatchingIn(files).isEmpty();
        } catch (RuntimeException nothingThere) {
            return false;
        }
    }

    private void startCipherBehindBlankingKeyInSpec(PortValue port) {
        if (cryptPort.isWorking(port)) {
            throw Raised.of(EvaluationFailure.ALREADY_OPEN, portReference(port));
        }
        if (!(port.readFieldValue("spec") instanceof ObjectValue spec)) {
            throw Raised.of(EvaluationFailure.INVALID_SPEC, port);
        }
        cryptPort.start(port, spec);
    }

    public void updateBeforeWaking(PortValue port, EventValue event) {
        if (SCHEMES_UPDATED_BEFORE_WAKING.contains(port.schemeName())) {
            update(port);
        }
        if (TcpPort.isTcp(port)) {
            tcpPort.changeDataFor(port, event);
        }
    }

    public Value update(PortValue port) {
        if (port.schemeName().equals("checksum")) {
            return checksumPort.digestSoFarLeftInDataFieldAsWell(port) instanceof NoneValue none ? none : port;
        }
        if (port.schemeName().equals("crypt")) {
            cryptPort.refuseWhenClosed(port);
            cryptPort.update(port);
            return port;
        }
        if (!UPDATABLE_SCHEMES.contains(port.schemeName())) {
            throw refuseWithNoActionFor("update");
        }
        return NoneValue.none();
    }

    public Value isOpen(PortValue port) {
        if (port.schemeName().equals("crypt")) {
            cryptPort.refuseWhenClosed(port);
        }
        if (port.schemeName().equals("tcp")) {
            return LogicValue.of(tcpPort.isConnectedOrListening(port));
        }
        return LogicValue.of(port.isOpen());
    }

    public TcpPort tcpPort() {
        return tcpPort;
    }

    public Value close(PortValue port, Evaluator evaluator) {
        evaluator.leftOpen().forgetPort(port);
        if (port.schemeName().equals("crypt")) {
            cryptPort.refuseWhenClosed(port);
            cryptPort.stop(port);
        }
        if (port.schemeName().equals("tcp")) {
            return tcpPort.close(port);
        }
        if (port.schemeName().equals("udp") && port.isOpen()) {
            findDatagramsBehind(port).close();
        }
        boolean wasWrittenThrough = isFileOpenToWrite(port);
        port.markOpen(false);
        letGoOfHeldFile(port, evaluator);
        if (wasWrittenThrough) {
            finishWriting(portPath(port), evaluator);
        }
        if (port.schemeName().equals("checksum")) {
            checksumPort.stop(port);
        }
        return port;
    }

    private void bindDatagramPort(PortValue port, Evaluator evaluator) {
        int number = findHostToSendTo(port).isEmpty()
                ? portNumber(port)
                : WHATEVER_NUMBER_MACHINE_HAS_FREE;
        runThroughNetwork(() -> {
            NetworkPort.Datagrams bound = evaluator.ports().network().bindTo(number);
            port.setField("state", JavaObjectValue.of(bound));
            return port;
        });
    }

    private String findHostToSendTo(PortValue port) {
        if (port.readFieldValue("spec") instanceof ObjectValue(Context context)
                && context.holds("host")
                && context.ownSlotFor("host").value() instanceof AnyStringValue host) {
            return host.text();
        }
        return "";
    }

    public IntegerValue datagramLocalPort(PortValue port) {
        return IntegerValue.of(findDatagramsBehind(port).localPort());
    }

    private NetworkPort.Datagrams findDatagramsBehind(PortValue port) {
        if (port.readFieldValue("state") instanceof JavaObjectValue carried
                && carried.held().orElse(null) instanceof NetworkPort.Datagrams bound) {
            return bound;
        }
        throw Raised.of(EvaluationFailure.NOT_OPEN, port);
    }

    private void addToPortsData(PortValue port, BinaryValue arrived) {
        if (!(port.readFieldValue("data") instanceof BinaryValue held)) {
            port.setField("data", arrived);
            return;
        }
        for (int at = arrived.index(); at <= arrived.storageLength(); at++) {
            held.storage().append(arrived.storage().at(at));
        }
    }

    private Value readOneDatagramInto(PortValue port, Evaluator evaluator) {
        granted.require(HostService.NETWORK);
        NetworkPort.Datagrams bound = findDatagramsBehind(port);
        return runThroughNetwork(() -> {
            BinaryValue arrived = BinaryValue.ofBytes(bound.receive());
            addToPortsData(port, arrived);
            queueWhatHappenedTo(port, "read", evaluator);
            return port;
        });
    }

    private Value sendOneDatagramFrom(PortValue port, Value data, Evaluator evaluator) {
        granted.require(HostService.NETWORK);
        byte[] bytes = switch (data) {
            case AnyStringValue written -> written.text().getBytes(StandardCharsets.UTF_8);
            case BinaryValue carried -> carried.octetsFromHere();
            default -> throw Raised.of(EvaluationFailure.INVALID_PORT_ARG, data);
        };
        NetworkPort.Datagrams bound = findDatagramsBehind(port);
        requireNetPolicy(port, evaluator);
        return runThroughNetwork(() -> {
            bound.sendTo(findHostToSendTo(port), portNumber(port), bytes);
            port.setField("data", NoneValue.none());
            queueWhatHappenedTo(port, "wrote", evaluator);
            return port;
        });
    }

    private int portNumber(PortValue port) {
        if (port.readFieldValue("spec") instanceof ObjectValue(Context context)
                && context.holds("port")
                && context.ownSlotFor("port").value() instanceof IntegerValue(long magnitude)) {
            return (int) magnitude;
        }
        return NetworkPort.findWellKnownPortFor(port.schemeName()).orElse(0);
    }

    private Value runThroughNetwork(Supplier<Value> operation) {
        try {
            return operation.get();
        } catch (NetworkPort.Refused refused) {
            throw new Raised(ErrorValue.of(ErrorCategory.ACCESS,
                    refused.errorId(), refused.getMessage(),
                    StringValue.of(refused.subject()),
                    IntegerValue.of(OPEN_FAILED)));
        }
    }

    private String readHostNamedBy(PortValue port) {
        if (port.readFieldValue("spec") instanceof ObjectValue(Context context)) {
            if (context.holds("host") && context.ownSlotFor("host").value() instanceof AnyStringValue host) {
                return host.text();
            }
            if (context.holds("ref") && context.ownSlotFor("ref").value() instanceof AnyStringValue reference) {
                String written = reference.text();
                int afterScheme = written.indexOf("://");
                return afterScheme < 0 ? written : written.substring(afterScheme + 3);
            }
        }
        return "";
    }
}
