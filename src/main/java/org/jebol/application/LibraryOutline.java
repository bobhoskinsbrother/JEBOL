package org.jebol.application;

import org.jebol.domain.read.LibraryFile;
import org.jebol.domain.read.LibraryFileHeader;
import org.jebol.domain.value.AnyWordValue;

import java.util.List;

record LibraryOutline(LibraryFileHeader header, List<AnyWordValue> wordsSet) {

    static LibraryOutline of(LibraryFile file) {
        return new LibraryOutline(file.header(), file.body().setWordsFromHere());
    }
}
