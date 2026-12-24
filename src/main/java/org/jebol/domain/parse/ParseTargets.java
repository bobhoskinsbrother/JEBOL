package org.jebol.domain.parse;

import org.jebol.domain.value.AnyFunctionValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.EventValue;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.HandleValue;
import org.jebol.domain.value.ModuleValue;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.StructValue;
import org.jebol.domain.value.TaskValue;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.UtypeValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.Set;

final class ParseTargets {

    static final Set<String> RESERVED_WORDS = Set.of(
            "|", "set", "copy", "some", "any", "opt", "not", "and", "ahead",
            "then", "remove", "insert", "change", "if", "fail", "reject",
            "while", "collect", "keep", "return", "limit", "??", "case",
            "no-case", "accept", "break", "skip", "to", "thru", "quote",
            "do", "into", "only", "end");

    private static final Set<String> COMMANDS_WITH_ARGUMENT = Set.of("to", "thru", "quote", "into");

    private ParseTargets() {
    }

    static boolean isReserved(AnyWordValue word) {
        return RESERVED_WORDS.contains(word.canonical());
    }

    static boolean takesArgument(WordValue command) {
        return COMMANDS_WITH_ARGUMENT.contains(command.canonical());
    }

    static AnyWordValue refuseAnythingSetAndCopyCannotWriteInto(Value written) {
        AnyWordValue word = refuseAnythingButWordOrSetWord(written);
        if (isReserved(word)) {
            throw Raised.of(EvaluationFailure.PARSE_COMMAND, word);
        }
        return word;
    }

    static AnyWordValue refuseAnythingButWordOrSetWord(Value written) {
        if (written instanceof AnyWordValue word
                && (word instanceof WordValue || word instanceof SetWordValue)) {
            return word;
        }
        throw Raised.of(EvaluationFailure.PARSE_VARIABLE, written);
    }

    static AnyWordValue refuseAnythingButWordOrGetWord(Value read) {
        if (read instanceof AnyWordValue word && word.looksUpItsDeclaration()) {
            return word;
        }
        throw Raised.of(EvaluationFailure.PARSE_VARIABLE, read);
    }

    static void requireSeriesInput(Value rule, Value held) {
        if (!ParseInput.canBeWalked(held)) {
            throw Raised.of(EvaluationFailure.PARSE_SERIES, rule);
        }
    }

    static boolean canNeverMatch(Value held) {
        return switch (held) {
            case UnsetValue nothing -> true;
            case AnyFunctionValue function -> true;
            case ObjectValue object -> true;
            case ModuleValue module -> true;
            case ErrorValue error -> true;
            case TaskValue task -> true;
            case PortValue port -> true;
            case GobValue gob -> true;
            case EventValue event -> true;
            case HandleValue handle -> true;
            case StructValue struct -> true;
            case UtypeValue utype -> true;
            default -> false;
        };
    }
}
