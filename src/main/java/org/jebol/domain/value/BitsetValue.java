package org.jebol.domain.value;

import org.jebol.domain.eval.BitsetActions;
import org.jebol.domain.value.sets.MembersKept;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

public final class BitsetValue implements Value {

    public static final Datatype TYPE = new Datatype("bitset") {

        @Override
        protected void refuseToBuildSomethingOutOfNothing(Value from) {
            if (from instanceof NoneValue) {
                throw Raised.of(EvaluationFailure.INVALID_TYPE, NoneValue.TYPE);
            }
        }

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return BitsetActions.makeFrom(from);
        }

        @Override
        public Value construct(List<Value> contents, Construction construction) {
            if (contents.size() > 1
                    && Lists.first(contents) instanceof WordValue complementing
                    && complementing.canonical().equals("not")
                    && contents.get(1) instanceof BinaryValue octets) {
                return requireNothingAfter(contents, 2,
                        BitsetValue.of(octets.octetsFromHere()).complement());
            }
            if (Lists.first(contents) instanceof BinaryValue octets) {
                return requireNothingAfter(contents, 1, BitsetValue.of(octets.octetsFromHere()));
            }
            if (contents.size() != 1) {
                throw refuseConstruction(contents);
            }
            return switch (Lists.first(contents)) {
                case BitsetValue already -> already;
                default -> throw refuseConstruction(contents);
            };
        }

