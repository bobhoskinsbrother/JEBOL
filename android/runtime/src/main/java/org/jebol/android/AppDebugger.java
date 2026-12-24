package org.jebol.android;

import org.jebol.application.Extension;
import org.jebol.application.Interpreter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

public interface AppDebugger extends AutoCloseable {

    Extension breakpointWord();

    void watch(Interpreter interpreter);

    @Override
    void close();

    interface Maker {

        AppDebugger make(DebuggedActivity activity) throws IOException;
    }

    interface DebuggedActivity {

        String identity();

        List<String> namesOfFolderOnComputer();

        Optional<String> readText(String name);

        void startAgain();

        void end();

        void say(String line);
    }
}
