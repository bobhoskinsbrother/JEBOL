package dev.jebol.application;

import dev.jebol.domain.read.LibraryFile;
import dev.jebol.domain.read.LibraryFileHeader;
import dev.jebol.domain.value.AnyWordValue;

import java.util.List;

record LibraryOutline(LibraryFileHeader header, List<AnyWordValue> wordsSet) {

    static LibraryOutline of(LibraryFile file) {
        return new LibraryOutline(file.header(), file.body().setWordsFromHere());
    }
}
