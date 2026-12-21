package org.jebol.domain.eval.ports;

import org.jebol.domain.cipher.Aes;
import org.jebol.domain.cipher.Aria;
import org.jebol.domain.cipher.BlockModes;
import org.jebol.domain.cipher.Camellia;
import org.jebol.domain.cipher.ChaCha20;
import org.jebol.domain.cipher.Des;
import org.jebol.domain.cipher.JoinedOctets;
import org.jebol.domain.cipher.CounterWithCbcMac;
import org.jebol.domain.cipher.ChaChaWithPoly1305;
import org.jebol.domain.cipher.CounterWithGalois;
import org.jebol.domain.cipher.OneBlock;
import org.jebol.domain.value.*;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

public final class CryptPort {

    private final JoinedOctets joined = new JoinedOctets();

    static final String HANDLE_TYPE = "crypt";

    private record Cipherworks(int keyOctets, int blockOctets, Mode mode, Family family) {
    }

    private enum Family { AES, CAMELLIA, ARIA, DES, TRIPLE_DES, CHACHA }

    private enum Mode {
        CODEBOOK, CHAINED, COUNTER_WITH_GALOIS, COUNTER_WITH_CBC_MAC,
        CHACHA_WITH_POLY1305, STREAM
    }

    private boolean gathersEverythingAndAnswersTagBesideIt(Mode mode) {
        return mode == Mode.COUNTER_WITH_GALOIS
                || mode == Mode.COUNTER_WITH_CBC_MAC
                || mode == Mode.CHACHA_WITH_POLY1305;
    }

    private static final Map<String, Cipherworks> SERVED = listServedCiphers();

    private static Map<String, Cipherworks> listServedCiphers() {
        Map<String, Cipherworks> served = new HashMap<>();
        for (Family family : List.of(Family.AES, Family.CAMELLIA, Family.ARIA)) {
            for (int bits : List.of(128, 192, 256)) {
                String named = family.name().toLowerCase(Locale.ROOT) + "-" + bits + "-";
                served.put(named + "ecb", new Cipherworks(bits / 8, 16, Mode.CODEBOOK, family));
                served.put(named + "cbc", new Cipherworks(bits / 8, 16, Mode.CHAINED, family));
                served.put(named + "ccm", new Cipherworks(bits / 8, 0, Mode.COUNTER_WITH_CBC_MAC, family));
                served.put(named + "gcm", new Cipherworks(bits / 8, 0, Mode.COUNTER_WITH_GALOIS, family));
            }
        }
        served.put("chacha20", new Cipherworks(32, 16, Mode.STREAM, Family.CHACHA));
        served.put("chacha20-poly1305", new Cipherworks(32, 0, Mode.CHACHA_WITH_POLY1305, Family.CHACHA));
        served.put("des_ecb", new Cipherworks(8, 8, Mode.CODEBOOK, Family.DES));
        served.put("des3_ecb", new Cipherworks(24, 8, Mode.CODEBOOK, Family.TRIPLE_DES));
        served.put("des_cbc", new Cipherworks(8, 8, Mode.CHAINED, Family.DES));
        served.put("des3_cbc", new Cipherworks(24, 8, Mode.CHAINED, Family.TRIPLE_DES));
        return Map.copyOf(served);
    }

    private static final List<String> IN_CATALOGUE_ORDER = List.of(
            "aes-128-ecb", "aes-192-ecb", "aes-256-ecb",
            "aes-128-cbc", "aes-192-cbc", "aes-256-cbc",
            "aes-128-ccm", "aes-192-ccm", "aes-256-ccm",
            "aes-128-gcm", "aes-192-gcm", "aes-256-gcm",
            "camellia-128-ecb", "camellia-192-ecb", "camellia-256-ecb",
            "camellia-128-cbc", "camellia-192-cbc", "camellia-256-cbc",
            "camellia-128-ccm", "camellia-192-ccm", "camellia-256-ccm",
            "camellia-128-gcm", "camellia-192-gcm", "camellia-256-gcm",
            "aria-128-ecb", "aria-192-ecb", "aria-256-ecb",
            "aria-128-cbc", "aria-192-cbc", "aria-256-cbc",
            "aria-128-ccm", "aria-192-ccm", "aria-256-ccm",
            "aria-128-gcm", "aria-192-gcm", "aria-256-gcm",
            "chacha20", "chacha20-poly1305",
            "des_ecb", "des3_ecb", "des_cbc", "des3_cbc");

