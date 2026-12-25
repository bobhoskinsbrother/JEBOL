package org.jebol.devtools;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public interface Programs {

    record Outcome(int status, String output) {

        public boolean failed() {
            return status != 0;
        }
    }

    Outcome run(List<String> command, Path in, Map<String, String> added);

    int runAttached(List<String> command, Path in);
}
