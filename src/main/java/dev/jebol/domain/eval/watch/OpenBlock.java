package dev.jebol.domain.eval.watch;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BlockStorage;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.IntStream;

public record OpenBlock(AnyBlockValue code, int position, int readUpTo, Optional<Evaluator.OpenCall> bodyOf) {

    boolean hasPlace() {
        return line() > 0;
    }

    String file() {
        return code.storage().sourceFile().orElseThrow();
    }

    int line() {
        return code.storage().lineAt(position);
    }

    static boolean startsCall(List<OpenBlock> innermostFirst, int at) {
        OpenBlock open = innermostFirst.get(at);
        if (open.bodyOf.isEmpty() || !open.code.storage().knowsItsSource()) {
            return false;
        }
        Evaluator.OpenCall call = open.bodyOf.get();
        return call.isCalledByWord() || call.function().spec().storage().knowsItsSource()
                || findNextWithPlace(innermostFirst, at + 1).filter(around -> around.gave(open)).isEmpty();
    }

    static boolean isRunByLibraryFunctionNotGivenItHere(List<OpenBlock> innermostFirst, int inner, int around) {
        return innermostFirst.subList(inner, around).stream().anyMatch(OpenBlock::isBodyOfLibraryFunction)
                && !innermostFirst.get(around).gave(innermostFirst.get(inner));
    }

    private boolean isBodyOfLibraryFunction() {
        return bodyOf.isPresent() && !code.storage().knowsItsSource();
    }

    private static Optional<OpenBlock> findNextWithPlace(List<OpenBlock> innermostFirst, int from) {
        return innermostFirst.stream().skip(from).filter(OpenBlock::hasPlace).findFirst();
    }

    static boolean startsLine(List<OpenBlock> innermostFirst, int position) {
        OpenBlock running = innermostFirst.get(0);
        return running.isFirstOnItsLine(position)
                && (startsCall(innermostFirst, 0) || !isWrittenOnLineOfBlockAround(innermostFirst, position));
    }

    private boolean isFirstOnItsLine(int reached) {
        BlockStorage values = code.storage();
        return IntStream.range(code.index(), reached)
                .noneMatch(before -> values.lineAt(before) == values.lineAt(reached));
    }

    private static boolean isWrittenOnLineOfBlockAround(List<OpenBlock> innermostFirst, int position) {
        OpenBlock running = innermostFirst.get(0);
        return findNextWithPlace(innermostFirst, 1)
                .filter(around -> around.file().equals(running.file()))
                .filter(around -> around.findLineOf(running) == running.code.storage().lineAt(position))
                .isPresent();
    }

    private int findLineOf(OpenBlock given) {
        OptionalInt argument = findArgument(given);
        return argument.isPresent() ? code.storage().lineAt(argument.getAsInt()) : line();
    }

    private boolean gave(OpenBlock body) {
        return findArgument(body).isPresent();
    }

    private OptionalInt findArgument(OpenBlock body) {
        return IntStream.range(position, Math.min(readUpTo, code.storage().length() + 1))
                .filter(at -> code.storage().at(at) instanceof AnyBlockValue argument
                        && isReadFromSamePlace(argument.storage(), body.code.storage()))
                .findFirst();
    }

    private static boolean isReadFromSamePlace(BlockStorage argument, BlockStorage body) {
        return argument.knowsItsSource()
                && argument.sourceFile().equals(body.sourceFile())
                && argument.length() == body.length()
                && argument.lineAt(1) == body.lineAt(1);
    }
}
