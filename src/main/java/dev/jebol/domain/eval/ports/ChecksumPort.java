package dev.jebol.domain.eval.ports;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.host.DigestPort;
import dev.jebol.domain.value.*;

import java.util.Optional;

final class ChecksumPort {

    static final String HANDLE_TYPE = "checksum";

    private final Encodings encodings;

    ChecksumPort(Encodings encodings) {
        this.encodings = encodings;
    }

    void startEvenOnAlreadyOpenPort(PortValue port, String method) {
        port.setField("extra", HandleValue.wrapContext(HANDLE_TYPE,
                System.identityHashCode(port.context()),
                JavaObjectValue.of(startSum(method))));
    }

    private DigestPort.RunningDigest startSum(String method) {
        if (!encodings.canDigest(method)) {
            throw Raised.of(EvaluationFailure.INVALID_SPEC, WordValue.of(method));
        }
        return encodings.startRunningDigest(method);
    }

    private Optional<DigestPort.RunningDigest> findSumInProgress(PortValue port) {
        if (port.isOpen()
                && port.readFieldValue("extra") instanceof HandleValue held
                && HANDLE_TYPE.equals(held.typeName())
                && held.payload() instanceof JavaObjectValue wrapped) {
            return wrapped.held()
                    .filter(DigestPort.RunningDigest.class::isInstance)
                    .map(DigestPort.RunningDigest.class::cast);
        }
        return Optional.empty();
    }

    void stop(PortValue port) {
        port.setField("extra", NoneValue.none());
        port.setField("data", NoneValue.none());
    }

    long seekFrom(byte[] whole, int startsAt, long seekBy) {
        return Math.clamp(startsAt + seekBy, 0L, whole.length);
    }

    void add(PortValue port, byte[] whole, long from) {
        addWindow(port, whole, from, whole.length - from);
    }

    void addPart(PortValue port, byte[] whole, long from, long wanted) {
        long length = measureWindowCountingBackwardsWhenNegative(
                wanted, from, whole.length - from);
        addWindow(port, whole, wanted < 0 ? Math.max(0, from + wanted) : from, length);
    }

    private void addWindow(PortValue port, byte[] whole, long from, long length) {
        if (length > 0) {
            findSumInProgress(port).ifPresent(sum -> sum.add(
                    whole, (int) from, (int) Math.min(length, whole.length - from)));
        }
    }

    private long measureWindowCountingBackwardsWhenNegative(
            long wanted, long from, long remaining) {
        if (wanted >= 0) {
            return Math.min(wanted, remaining);
        }
        long backwards = -wanted;
        long overshoot = from - backwards;
        return overshoot < 0 ? backwards + overshoot : backwards;
    }

    Value digestSoFarLeftInDataFieldAsWell(PortValue port) {
        return findSumInProgress(port)
                .<Value>map(sum -> writeIntoBinaryInDataField(port, sum.soFar()))
                .orElseGet(NoneValue::none);
    }

    private BinaryValue writeIntoBinaryInDataField(PortValue port, byte[] digest) {
        if (port.readFieldValue("data") instanceof BinaryValue held) {
            held.storage().overwriteThoughProtected(held.index(), digest);
            return held;
        }
        BinaryValue made = BinaryValue.ofBytes(digest);
        port.setField("data", made);
        return made;
    }

    String checksumMethod(PortValue port) {
        if (!(port.readFieldValue("spec") instanceof ObjectValue(Context context))
                || !context.holds("method")
                || !(context.ownSlotFor("method").value() instanceof AnyWordValue method)) {
            throw Raised.of(EvaluationFailure.INVALID_SPEC, port.readFieldValue("spec"));
        }
        return method.canonical();
    }
}
