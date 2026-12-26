package dev.jebol.domain.eval.security;

import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.TupleValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class SecurityPolicies {

    private static final TupleValue ALLOWS_ALL = TupleValue.of(0, 0, 0);

    private static final String ENDS_PART_OF_URL = "/:?#";

    private final Value policies;

    private final boolean fileNamesFoldCase;

    public SecurityPolicies(Value policies) {
        this(policies, false);
    }

    public SecurityPolicies(Value policies, boolean fileNamesFoldCase) {
        this.policies = policies;
        this.fileNamesFoldCase = fileNamesFoldCase;
    }

    static SecurityPolicies allowEverything() {
        Context fields = Context.root();
        for (PolicyClass kind : PolicyClass.values()) {
            fields.register(kind.word(), ALLOWS_ALL);
        }
        return new SecurityPolicies(new ObjectValue(fields));
    }

    static SecurityPolicies copyFrom(Value wanted, boolean fileNamesFoldCase) {
        return new SecurityPolicies(new SecurityPolicies(wanted, fileNamesFoldCase).copyAsObject(), fileNamesFoldCase);
    }

    Value copyAsObject() {
        Context fields = Context.root();
        for (PolicyClass kind : PolicyClass.values()) {
            fields.register(kind.word(), copyPolicy(findFieldFor(kind)));
        }
        return new ObjectValue(fields);
    }

    private Value copyPolicy(Value held) {
        if (held instanceof TupleValue tuple) {
            return tuple;
        }
        if (!(held instanceof AnyBlockValue entries)) {
            throw refuseAsMalformed(held);
        }
        List<Value> copied = new ArrayList<>();
        for (Value entry : entries.remaining()) {
            copied.add(switch (entry) {
                case FileValue file -> FileValue.of(file.text());
                case UrlValue url -> UrlValue.of(url.text());
                case WordValue word -> word;
                case TupleValue tuple -> tuple;
                default -> throw refuseAsMalformed(entry);
            });
        }
        return BlockValue.of(copied);
    }

    SecurityPolicies remember(PolicyClass kind, PolicyAccess access, Optional<Value> subject) {
        if (kind == PolicyClass.FILE && subject.orElse(null) instanceof FileValue file) {
            TupleValue covering = findTupleFor(kind, subject);
            int[] levels = {covering.readOctetAt(1), covering.readOctetAt(2), covering.readOctetAt(3)};
            levels[access.ordinal()] = PolicyLevel.ALLOW.ordinal();
            return withEntry(kind, file, TupleValue.of(levels));
        }
        if (kind == PolicyClass.NET && subject.orElse(null) instanceof UrlValue url) {
            return withEntry(kind, url, ALLOWS_ALL);
        }
        return this;
    }

    private SecurityPolicies withEntry(PolicyClass kind, AnyStringValue name, TupleValue levels) {
        Value held = findFieldFor(kind);
        List<Value> entries = held instanceof AnyBlockValue block
                ? new ArrayList<>(block.remaining())
                : new ArrayList<>(List.of(WordValue.of(kind.word()), held));
        int place = 0;
        while (place < entries.size() && comesBefore(entries.get(place), name)) {
            place += 2;
        }
        entries.addAll(place, List.of(name, levels));
        SecurityPolicies remembering = copyFrom(policies, fileNamesFoldCase);
        ((ObjectValue) remembering.policies).context().ownSlotFor(kind.word()).setValue(BlockValue.of(entries));
        return remembering;
    }

    private boolean comesBefore(Value held, AnyStringValue name) {
        return !(held instanceof AnyStringValue other) || other.text().length() > name.text().length();
    }

    boolean allowsEvery(PolicyClass kind, PolicyAccess access) {
        return findFieldFor(kind) instanceof TupleValue
                && findLevelFor(kind, access, Optional.empty()) == PolicyLevel.ALLOW;
    }

    public PolicyLevel findLevelFor(PolicyClass kind, PolicyAccess access, Optional<Value> subject) {
        int written = findTupleFor(kind, subject).readOctetAt(access.ordinal() + 1);
        PolicyLevel[] levels = PolicyLevel.values();
        return written < levels.length ? levels[written] : PolicyLevel.ALLOW;
    }

    private TupleValue findTupleFor(PolicyClass kind, Optional<Value> subject) {
        Value held = findFieldFor(kind);
        if (held instanceof TupleValue tuple) {
            return tuple;
        }
        if (!(held instanceof AnyBlockValue entries)) {
            throw refuseAsMalformed(held);
        }
        return findTupleAmong(entries.remaining(), kind, subject);
    }

    private Value findFieldFor(PolicyClass kind) {
        if (policies instanceof ObjectValue(Context fields) && fields.hasItsOwnSlotFor(kind.word())) {
            return fields.ownSlotFor(kind.word()).value();
        }
        throw refuseAsMalformed(WordValue.of(kind.word()));
    }

    private TupleValue findTupleAmong(List<Value> entries, PolicyClass kind, Optional<Value> subject) {
        Optional<TupleValue> fallback = Optional.empty();
        for (int at = 0; at < entries.size(); at += 2) {
            Value key = entries.get(at);
            if (at + 1 >= entries.size() || !(entries.get(at + 1) instanceof TupleValue flags)) {
                throw refuseAsMalformed(key);
            }
            if (key instanceof WordValue) {
                fallback = Optional.of(flags);
            } else if (isAName(key) && subject.isPresent()) {
                if (covers(key, subject.get())) {
                    return flags;
                }
            } else {
                throw refuseAsMalformed(key);
            }
        }
        return fallback.orElseThrow(() -> Raised.of(EvaluationFailure.SECURITY,
                subject.orElseGet(() -> WordValue.of(kind.word()))));
    }

    private boolean isAName(Value key) {
        return key instanceof AnyStringValue || key instanceof BinaryValue;
    }

    private boolean covers(Value name, Value subject) {
        boolean foldCase = !(name instanceof FileValue) || fileNamesFoldCase;
        int[] named = textFrom(name).codePoints().toArray();
        int[] asked = textFrom(subject).codePoints().toArray();
        if (named.length > asked.length) {
            return false;
        }
        for (int at = 0; at < named.length; at++) {
            if (!isSameCharacter(named[at], asked[at], foldCase)) {
                return false;
            }
        }
        return named.length == 0 || named.length == asked.length || named[named.length - 1] == '/'
                || endsPart(name, asked[named.length]);
    }

    private boolean endsPart(Value name, int next) {
        return switch (name) {
            case FileValue file -> next == '/';
            case UrlValue url -> ENDS_PART_OF_URL.indexOf(next) >= 0;
            default -> true;
        };
    }

    private boolean isSameCharacter(int named, int asked, boolean foldCase) {
        return foldCase
                ? Character.toLowerCase(named) == Character.toLowerCase(asked)
                : named == asked;
    }

    private String textFrom(Value value) {
        return switch (value) {
            case AnyStringValue text -> text.text();
            case BinaryValue bytes -> new String(bytes.octetsFromHere(), StandardCharsets.UTF_8);
            case AnyWordValue word -> word.spelling();
            default -> Molder.form(value);
        };
    }

    private Raised refuseAsMalformed(Value naming) {
        return Raised.of(EvaluationFailure.SECURITY_ERROR, naming);
    }
}