    public List<Value> catalogue() {
        return IN_CATALOGUE_ORDER.stream().<Value>map(WordValue::of).collect(Lists.snapshot());
    }

    public boolean serves(String algorithm) {
        return SERVED.containsKey(algorithm);
    }

    private static final int WIDEST_VECTOR = 16;

    private static final int CHACHA20_COUNTER_AT = 12;

    private static final boolean COUNTING_IS_ITS_OWN_INVERSE = false;

    private static final class Working {

        private String algorithm;
        private boolean decrypting;
        private byte[] key = new byte[0];
        private byte[] vector = new byte[0];
        private int tagOctets;
        private int toAuthenticateOctets;

        private ChaCha20 streaming;
        private byte[] heldBack = new byte[0];
        private byte[] ready = new byte[0];
        private boolean somethingIsReady;
        private boolean needsStarting = true;
        private byte[] authenticated = new byte[0];
        private byte[] gatheredForGalois = new byte[0];
        private int handedOut;

        private byte[] chaining = new byte[0];

        private boolean nextWriteIsHeader = true;

        private boolean headerTaken;

        private boolean wouldNotRun;

        private boolean lastWriteFailed;

        private CounterWithCbcMac countingWithCbcMac = new CounterWithCbcMac();

        private Cipherworks works() {
            return SERVED.get(algorithm);
        }

        private boolean usesChaChaWithPoly1305() {
            Cipherworks cipher = works();
            return cipher != null && cipher.mode() == Mode.CHACHA_WITH_POLY1305;
        }

        private boolean canRead() {
            return somethingIsReady && !wouldNotRun && !lastWriteFailed;
        }
    }

    public void start(PortValue port, String algorithm, boolean decrypting,
            byte[] key, byte[] vector) {

        Working working = new Working();
        working.algorithm = algorithm;
        working.decrypting = decrypting;
        working.key = key;
        working.vector = trimToVector(vector);
        port.setField("state", HandleValue.wrapContext(HANDLE_TYPE,
                System.identityHashCode(port.context()),
                JavaObjectValue.of(working)));
    }

    public void stop(PortValue port) {
        port.setField("state", NoneValue.none());
    }

    private Working findWorkInProgress(PortValue port) {
        if (port.readFieldValue("state") instanceof HandleValue held
                && HANDLE_TYPE.equals(held.typeName())
                && held.payload() instanceof JavaObjectValue wrapped
                && wrapped.held().orElse(null) instanceof Working working) {
            return working;
        }
        return null;
    }

    public boolean isWorking(PortValue port) {
        return findWorkInProgress(port) != null;
    }

    public void refuseWhenClosed(PortValue port) {
        if (isWorking(port)) {
            return;
        }
        throw Raised.of(EvaluationFailure.NOT_OPEN,
                port.readFieldValue("spec") instanceof ObjectValue spec
                        ? spec.readFieldValue("ref")
                        : NoneValue.none());
    }

