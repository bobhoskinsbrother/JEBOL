package org.jebol.domain.eval;

import org.jebol.domain.cipher.CarriedCiphers;
import org.jebol.domain.eval.crypto.EllipticCurveKey;
import org.jebol.domain.eval.natives.CipherNative;
import org.jebol.domain.eval.ports.Ports;
import org.jebol.domain.host.MachinePort;
import org.jebol.domain.value.*;

import java.util.ArrayList;
import java.util.List;

public final class SystemObject {

    private static final int CODEC_HANDLE_IDENTITY = 1000;

    private static final List<String> HANDLE_TYPES_IN_CORE = List.of(CipherNative.DHM_HANDLE_TYPE,
            CipherNative.RSA_HANDLE_TYPE, CipherNative.ECDH_HANDLE_TYPE, "crypt", "port-state!");

    private final LibContext lib;
    private final Context internals;
    private final Context runState = Context.root();
    private final BootDeclarations declarations;
    private final Ports ports;
    private final Encodings encodings;
    private final MapValue registeredStructLayouts;

    public SystemObject(LibContext lib, BootDeclarations declarations, Ports ports, Encodings encodings,
            MapValue registeredStructLayouts, MachinePort machine) {
        this.lib = lib;
        this.internals = Context.makeChildOf(lib.context());
        this.declarations = declarations;
        this.ports = ports;
        this.encodings = encodings;
        this.registeredStructLayouts = registeredStructLayouts;
        lib.context().register("system", makeSystem(machine));
    }

    public Context lib() {
        return lib.context();
    }

    public Context internals() {
        return internals;
    }

    public void forgetStartupState() {
        runState.register("last-error", NoneValue.none());
        runState.register("last-result", NoneValue.none());
    }

    private ObjectValue makeSystem(MachinePort machine) {
        Context system = Context.root();
        system.register("catalog", makeCatalog());
        system.register("options", makeOptions(machine));
        system.register("state", makeState());
        system.register("version", lib.version().numbered());
        system.register("platform", WordValue.of(machine.operatingSystem()));
        system.register("product", WordValue.of(RebolVersion.product()));
        system.register("build", RebolVersion.build());
        system.register("license", NoneValue.none());
        system.register("modules", makeModules());
        system.register("codecs", makeCodecs());
        system.register("contexts", makeContexts());
        return new ObjectValue(system);
    }

    private Value makeContexts() {
        Context contexts = Context.root();
        contexts.register("lib", new ObjectValue(lib.context()));
        contexts.register("sys", new ObjectValue(internals));
        contexts.register("root", NoneValue.none());
        return new ObjectValue(contexts);
    }

    private Value makeCodecs() {
        Context codecs = Context.root();
        List<String> registered = Codecs.registered();
        for (int at = 0; at < registered.size(); at++) {
            String codec = registered.get(at);
            codecs.register(codec, HandleValue.wrapFunction("codec", CODEC_HANDLE_IDENTITY + at, WordValue.of(codec)));
        }
        return new ObjectValue(codecs);
    }

    private Value makeModules() {
        Context modules = Context.root();
        modules.register("help", NoneValue.none());
        return new ObjectValue(modules);
    }

    private Value makeState() {
        Context policies = Context.root();
        for (String policy : new String[]{"file", "net", "eval", "memory", "secure", "protect", "debug", "envr", "call", "browse", "extension"}) {
            policies.register(policy, TupleValue.of(0, 0, 0));
        }
        runState.register("policies", new ObjectValue(policies));
        for (String field : new String[]{"note", "confirm-policy", "control?", "shift?", "alt?", "quit?"}) {
            runState.register(field, NoneValue.none());
        }
        runState.register("wait-list", BlockValue.of(List.of()));
        runState.register("last-error", NoneValue.none());
        runState.register("last-result", NoneValue.none());
        return new ObjectValue(runState);
    }

    private Value makeOptions(MachinePort machine) {
        Context options = Context.root();
        String[] fields = {"boot", "path", "home", "data", "modules", "flags", "script", "args", "do-arg",
                "import", "debug", "secure", "version", "boot-level", "domain-name", "module-paths", "result-types"};
        for (String field : fields) {
            options.register(field, NoneValue.none());
        }
        options.register("flags", BlockValue.of(List.of(LogicValue.yes())));
        LocalFileConvention convention = LocalFileConvention.forSeparator(machine.fileSeparator());
        String home = asDirectory(asRebolPath(convention, machine.homeDirectory()));
        options.register("home", FileValue.of(home));
        options.register("boot", NoneValue.none());
        options.register("path", FileValue.of(asDirectory(asRebolPath(convention, machine.currentDirectory()))));
        options.register("data", FileValue.of(home + ".jebol/"));
        return new ObjectValue(options);
    }

    private String asRebolPath(LocalFileConvention convention, String hostPath) {
        return convention.readLocalPath(hostPath).orElse(hostPath);
    }

    private String asDirectory(String path) {
        return path.endsWith("/") ? path : path + "/";
    }

    private Value makeErrors() {
        Context errors = Context.root();
        List<Value> catalogued = declarations.errorCatalogueRows();
        for (int at = 0; at + 1 < catalogued.size(); at += 2) {
            if (!(catalogued.get(at) instanceof SetWordValue category) || !(catalogued.get(at + 1) instanceof AnyBlockValue body)) {
                continue;
            }
            Context inside = Context.root();
            List<Value> fields = body.remaining();
            for (int pair = 0; pair + 1 < fields.size(); pair += 2) {
                if (fields.get(pair) instanceof SetWordValue name) {
                    inside.register(name.spelling(), fields.get(pair + 1));
                }
            }
            errors.register(category.spelling(), new ObjectValue(inside));
        }
        return new ObjectValue(errors);
    }

    private Value makeCatalog() {
        Context catalog = Context.root();
        catalog.register("datatypes", BlockValue.of(List.copyOf(Catalogue.DATATYPES.entries())));
        catalog.register("structs", registeredStructLayouts);
        catalog.register("actions", lib.actionsInOrder());
        catalog.register("natives", lib.nativesInOrder());
        catalog.register("ciphers", BlockValue.of(ports.cryptPort().catalogue()));
        catalog.register("filters", BlockValue.of(OptionalNativesFound.listAddedToCatalogue("filters").stream().<Value>map(WordValue::of).collect(Lists.snapshot())));
        catalog.register("elliptic-curves", BlockValue.of(EllipticCurveKey.carriedCurveNames().stream().<Value>map(WordValue::of).collect(Lists.snapshot())));
        catalog.register("handles", listHandleTypes());
        catalog.register("checksums", BlockValue.of(encodings.listChecksumMethods().stream().<Value>map(WordValue::of).collect(Lists.snapshot())));
        catalog.register("compressions", BlockValue.of(new CompressionMethods().catalogue().stream().<Value>map(WordValue::of).collect(Lists.snapshot())));
        catalog.register("file-types", BlockValue.of(List.of()));
        catalog.register("errors", makeErrors());
        return new ObjectValue(catalog);
    }

    private Value listHandleTypes() {
        List<Value> types = new ArrayList<>();
        CarriedCiphers.rc4().ifPresent(carried -> types.add(WordValue.of(CipherNative.RC4_HANDLE_TYPE)));
        for (String type : HANDLE_TYPES_IN_CORE) {
            types.add(WordValue.of(type));
        }
        return BlockValue.of(types);
    }
}
