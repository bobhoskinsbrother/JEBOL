package org.jebol.domain.eval;

import org.jebol.domain.value.BlockStorage;
import org.jebol.domain.value.Catalogue;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.DecimalValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.TypesetValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;

final class DialectSlots {

    enum Placing { PLACED, NOT_TAKEN, MALFORMED }

    private enum Match { NONE, AS_WRITTEN, AS_INTEGER, AS_DECIMAL, AS_KEYWORD }

    private static final String REPEATS_NEXT = "*";

    private final List<Value> declared;

    private final BlockStorage output;

    private final boolean oneOutputSlot;

    private final DialectArguments arguments;

    private int nextDeclared;

    private int nextOutput;

    private Match match;

    private Datatype wantedType;

    DialectSlots(List<Value> declared, BlockStorage output, int nextOutput,
            boolean oneOutputSlot, DialectArguments arguments) {

        this.declared = declared;
        this.output = output;
        this.nextOutput = nextOutput;
        this.oneOutputSlot = oneOutputSlot;
        this.arguments = arguments;
    }

    static int countDeclared(List<Value> declared) {
        int counted = 0;
        for (int at = 0; at < declared.size(); at++) {
            if (isRepeater(declared.get(at))) {
                at++;
            } else if (declared.get(at) instanceof WordValue
                    || declared.get(at) instanceof Datatype
                    || declared.get(at) instanceof TypesetValue) {
                counted++;
            }
        }
        return counted;
    }

    Placing place(Value value) {
        int slot = nextOutput;
        boolean repeats = false;
        match = Match.NONE;
        wantedType = null;
        for (int at = nextDeclared; at < declared.size(); at++) {
            int described = at;
            while (described < declared.size() && isRepeater(declared.get(described))) {
                repeats = true;
                described++;
            }
            if (described == declared.size()) {
                return Placing.MALFORMED;
            }
            Optional<Placing> refusal = compareWithDeclared(declared.get(described), value);
            if (refusal.isPresent()) {
                return refusal.orElseThrow();
            }
            if (slot >= output.length()) {
                slot = appendEmptySlot();
            } else if (!isEmpty(slot)) {
                slot = oneOutputSlot ? slot : slot + 1;
                if (!repeats) {
                    continue;
                }
                slot = findEmptySlotFrom(slot);
            }
            if (match == Match.NONE) {
                match = matchWantedType(value);
            }
            if (match != Match.NONE) {
                fillSlot(slot, value);
                advancePast(at, described, slot, repeats);
                return Placing.PLACED;
            }
            if (repeats) {
                output.removeAt(output.length());
                slot--;
                repeats = false;
            } else if (!oneOutputSlot) {
                slot++;
            }
        }
        return Placing.NOT_TAKEN;
    }

    int nextOutput() {
        return nextOutput;
    }

    private Optional<Placing> compareWithDeclared(Value wanted, Value value) {
        switch (wanted) {
            case WordValue word -> {
                Optional<Datatype> named = Catalogue.DATATYPES.findDatatypeNamed(word.spelling());
                wantedType = named.orElse(null);
                return named.isPresent() ? Optional.empty() : compareWithKeywordOrTypeset(word, value);
            }
            case Datatype represents -> wantedType = represents;
            case TypesetValue family -> acceptMember(family, value);
            default -> {
                return Optional.of(Placing.MALFORMED);
            }
        }
        return Optional.empty();
    }

    private Optional<Placing> compareWithKeywordOrTypeset(WordValue word, Value value) {
        if (value instanceof WordValue given && given.canonical().equals(word.canonical())) {
            match = Match.AS_KEYWORD;
            return Optional.empty();
        }
        Optional<TypesetValue> family = arguments.findTypesetNamedBy(word);
        family.ifPresent(members -> acceptMember(members, value));
        return family.isPresent() || value instanceof WordValue
                ? Optional.empty()
                : Optional.of(Placing.NOT_TAKEN);
    }

    private void acceptMember(TypesetValue family, Value value) {
        if (family.members().contains(value.datatype())) {
            match = Match.AS_WRITTEN;
        }
    }

    private Match matchWantedType(Value value) {
        if (wantedType == null) {
            return Match.NONE;
        }
        if (wantedType == value.datatype()) {
            return Match.AS_WRITTEN;
        }
        if (wantedType == IntegerValue.TYPE && value instanceof DecimalValue) {
            return Match.AS_INTEGER;
        }
        return wantedType == DecimalValue.TYPE && value instanceof IntegerValue
                ? Match.AS_DECIMAL
                : Match.NONE;
    }

    private void fillSlot(int slot, Value value) {
        output.set(slot + 1, switch (match) {
            case AS_INTEGER -> IntegerValue.of((long) ((DecimalValue) value).quantity());
            case AS_DECIMAL -> DecimalValue.of(((IntegerValue) value).magnitude());
            default -> value;
        });
    }

    private void advancePast(int at, int described, int slot, boolean repeats) {
        if (match == Match.AS_KEYWORD) {
            nextDeclared = described + 1;
            nextOutput = slot + 1;
        } else if (!repeats && at == nextDeclared) {
            nextDeclared++;
            nextOutput++;
        }
    }

    private int findEmptySlotFrom(int slot) {
        int found = slot;
        while (found < output.length() && !isEmpty(found)) {
            found++;
        }
        return found < output.length() ? found : appendEmptySlot();
    }

    private int appendEmptySlot() {
        output.append(NoneValue.none());
        return output.length() - 1;
    }

    private boolean isEmpty(int slot) {
        return output.at(slot + 1) instanceof NoneValue;
    }

    private static boolean isRepeater(Value written) {
        return written instanceof WordValue word && word.canonical().equals(REPEATS_NEXT);
    }
}