        private Value requireNothingAfter(List<Value> contents, int read, BitsetValue made) {
            if (contents.size() > read) {
                throw Raised.of(EvaluationFailure.MALCONSTRUCT, made);
            }
            return made;
        }
    };

    private static final int BITS_PER_OCTET = 8;

    private byte[] octets;

    private boolean complemented;

    private boolean protectedFromChange;

    private BitsetValue(byte[] octets) {
        this.octets = octets;
    }

    public void protectFromChange(boolean wanted) {
        this.protectedFromChange = wanted;
    }

    @Override
    public boolean isProtected() {
        return protectedFromChange;
    }

    @Override
    public boolean atTail() {
        return octets.length == 0;
    }

    @Override
    public Value copy(boolean deeply, Set<Datatype> kinds) {
        return duplicate();
    }

    public boolean isComplemented() {
        return complemented;
    }

    public BitsetValue duplicate() {
        return new BitsetValue(octets.clone());
    }

    public BitsetValue complement() {
        BitsetValue turned = new BitsetValue(octets.clone());
        turned.complemented = !complemented;
        return turned;
    }

    @Override
    public Value negated() {
        return complement();
    }

    public void addAll(BitsetValue others) {
        byte[] theirs = others.octets;
        if (theirs.length > octets.length) {
            byte[] wider = new byte[theirs.length];
            System.arraycopy(octets, 0, wider, 0, octets.length);
            octets = wider;
        }
        for (int at = 0; at < theirs.length; at++) {
            octets[at] = (byte) (octets[at] | theirs[at]);
        }
    }

    public void holdAll(BitsetValue members, boolean wanted) {
        byte[] theirs = members.octets;
        for (int code = 0; code < theirs.length * BITS_PER_OCTET; code++) {
            if (members.namesDirectly(code)) {
                hold(code, wanted);
            }
        }
    }

    public void clearAllDirectly(BitsetValue members) {
        byte[] theirs = members.octets;
        for (int code = 0; code < theirs.length * BITS_PER_OCTET; code++) {
            if (members.namesDirectly(code)) {
                clearDirectly(code);
            }
        }
    }

    public static BitsetValue of(byte[] octets) {
        return new BitsetValue(octets.clone());
    }

    public static BitsetValue ofCharacters(int... codes) {
        if (codes.length == 0) {
            return new BitsetValue(new byte[0]);
        }
        int widest = 0;
        for (int code : codes) {
            widest = Math.max(widest, code);
        }
        BitsetValue built = new BitsetValue(new byte[widest / BITS_PER_OCTET + 1]);
        for (int code : codes) {
            built.add(code);
        }
        return built;
    }

    public void add(int code) {
        int octet = code / BITS_PER_OCTET;
        if (octet >= octets.length) {
            octets = Arrays.copyOf(octets, octet + 1);
        }
        octets[octet] |= (byte) (1 << (7 - code % BITS_PER_OCTET));
    }

    public boolean holds(int code) {
        return complemented != namesDirectly(code);
    }

    public boolean holdsEitherCaseOf(int code) {
        boolean held = code >= UnicodeCases.TABLE_SIZE
                ? namesDirectly(code)
                : namesDirectly(UnicodeCases.TABLES.toLower(code))
                        || namesDirectly(UnicodeCases.TABLES.toUpper(code));
        return complemented != held;
    }

    public void hold(int code, boolean wanted) {
        if (complemented == wanted) {
            clearDirectly(code);
        } else {
            add(code);
        }
    }

    private void clearDirectly(int code) {
        int octet = code / BITS_PER_OCTET;
        if (octet < octets.length) {
            octets[octet] &= (byte) ~(1 << (7 - code % BITS_PER_OCTET));
        }
    }

    private boolean namesDirectly(int code) {
        int octet = code / BITS_PER_OCTET;
        return octet < octets.length
                && (octets[octet] & (1 << (7 - code % BITS_PER_OCTET))) != 0;
    }

    public void clear() {
        octets = new byte[0];
    }

    public byte[] octets() {
        return octets.clone();
    }

    @Override
    public Value asSetWith(Value other, MembersKept keeping, boolean mindingCase) {
        if (!(other instanceof BitsetValue theirs)) {
            throw Raised.differentKindsOfSet(this, other);
        }
        byte[] mine = octets;
        byte[] yours = theirs.octets;
        byte[] both = new byte[Math.max(mine.length, yours.length)];
        for (int at = 0; at < both.length; at++) {
            int ours = at < mine.length ? mine[at] & 0xFF : 0;
            int theirsHere = at < yours.length ? yours[at] & 0xFF : 0;
            both[at] = (byte) keeping.how().combineBits(ours, theirsHere);
        }
        return BitsetValue.of(both);
    }

    @Override
    public Value combineBitwise(Value right, BitwiseOperation operation) {
        return BitsetValue.of(withoutTrailingZeros(
                combineOctetByOctet(takeSomeBitsFrom(right, operation), operation)));
    }

    private byte[] takeSomeBitsFrom(Value right, BitwiseOperation operation) {
        return switch (right) {
            case BitsetValue members -> members.octets();
            case BinaryValue given -> binaryAsBytes(given);
            default -> throw Raised.notRelatedToAction(right, operation.actionName());
        };
    }

    private byte[] binaryAsBytes(BinaryValue given) {
        byte[] read = new byte[given.lengthFromHere()];
        for (int at = 0; at < read.length; at++) {
            read[at] = (byte) given.storage().at(given.index() + at);
        }
        return read;
    }

    private byte[] combineOctetByOctet(byte[] theirs, BitwiseOperation operation) {
        byte[] both = new byte[Math.max(octets.length, theirs.length)];
        for (int at = 0; at < both.length; at++) {
            long mine = at < octets.length ? octets[at] & 0xFF : 0;
            long yours = at < theirs.length ? theirs[at] & 0xFF : 0;
            both[at] = (byte) operation.onWholeElements(mine, yours);
        }
        return both;
    }

    private byte[] withoutTrailingZeros(byte[] combined) {
        int kept = combined.length;
        while (kept > 0 && combined[kept - 1] == 0) {
            kept--;
        }
        return Arrays.copyOf(combined, kept);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BitsetValue bitset
                && complemented == bitset.complemented
                && Arrays.equals(octets, bitset.octets);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(octets) * 31 + Boolean.hashCode(complemented);
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    @Override
    public String toString() {
        return "bitset of " + octets.length + " octets";
    }
}
