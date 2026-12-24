package org.jebol.domain.eval.natives;

import org.jebol.domain.value.*;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

final class ProtectionChange {

    private final Protection wanted;
    private final Set<String> refinements;
    private final UnaryOperator<Value> reader;
    private final Set<Object> reached = Collections.newSetFromMap(new IdentityHashMap<>());

    ProtectionChange(Protection wanted, Set<String> refinements, UnaryOperator<Value> reader) {
        this.wanted = wanted;
        this.refinements = refinements;
        this.reader = reader;
    }

    void applyTo(Value target) {
        if (isNameOnItsOwn(target)) {
            changeNamed(target);
        } else if (target instanceof BlockValue names && isAsked("words")) {
            names.remaining().forEach(this::changeNamed);
        } else if (target instanceof BlockValue names && isAsked("values")) {
            names.remaining().forEach(name -> changeValue(reader.apply(name)));
        } else if (isAsked("hide")) {
            throw Raised.of(EvaluationFailure.BAD_REFINES);
        } else {
            changeValue(target);
        }
    }

    private boolean isNameOnItsOwn(Value target) {
        return target instanceof WordValue || target instanceof AnyPathValue && !isAsked("values");
    }

    private void changeNamed(Value name) {
        findSlotNamedBy(name).ifPresent(slot -> {
            changeSlot(slot);
            if (isAsked("deep")) {
                changeValue(slot.value());
            }
        });
    }

    private Optional<ContextSlot> findSlotNamedBy(Value name) {
        return switch (name) {
            case AnyPathValue path -> path.fieldPathNames();
            case AnyWordValue word -> Optional.ofNullable(word.findBoundSlotOrNone())
                    .filter(slot -> !slot.isItsContextsOwnSelf() && !slot.context().isFunctionFrame());
            default -> Optional.empty();
        };
    }

    private void changeSlot(ContextSlot slot) {
        if (isAsked("hide")) {
            slot.hide();
        } else {
            slot.protectFromAssignment(wanted.refusesChange());
        }
    }

    private void changeValue(Value value) {
        switch (value) {
            case AnyBlockValue block -> changeBlock(block);
            case AnyStringValue text -> text.storage().changeProtection(wanted);
            case BinaryValue bytes -> bytes.storage().changeProtection(wanted);
            case VectorValue vector -> vector.storage().changeProtection(wanted);
            case ImageValue picture -> picture.storage().changeProtection(wanted);
            case MapValue map -> map.changeProtection(wanted);
            case BitsetValue members -> members.changeProtection(wanted);
            case ObjectValue object -> changeFields(object.context());
            case ModuleValue module -> changeFields(module.context());
            default -> {
            }
        }
    }

    private void changeBlock(AnyBlockValue block) {
        if (!reached.add(block.storage())) {
            return;
        }
        block.storage().changeProtection(wanted);
        if (isAsked("deep")) {
            block.remaining().forEach(this::changeValue);
        }
    }

    private void changeFields(Context fields) {
        if (!reached.add(fields)) {
            return;
        }
        List<ContextSlot> slots = fields.listEverySlot();
        slots.forEach(this::changeSlot);
        if (!isAsked("words")) {
            fields.changeProtection(wanted);
        }
        if (isAsked("deep")) {
            slots.forEach(slot -> changeValue(slot.value()));
        }
    }

    private boolean isAsked(String refinement) {
        return refinements.contains(refinement);
    }
}
