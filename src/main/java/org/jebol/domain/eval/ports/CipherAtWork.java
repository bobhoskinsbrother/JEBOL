package org.jebol.domain.eval.ports;

import org.jebol.domain.cipher.CarriedCipher;
import org.jebol.domain.cipher.CipherWork;
import org.jebol.domain.cipher.CipherWork.Stage;
import org.jebol.domain.cipher.RunningCipher;
import org.jebol.domain.cipher.RunningCipher.Tagging;

import java.util.Arrays;
import java.util.Optional;

final class CipherAtWork {

    private static final byte[] NOTHING = new byte[0];

    private final CipherWork work;
    private RunningCipher cipher;
    private byte[] heldBack = NOTHING;
    private boolean failed;
    private Tagging lastTagging = Tagging.NONE;

    CipherAtWork(CipherWork work, CarriedCipher carried) {
        this.work = work;
        changeTo(carried);
    }

    CipherWork work() {
        return work;
    }

    void changeTo(CarriedCipher carried) {
        cipher = carried.prepareFor(work);
        lastTagging = switch (cipher.tagging()) {
            case AT_EACH_WRITE, WHEN_FINISHED -> cipher.tagging();
            case NONE, WHEN_FINISHED_WHATEVER_RAN_BEFORE -> lastTagging;
        };
    }

    void startAgainAtNextWrite() {
        work.moveTo(Stage.NEEDS_START);
    }

    void write(byte[] octets) {
        failed = !startIfNeeded() || !takeIn(octets);
    }

    void update() {
        failed = !finish();
    }

    Optional<byte[]> read() {
        if (work.stage() == Stage.FINISHED) {
            work.moveTo(Stage.SOMETHING_TO_READ);
        }
        return work.stage() == Stage.SOMETHING_TO_READ && !failed
                ? Optional.of(work.takeOutput())
                : Optional.empty();
    }

    private boolean startIfNeeded() {
        if (work.stage() != Stage.NEEDS_START) {
            return true;
        }
        heldBack = NOTHING;
        work.startAfresh();
        return cipher.start();
    }

    private boolean takeIn(byte[] octets) {
        if (octets.length == 0) {
            return !acceptsEmptyWrite() || encipher(octets);
        }
        int block = cipher.blockOctets();
        if (heldBack.length + octets.length < block) {
            heldBack = join(heldBack, octets);
            return true;
        }
        int completing = heldBack.length == 0 ? 0 : block - heldBack.length;
        boolean completed = completing == 0 || encipher(join(heldBack, Arrays.copyOf(octets, completing)));
        byte[] rest = Arrays.copyOfRange(octets, completing, octets.length);
        heldBack = NOTHING;
        return rest.length == 0 ? completed : encipherWholeBlocks(rest, block);
    }

    private boolean encipherWholeBlocks(byte[] octets, int block) {
        int used = octets.length < block ? 0 : cipher.write(octets);
        if (used == RunningCipher.REFUSED) {
            return false;
        }
        heldBack = Arrays.copyOfRange(octets, used, octets.length);
        return true;
    }

    private boolean acceptsEmptyWrite() {
        return lastTagging == Tagging.WHEN_FINISHED && cipher.blockOctets() == 0;
    }

    private boolean finish() {
        if (lastTagging == Tagging.AT_EACH_WRITE && cipher.tagging() != Tagging.WHEN_FINISHED_WHATEVER_RAN_BEFORE) {
            return true;
        }
        boolean emptied = heldBack.length == 0 || encipher(Arrays.copyOf(heldBack, cipher.blockOctets()));
        heldBack = NOTHING;
        return cipher.finish() && emptied;
    }

    private boolean encipher(byte[] octets) {
        return cipher.write(octets) != RunningCipher.REFUSED;
    }

    private static byte[] join(byte[] first, byte[] second) {
        byte[] joined = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, joined, first.length, second.length);
        return joined;
    }
}
