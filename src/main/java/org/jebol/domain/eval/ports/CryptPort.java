package org.jebol.domain.eval.ports;

import org.jebol.domain.cipher.CarriedCipher;
import org.jebol.domain.cipher.CarriedCiphers;
import org.jebol.domain.cipher.CipherWork;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.HandleValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.JavaObjectValue;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.function.IntConsumer;

public final class CryptPort {

    static final String HANDLE_TYPE = "crypt";

    public List<Value> catalogue() {
        return CarriedCiphers.names().stream().<Value>map(WordValue::of).collect(Lists.snapshot());
    }

    public void start(PortValue port, ObjectValue spec) {
        CipherWork work = new CipherWork();
        CipherAtWork atWork = CarriedCiphers.named(readWordIn(spec, "algorithm"))
                .map(cipher -> new CipherAtWork(work, cipher))
                .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_SPEC, spec));
        takeFromSpec(spec, "init-vector", setVector(atWork, spec.readFieldValue("init-vector")));
        takeFromSpec(spec, "key", setKey(atWork, spec.readFieldValue("key")));
        work.setDeciphering(readWordIn(spec, "direction").equals("decrypt"));
        port.setField("state", HandleValue.wrapContext(HANDLE_TYPE,
                System.identityHashCode(port.context()),
                JavaObjectValue.of(atWork)));
    }

    public void stop(PortValue port) {
        port.setField("state", NoneValue.none());
    }

    public boolean isWorking(PortValue port) {
        return findCipherBehind(port).isPresent();
    }

    public void refuseWhenClosed(PortValue port) {
        if (!isWorking(port)) {
            throw Raised.of(EvaluationFailure.NOT_OPEN,
                    port.readFieldValue("spec") instanceof ObjectValue spec
                            ? spec.readFieldValue("ref")
                            : NoneValue.none());
        }
    }

    public Value modify(PortValue port, String field, Value given) {
        return findCipherBehind(port)
                .filter(atWork -> change(atWork, field, given))
                .<Value>map(atWork -> port)
                .orElseGet(() -> LogicValue.of(false));
    }

    public void write(PortValue port, byte[] octets) {
        findCipherBehind(port).ifPresent(atWork -> atWork.write(octets));
    }

    public void update(PortValue port) {
        findCipherBehind(port).ifPresent(CipherAtWork::update);
    }

    public Value read(PortValue port) {
        return findCipherBehind(port)
                .flatMap(CipherAtWork::read)
                .<Value>map(BinaryValue::ofBytes)
                .orElseGet(NoneValue::none);
    }

    private boolean change(CipherAtWork atWork, String field, Value given) {
        return switch (field) {
            case "algorithm" -> setAlgorithm(atWork, given);
            case "direction" -> setDirection(atWork, given);
            case "key" -> setKey(atWork, given);
            case "iv", "init-vector" -> setVector(atWork, given);
            case "tag-length" -> setCount(given, atWork.work()::setTagOctets);
            case "aad-length" -> setCount(given, atWork.work()::setHeaderOctets);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, WordValue.of(field));
        };
    }

    private boolean setAlgorithm(CipherAtWork atWork, Value given) {
        if (!(given instanceof AnyWordValue asked)) {
            return false;
        }
        atWork.startAgainAtNextWrite();
        Optional<CarriedCipher> wanted = CarriedCiphers.named(asked.canonical());
        wanted.ifPresent(atWork::changeTo);
        return wanted.isPresent();
    }

    private boolean setDirection(CipherAtWork atWork, Value given) {
        if (!(given instanceof AnyWordValue asked)) {
            return false;
        }
        atWork.startAgainAtNextWrite();
        boolean deciphering = asked.canonical().equals("decrypt");
        if (!deciphering && !asked.canonical().equals("encrypt")) {
            return false;
        }
        atWork.work().setDeciphering(deciphering);
        return true;
    }

    private boolean setKey(CipherAtWork atWork, Value given) {
        atWork.startAgainAtNextWrite();
        byte[] octets = switch (given) {
            case BinaryValue binary -> binary.octetsFromHere();
            case StringValue text -> text.text().getBytes(StandardCharsets.UTF_8);
            default -> new byte[0];
        };
        if (octets.length == 0 && !(given instanceof NoneValue)) {
            return false;
        }
        atWork.work().setKey(octets);
        return true;
    }

    private boolean setVector(CipherAtWork atWork, Value given) {
        atWork.startAgainAtNextWrite();
        if (given instanceof NoneValue) {
            atWork.work().setVector(new byte[0]);
            return true;
        }
        if (!(given instanceof BinaryValue binary)) {
            return false;
        }
        byte[] octets = binary.octetsFromHere();
        if (octets.length > 0) {
            atWork.work().setVector(octets);
        }
        return true;
    }

    private boolean setCount(Value given, IntConsumer into) {
        if (!(given instanceof IntegerValue(long magnitude))) {
            return false;
        }
        into.accept((int) magnitude);
        return true;
    }

    private void takeFromSpec(ObjectValue spec, String field, boolean accepted) {
        if (!accepted) {
            throw Raised.of(EvaluationFailure.INVALID_SPEC, spec);
        }
        spec.context().register(field, NoneValue.none());
    }

    private String readWordIn(ObjectValue spec, String field) {
        return spec.readFieldValue(field) instanceof AnyWordValue word ? word.canonical() : "";
    }

    private Optional<CipherAtWork> findCipherBehind(PortValue port) {
        return port.readFieldValue("state") instanceof HandleValue held
                && HANDLE_TYPE.equals(held.typeName())
                && held.payload() instanceof JavaObjectValue wrapped
                && wrapped.held().orElse(null) instanceof CipherAtWork atWork
                ? Optional.of(atWork)
                : Optional.empty();
    }
}
