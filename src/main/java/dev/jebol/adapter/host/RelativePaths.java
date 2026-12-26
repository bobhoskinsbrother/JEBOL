package dev.jebol.adapter.host;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

final class RelativePaths {

    private static final String PARENT = "..";

    private RelativePaths() {
    }

    static Path between(Path from, Path to) {
        if (!Objects.equals(from.getRoot(), to.getRoot())) {
            throw new IllegalArgumentException("'" + to + "' is not relative to '" + from + "'");
        }
        int fromCount = from.getNameCount();
        int toCount = to.getNameCount();
        int shared = 0;
        while (shared < fromCount && shared < toCount && from.getName(shared).equals(to.getName(shared))) {
            shared++;
        }
        List<String> names = new ArrayList<>();
        for (int up = shared; up < fromCount; up++) {
            names.add(PARENT);
        }
        for (int down = shared; down < toCount; down++) {
            names.add(to.getName(down).toString());
        }
        return from.getFileSystem().getPath("", names.toArray(String[]::new));
    }
}