    public Value modify(PortValue port, String field, Value given) {
        Working working = findWorkInProgress(port);
        if (working == null) {
            return LogicValue.of(false);
        }
        boolean accepted = switch (field) {
            case "algorithm" -> setAlgorithm(working, given);
            case "direction" -> setDirection(working, given);
            case "key" -> setRunOfOctetsOrText(given, octets -> working.key = octets);
            case "iv", "init-vector" -> setVectorFromOctets(working, given);
            case "tag-length" -> setCount(given, count -> working.tagOctets = count);
            case "aad-length" -> setCount(given,
                    count -> working.toAuthenticateOctets = count);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG,
                    WordValue.of(field));
        };
        if (!accepted) {
            return LogicValue.of(false);
        }
        if (!TOLD_WITHOUT_STARTING_AGAIN.contains(field)) {
            working.needsStarting = true;
        }
        return port;
    }

    private static final Set<String> TOLD_WITHOUT_STARTING_AGAIN =
            Set.of("tag-length", "aad-length");

    private boolean setAlgorithm(Working working, Value given) {
        if (!(given instanceof AnyWordValue asked) || !serves(asked.canonical())) {
            return false;
        }
        working.algorithm = asked.canonical();
        working.countingWithCbcMac = new CounterWithCbcMac();
        return true;
    }

    private boolean setDirection(Working working, Value given) {
        if (!(given instanceof AnyWordValue asked)) {
            return false;
        }
        if (asked.canonical().equals("encrypt")) {
            working.decrypting = false;
            return true;
        }
        if (asked.canonical().equals("decrypt")) {
            working.decrypting = true;
            return true;
        }
        return false;
    }

    private boolean setRunOfOctetsOrText(
            Value given, Consumer<byte[]> into) {

        if (given instanceof NoneValue) {
            into.accept(new byte[0]);
            return true;
        }
        if (given instanceof BinaryValue octets) {
            into.accept(octets.octetsFromHere());
            return true;
        }
        if (given instanceof AnyStringValue text) {
            into.accept(text.text().getBytes(StandardCharsets.UTF_8));
            return true;
        }
        return false;
    }

    private boolean setVectorFromOctets(Working working, Value given) {
        if (given instanceof NoneValue) {
            working.vector = new byte[0];
            return true;
        }
        if (given instanceof BinaryValue octets) {
            working.vector = trimToVector(octets.octetsFromHere());
            return true;
        }
        return false;
    }

    private boolean setCount(
            Value given, IntConsumer into) {

        if (!(given instanceof IntegerValue(long magnitude))) {
            return false;
        }
        into.accept((int) magnitude);
        return true;
    }

    public void write(PortValue port, byte[] octets) {
        Working working = findWorkInProgress(port);
        if (working == null) {
            return;
        }
        if (working.needsStarting) {
            startCipher(working);
        }
        if (working.works().mode() == Mode.COUNTER_WITH_CBC_MAC) {
            working.lastWriteFailed = !cipherOneMessage(working, octets);
            return;
        }
        if (working.wouldNotRun) {
            return;
        }
        if (gathersEverythingAndAnswersTagBesideIt(working.works().mode())) {
            if (octets.length != 0 || !working.usesChaChaWithPoly1305()) {
                gatherToAuthenticate(working, octets);
            }
            return;
        }
        transformAvailableBlocks(working, octets);
    }

    private void transformAvailableBlocks(Working working, byte[] octets) {
        byte[] waiting = joined.of(working.heldBack, octets);
        int wholePart = measureHowMuchCanBeTransformed(working.works(), waiting.length);
        if (wholePart > 0) {
            addToWhatIsReady(working,
                    transform(working, Arrays.copyOf(waiting, wholePart)));
        }
        working.heldBack = Arrays.copyOfRange(waiting, wholePart, waiting.length);
    }

    private int measureHowMuchCanBeTransformed(Cipherworks works, int gathered) {
        int block = works.blockOctets();
        if (block == 0 || works.mode() == Mode.STREAM) {
            return takeWholeBlocksOrNone(gathered, block);
        }
        return gathered - gathered % block;
    }

    private int takeWholeBlocksOrNone(int gathered, int block) {
        return gathered < block ? 0 : gathered;
    }

    public void update(PortValue port) {
        Working working = findWorkInProgress(port);
        if (working == null || working.wouldNotRun) {
            return;
        }
        if (working.works() != null
                && gathersEverythingAndAnswersTagBesideIt(working.works().mode())) {
            finishAuthentication(working);
            return;
        }
        if (working.heldBack.length == 0) {
            return;
        }
        addToWhatIsReady(working,
                transform(working, padWithNoughtsToWholeBlock(working)));
        working.heldBack = new byte[0];
    }

    private void finishAuthentication(Working working) {
        switch (working.works().mode()) {
            case COUNTER_WITH_CBC_MAC -> working.lastWriteFailed = false;
            case COUNTER_WITH_GALOIS -> finishGalois(working);
            case CHACHA_WITH_POLY1305 -> addToWhatIsReady(working, sealWithChaCha(working).tag());
            default -> throw new IllegalStateException(working.algorithm);
        }
    }

    private byte[] padWithNoughtsToWholeBlock(Working working) {
        return Arrays.copyOf(working.heldBack, working.works().blockOctets());
    }

    public Value read(PortValue port) {
        Working working = findWorkInProgress(port);
        if (working == null || !working.canRead()) {
            return NoneValue.none();
        }
        Value answered = wrapInBinary(working.ready);
        working.ready = new byte[0];
        working.somethingIsReady = false;
        if (working.usesChaChaWithPoly1305()) {
            working.nextWriteIsHeader = true;
        }
        return answered;
    }

    private void addToWhatIsReady(Working working, byte[] octets) {
        working.ready = joined.of(working.ready, octets);
        working.somethingIsReady = true;
    }

    private void startCipher(Working working) {
        Cipherworks works = working.works();
        working.heldBack = new byte[0];
        working.ready = new byte[0];
        working.somethingIsReady = false;
        working.authenticated = new byte[0];
        working.gatheredForGalois = new byte[0];
        working.handedOut = 0;
        working.headerTaken = false;
        working.nextWriteIsHeader = true;
        working.needsStarting = false;
        working.wouldNotRun = false;
        working.lastWriteFailed = false;
        working.streaming = null;
        if (works.mode() == Mode.COUNTER_WITH_GALOIS) {
            working.wouldNotRun = working.vector.length == 0;
            return;
        }
        if (works.mode() == Mode.COUNTER_WITH_CBC_MAC) {
            startCountingWithCbcMac(working);
            return;
        }
        if (works.mode() == Mode.CHACHA_WITH_POLY1305) {
            return;
        }
        if (works.mode() == Mode.STREAM) {
            byte[] whole = fitTo(working.vector, WIDEST_VECTOR);
            working.streaming = new ChaCha20(fitTo(working.key, works.keyOctets()),
                    Arrays.copyOf(whole, CHACHA20_COUNTER_AT), readCounterMostSignificantFirstAfterNonce(whole));
            return;
        }
        working.chaining = fitTo(working.vector, works.blockOctets());
    }

    private OneBlock makeBlockCipherBehind(
            Working working, boolean undoing) {

        Cipherworks works = working.works();
        byte[] key = fitTo(working.key, works.keyOctets());
        return switch (works.family()) {
            case CAMELLIA -> Camellia.keyWith(key, undoing);
            case ARIA -> Aria.keyWith(key, undoing);
            case DES -> Des.keyWith(key, undoing);
            case TRIPLE_DES -> Des.tripleKeyWith(key, undoing);
            case AES -> Aes.keyWith(key, undoing);
            case CHACHA -> throw new IllegalStateException("ChaCha20 is a stream cipher and has no block");
        };
    }

    private int readCounterMostSignificantFirstAfterNonce(byte[] vector) {
        int counter = 0;
        for (int at = CHACHA20_COUNTER_AT; at < WIDEST_VECTOR; at++) {
            counter = counter << 8 | vector[at] & 0xFF;
        }
        return counter;
    }

    private byte[] transform(Working working, byte[] octets) {
        if (working.streaming != null) {
            return working.streaming.mask(octets);
        }
        OneBlock cipher = makeBlockCipherBehind(working, working.decrypting);
        if (working.works().mode() == Mode.CODEBOOK) {
            return BlockModes.runCodebook(cipher, working.works().blockOctets(), octets);
        }
        return working.decrypting
                ? BlockModes.chainBackwards(cipher, working.chaining, octets)
                : BlockModes.chainForwards(cipher, working.chaining, octets);
    }

    private void gatherToAuthenticate(Working working, byte[] octets) {
        if (working.works().mode() == Mode.CHACHA_WITH_POLY1305) {
            gatherForChaCha(working, octets);
            return;
        }
        byte[] rest = octets;
        if (working.toAuthenticateOctets > 0 && !working.headerTaken) {
            if (isTooShortToHoldHeader(
                    working, octets)) {
                return;
            }
            working.authenticated =
                    Arrays.copyOf(octets, working.toAuthenticateOctets);
            working.headerTaken = true;
            rest = Arrays.copyOfRange(octets, working.toAuthenticateOctets,
                    octets.length);
        }
        working.gatheredForGalois = joined.of(working.gatheredForGalois, rest);
        addToWhatIsReady(working, takeOctetsNotHandedOutYet(working));
    }

    private boolean isTooShortToHoldHeader(
            Working working, byte[] octets) {
        return octets.length < working.toAuthenticateOctets;
    }

    private void gatherForChaCha(Working working, byte[] octets) {
        if (working.nextWriteIsHeader) {
            working.authenticated = octets;
            working.chaining = ChaChaWithPoly1305.makeNonce(
                    fitTo(working.vector, ChaChaWithPoly1305.NONCE), octets);
            working.nextWriteIsHeader = false;
            return;
        }
        working.gatheredForGalois = joined.of(working.gatheredForGalois, octets);
        addToWhatIsReady(working, takeOctetsNotHandedOutYet(working));
    }

    private void startCountingWithCbcMac(Working working) {
        CounterWithCbcMac counting = working.countingWithCbcMac;
        counting.useKey(makeBlockCipherBehind(working, COUNTING_IS_ITS_OWN_INVERSE));
        boolean started = counting.start(!working.decrypting,
                CounterWithCbcMac.clampNonce(working.vector));
        if (working.tagOctets == NO_TAG_AT_ALL && working.toAuthenticateOctets == 0) {
            counting.allowNoTag();
        }
        working.wouldNotRun = !started;
    }

    private boolean cipherOneMessage(Working working, byte[] octets) {
        if (working.wouldNotRun) {
            return false;
        }
        if (octets.length == 0) {
            return true;
        }
        CounterWithCbcMac counting = working.countingWithCbcMac;
        long header = asUnsignedLength(working.toAuthenticateOctets);
        long tag = working.decrypting ? asUnsignedLength(working.tagOctets) : 0;
        long message = asUnsignedLength(octets.length - header - tag);
        if (!counting.setLengths(header, message, working.tagOctets)) {
            return false;
        }
        if (header + message + tag != octets.length) {
            return false;
        }
        if (!counting.authenticate(octets, 0, (int) header)) {
            return false;
        }
        byte[] out = new byte[(int) message];
        if (!counting.update(octets, (int) header, (int) message, out, 0)) {
            return false;
        }
        addToWhatIsReady(working, out);
        Optional<byte[]> computed = counting.finish(working.tagOctets);
        if (computed.isEmpty()) {
            return false;
        }
        if (working.decrypting) {
            return CounterWithCbcMac.agreeInConstantTime(
                    Arrays.copyOfRange(octets, (int) (header + message), octets.length),
                    computed.get());
        }
        addToWhatIsReady(working, computed.get());
        return true;
    }

    private long asUnsignedLength(long length) {
        return length & UNSIGNED_LENGTH;
    }

    private static final long UNSIGNED_LENGTH = 0xFFFF_FFFFL;

    private void finishGalois(Working working) {
        if (working.tagOctets == NO_TAG_AT_ALL) {
            return;
        }
        if (!isValidTagLength(working.tagOctets)) {
            working.wouldNotRun = true;
            return;
        }
        addToWhatIsReady(working,
                Arrays.copyOf(readWholeTag(working), working.tagOctets));
    }

    private static final int SHORTEST_TAG = 4;

    private static final int NO_TAG_AT_ALL = 0;

    private boolean isValidTagLength(int wanted) {
        return wanted >= SHORTEST_TAG && wanted <= CounterWithGalois.WHOLE_TAG;
    }

    private byte[] takeOctetsNotHandedOutYet(Working working) {
        byte[] whole = takeCipherTextWithoutTag(working);
        byte[] fresh = Arrays.copyOfRange(whole,
                Math.min(working.handedOut, whole.length), whole.length);
        working.handedOut = whole.length;
        return fresh;
    }

    private byte[] takeCipherTextWithoutTag(Working working) {
        if (working.works().mode() == Mode.CHACHA_WITH_POLY1305) {
            return sealWithChaCha(working).octets();
        }
        return sealWithGalois(working).octets();
    }

    private ChaChaWithPoly1305.Sealed sealWithChaCha(Working working) {
        try {
            return ChaChaWithPoly1305.seal(
                    fitTo(working.key, working.works().keyOctets()),
                    working.chaining, working.authenticated,
                    working.gatheredForGalois, working.decrypting);
        } catch (UnsupportedOperationException unavailable) {
            throw Raised.of(EvaluationFailure.FEATURE_NA, WordValue.of(working.algorithm));
        }
    }

    private byte[] readWholeTag(Working working) {
        return sealWithGalois(working).tag();
    }

    private CounterWithGalois.Sealed sealWithGalois(Working working) {
        return CounterWithGalois.seal(
                makeBlockCipherBehind(working, COUNTING_IS_ITS_OWN_INVERSE),
                working.vector,
                working.authenticated, working.gatheredForGalois,
                working.decrypting);
    }

    private byte[] fitTo(byte[] given, int wanted) {
        return Arrays.copyOf(given, wanted);
    }

    private byte[] trimToVector(byte[] given) {
        return given.length <= WIDEST_VECTOR
                ? given.clone()
                : Arrays.copyOf(given, WIDEST_VECTOR);
    }

    private Value wrapInBinary(byte[] octets) {
        int[] widened = new int[octets.length];
        for (int at = 0; at < octets.length; at++) {
            widened[at] = octets[at] & 0xFF;
        }
        return BinaryValue.of(widened);
    }
}
