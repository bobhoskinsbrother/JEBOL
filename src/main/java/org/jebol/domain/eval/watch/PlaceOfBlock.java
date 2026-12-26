package org.jebol.domain.eval.watch;

import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.BlockStorage;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.SourceLines;

import java.util.Optional;
import java.util.stream.Stream;

public record PlaceOfBlock(String file, int line) {

    public static Optional<PlaceOfBlock> findIn(ErrorValue error) {
        return Stream.of("arg1", "arg2", "arg3")
                .flatMap(argument -> error.readField(argument).stream())
                .flatMap(argument -> argument instanceof AnyBlockValue block ? find(block).stream() : Stream.empty())
                .findFirst();
    }

    private static Optional<PlaceOfBlock> find(AnyBlockValue block) {
        BlockStorage storage = block.storage();
        int line = storage.lineAt(Math.min(block.index(), storage.length()));
        return line == SourceLines.NO_LINE ? Optional.empty()
                : storage.sourceFile().map(file -> new PlaceOfBlock(file, line));
    }
}
