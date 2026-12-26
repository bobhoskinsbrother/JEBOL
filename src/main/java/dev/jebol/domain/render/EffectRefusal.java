package dev.jebol.domain.render;

import dev.jebol.domain.eval.Delect;
import dev.jebol.domain.eval.DialectArguments;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.GobStorage;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public final class EffectRefusal {

    private static final String EFFECT = "effect";
    private static final Set<String> COMMANDS_THAT_DRAW_A_BLOCK = Set.of("push", DrawDialect.BLOCK_ON_ITS_OWN);

    private final ObjectValue dialect;
    private final Set<Object> alreadyRead = Collections.newSetFromMap(new IdentityHashMap<>());

    private EffectRefusal(ObjectValue dialect) {
        this.dialect = dialect;
    }

    public static void refuseAnyUnder(GobValue gob, Value dialect) {
        if (dialect instanceof ObjectValue declared) {
            new EffectRefusal(declared).readGob(gob.storage());
        }
    }

    public static void refuseAnyUnder(List<GobValue> gobs, Value dialect) {
        if (dialect instanceof ObjectValue declared) {
            EffectRefusal reading = new EffectRefusal(declared);
            gobs.forEach(gob -> reading.readGob(gob.storage()));
        }
    }

    private void readGob(GobStorage gob) {
        if (!alreadyRead.add(gob)) {
            return;
        }
        if (gob.contentKind() == GobStorage.Content.DRAW
                && gob.readContentIfKind(GobStorage.Content.DRAW) instanceof AnyBlockValue block) {
            readCommands(block);
        }
        for (Value child : gob.pane()) {
            if (child instanceof GobValue held) {
                readGob(held.storage());
            }
        }
    }

    private void readCommands(AnyBlockValue block) {
        if (!alreadyRead.add(block.storage())) {
            return;
        }
        AnyBlockValue left = block;
        AnyBlockValue answer = BlockValue.of();
        while (readNextCommand(left, answer) instanceof AnyBlockValue standing) {
            List<Value> read = answer.remaining();
            if (read.isEmpty()) {
                return;
            }
            if (Lists.first(read) instanceof AnyWordValue command) {
                obey(command.canonical(), read.subList(1, read.size()));
            }
            if (standing.index() <= left.index()) {
                return;
            }
            left = standing;
            answer = BlockValue.of();
        }
    }

    private Value readNextCommand(AnyBlockValue left, AnyBlockValue answer) {
        try {
            return Delect.read(dialect, left, answer, false, DialectArguments.withoutEvaluation());
        } catch (Raised malformedSoPaintingSkipsItAsBefore) {
            return NoneValue.none();
        }
    }

    private void obey(String command, List<Value> arguments) {
        if (EFFECT.equals(command)) {
            throw Raised.of(EvaluationFailure.FEATURE_NA);
        }
        if (COMMANDS_THAT_DRAW_A_BLOCK.contains(command) && !arguments.isEmpty()
                && Lists.first(arguments) instanceof AnyBlockValue inside) {
            readCommands(inside);
        }
    }
}
