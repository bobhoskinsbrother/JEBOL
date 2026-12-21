package org.jebol.domain.read;

import org.jebol.domain.value.*;

import java.util.List;
import java.util.Locale;

/**
 * The {@code REBOL [...]} block at the top of a library file, read as data.
 *
 * <p>Two fields of it decide where the file's words go: {@code Type: module}
 * asks for a context of the file's own, and {@code Exports:} names the words
 * that escape from it.
 *
 * <p>Specified in {@code spec/load.allium} as LibraryFileLoad.
 */
public record LibraryFileHeader(
        String declaredType, String moduleName, List<String> exportedNames, List<String> options) {

    private static final String MODULE = "module";
    private static final String DELAY = "delay";

    public LibraryFileHeader {
        exportedNames = List.copyOf(exportedNames);
        options = List.copyOf(options);
    }

    /** The header of a file that has not got one. */
    public static LibraryFileHeader none() {
        return new LibraryFileHeader("", "", List.of(), List.of());
    }

    /**
     * Reads a header block, keeping the two fields that matter. Anything that
     * is not a set-word followed by a value is skipped rather than refused,
     * because a header is data and a loader that raised on one would take the
     * whole library with it.
     */
    public static LibraryFileHeader readFrom(Value header) {
        if (!(header instanceof AnyBlockValue fields)) {
            return none();
        }
        String declaredType = "";
        String moduleName = "";
        List<String> exported = List.of();
        List<String> options = List.of();
        List<Value> items = fields.remaining();
        for (int at = 0; at + 1 < items.size(); at++) {
            if (!(items.get(at) instanceof SetWordValue field)) {
                continue;
            }
            Value given = items.get(at + 1);
            switch (field.canonical()) {
                case "type" -> declaredType = readPlainText(given);
                case "name" -> moduleName = readPlainText(given);
                case "exports" -> exported = listWordsIn(given);
                case "options" -> options = listWordsIn(given);
                default -> { }
            }
        }
        return new LibraryFileHeader(declaredType, moduleName, exported, options);
    }

    /** Whether this file asks for a context of its own. */
    public boolean declaresModule() {
        return MODULE.equals(declaredType);
    }

    /** Whether this module waits in {@code system/modules} until something imports it. */
    public boolean asksForDelay() {
        return declaresModule() && options.contains(DELAY);
    }

    private static String readPlainText(Value given) {
        return switch (given) {
            case AnyWordValue word -> word.canonical();
            case AnyStringValue text -> text.text().toLowerCase(Locale.ROOT);
            default -> "";
        };
    }

    private static List<String> listWordsIn(Value given) {
        if (!(given instanceof AnyBlockValue listed)) {
            return List.of();
        }
        return listed.remaining().stream()
                .filter(WordValue.class::isInstance)
                .map(WordValue.class::cast)
                .map(AnyWordValue::canonical).collect(Lists.snapshot());
    }
}
