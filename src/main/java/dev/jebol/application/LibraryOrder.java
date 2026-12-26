package dev.jebol.application;

import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.TextLines;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class LibraryOrder {

    private static final String GROUP_MARKER = "->";

    private LibraryOrder() {
    }

    static List<String> arrange(String coreOrder, List<OptionalLibraryFile> optional) {
        List<String> entries = new ArrayList<>(listEntries(coreOrder));
        refuseWhatCoreLoads(optional, listFileNames(entries));
        List<OptionalLibraryFile> waiting = optional.stream()
                .sorted(Comparator.comparing(OptionalLibraryFile::fileName).reversed())
                .collect(Lists.snapshot());
        while (!waiting.isEmpty()) {
            waiting = placeThoseWhosePlaceIsKnown(waiting, entries);
        }
        return List.copyOf(entries);
    }

    private static List<OptionalLibraryFile> placeThoseWhosePlaceIsKnown(
            List<OptionalLibraryFile> waiting, List<String> entries) {
        List<String> placed = listFileNames(entries);
        List<OptionalLibraryFile> stillWaiting = new ArrayList<>();
        for (OptionalLibraryFile file : waiting) {
            if (placed.contains(file.loadsAfter())) {
                int before = listFileNames(entries).indexOf(file.loadsAfter());
                entries.add(before + 1, file.fileName() + groupIn(entries.get(before)));
            } else {
                stillWaiting.add(file);
            }
        }
        if (stillWaiting.size() == waiting.size()) {
            OptionalLibraryFile lost = waiting.get(0);
            throw new IllegalStateException(
                    lost.fileName() + " loads after " + lost.loadsAfter() + ", which this build does not load");
        }
        return stillWaiting;
    }

    static String fileNameIn(String entry) {
        int marker = entry.indexOf(GROUP_MARKER);
        return marker < 0 ? entry : entry.substring(0, marker).strip();
    }

    private static String groupIn(String entry) {
        int marker = entry.indexOf(GROUP_MARKER);
        return marker < 0 ? "" : " " + entry.substring(marker);
    }

    private static List<String> listEntries(String order) {
        return TextLines.of(order).stream()
                .map(String::strip)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .collect(Lists.snapshot());
    }

    private static List<String> listFileNames(List<String> entries) {
        return entries.stream().map(LibraryOrder::fileNameIn).collect(Lists.snapshot());
    }

    private static void refuseWhatCoreLoads(List<OptionalLibraryFile> optional, List<String> coreFiles) {
        for (OptionalLibraryFile file : optional) {
            if (coreFiles.contains(file.fileName())) {
                throw new IllegalStateException(file.fileName() + " is optional, and the core loads it already");
            }
        }
    }
}
