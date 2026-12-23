package org.jebol.application;

import org.jebol.domain.eval.CompressionMethod;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.HaltRequested;
import org.jebol.domain.eval.Postbox;
import org.jebol.domain.eval.Stopped;
import org.jebol.domain.eval.ports.Ports;
import org.jebol.domain.host.CertificateMistrust;
import org.jebol.domain.host.FileInformation;
import org.jebol.domain.host.FilePort;
import org.jebol.domain.host.ImagePort;
import org.jebol.domain.host.NetworkPort;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.ErrorCategory;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.HandleValue;
import org.jebol.domain.value.JavaObjectValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

final class SingleCommand implements Command {

    private final Extension extension;

    private final List<Value> arguments;

    private final Set<String> refinements;

    private final Evaluator evaluator;

    private final Context context;

    private final AtomicInteger handlesMade;

    private final Ports ports;

    private Optional<RuntimeException> escaped = Optional.empty();

    SingleCommand(Extension extension, List<Value> arguments, Set<String> refinements,
                  Evaluator evaluator, Context context, AtomicInteger handlesMade, Ports ports) {
        this.extension = extension;
        this.arguments = List.copyOf(arguments);
        this.refinements = Set.copyOf(refinements);
        this.evaluator = evaluator;
        this.context = context;
        this.handlesMade = handlesMade;
        this.ports = ports;
    }

    @Override
    public List<Value> arguments() {
        return arguments;
    }

    @Override
    public Set<String> refinements() {
        return refinements;
    }

    @Override
    public Value evaluate(AnyBlockValue block) {
        try {
            return evaluator.evaluateOrRaise(block, context);
        } catch (RuntimeException scriptException) {
            escaped = Optional.of(scriptException);
            throw scriptException;
        }
    }

    boolean escapesFromScript(RuntimeException failed) {
        return escaped.filter(failed::equals).isPresent();
    }

    @Override
    public HandleValue makeHandle(String type, Object held) {
        if (findDeclaredType(type).isEmpty()) {
            throw new IllegalArgumentException(extension.name() + " declares no handle type called " + type);
        }
        evaluator.leftOpen().rememberIfCloseable(held);
        return HandleValue.wrapContext(type, handlesMade.incrementAndGet(), JavaObjectValue.of(held));
    }

    @Override
    public <T> T unwrap(Value handle, Class<T> type) {
        if (handle instanceof HandleValue ours
                && findDeclaredType(ours.typeName()).isPresent()
                && ours.payload() instanceof JavaObjectValue carried
                && carried.held().filter(type::isInstance).isPresent()) {
            return type.cast(carried.held().get());
        }
        throw Raised.of(EvaluationFailure.INVALID_HANDLE, handle);
    }

    @Override
    public Optional<String> handleKind(Value value) {
        return value instanceof HandleValue handle ? Optional.of(handle.typeName()) : Optional.empty();
    }

    @Override
    public CommandFiles files() {
        return new CommandFiles() {
            @Override
            public Optional<byte[]> read(String path) {
                return ports.readOctetsForCommand(path, evaluator);
            }

            @Override
            public boolean write(String path, byte[] contents) {
                return ports.writeOctetsForCommand(path, contents, evaluator);
            }

            @Override
            public Optional<FileInformation> describe(String path) {
                return ports.describeForCommand(path, evaluator);
            }

            @Override
            public String hostPath(String path) {
                return evaluator.ports().files().hostPath(path);
            }

            @Override
            public String locationFor(String path) {
                return evaluator.ports().files().locationFor(path);
            }
        };
    }

    @Override
    public CommandNetwork network(Value address) {
        NetworkPort network = ports.networkForCommand(address, evaluator);
        return new CommandNetwork() {
            @Override
            public NetworkPort port() {
                return network;
            }

            @Override
            public Optional<CertificateMistrust> judge(String hostName, List<byte[]> chain) {
                return ports.certificateAuthorityForCommand(evaluator).findMistrust(hostName, chain);
            }
        };
    }

    @Override
    public void waitUntil(BooleanSupplier finished) {
        try {
            evaluator.waitUntil(finished);
        } catch (Stopped | HaltRequested stopping) {
            escaped = Optional.of(stopping);
            throw stopping;
        }
    }

    @Override
    public void wake() {
        evaluator.ports().pause().wake();
    }

    private Optional<HandleType> findDeclaredType(String kind) {
        return extension.handleTypes().stream().filter(declared -> declared.name().equals(kind)).findFirst();
    }

    @Override
    public Raised failure(ErrorCategory category, String id, Value... about) {
        return new Raised(switch (about.length) {
            case 0 -> ErrorValue.of(category, id, id);
            case 1 -> ErrorValue.of(category, id, id, about[0]);
            case 2 -> ErrorValue.of(category, id, id, about[0], about[1]);
            default -> ErrorValue.of(category, id, id, about[0], about[1], about[2]);
        });
    }

    @Override
    public Postbox postbox() {
        return evaluator.postbox();
    }

    @Override
    public String canonicalSpellingFor(AnyWordValue word) {
        return evaluator.symbols().canonicalSpellingFor(word.spelling());
    }

    @Override
    public void writeLine(String text) {
        evaluator.findOutput().writeLine(text);
    }

    @Override
    public Optional<byte[]> readFile(String path) {
        try {
            return Optional.of(evaluator.ports().files().readBytes(path));
        } catch (FilePort.Denied unreadable) {
            return Optional.empty();
        }
    }

    @Override
    public ImagePort imageCodec() {
        return evaluator.ports().images();
    }

    @Override
    public void registerCompression(String name, CompressionMethod method) {
        if (!evaluator.compressionMethods().isKnown(name)
                && evaluator.systemContext().readValueAt("system", "catalog", "compressions")
                instanceof AnyBlockValue catalogued) {
            catalogued.storage().appendBeneathAnyProtection(WordValue.of(name));
        }
        evaluator.compressionMethods().register(name, method);
    }

    @Override
    public void restoreBuiltInCompression(String name) {
        evaluator.compressionMethods().restoreBuiltIn(name);
    }

    @Override
    public Value readSystemField(String field, String... deeper) {
        String[] fields = new String[deeper.length + 1];
        fields[0] = field;
        System.arraycopy(deeper, 0, fields, 1, deeper.length);
        return evaluator.systemContext().readValueAt("system", fields);
    }
}
