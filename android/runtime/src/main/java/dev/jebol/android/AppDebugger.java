package dev.jebol.android;

import dev.jebol.application.Extension;
import dev.jebol.application.Interpreter;
import dev.jebol.application.ScriptOutcome;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

public interface AppDebugger extends AutoCloseable {

    Extension breakpointWord();

    void runBegins(Interpreter interpreter, int start);

    void runPrinted(String text);

    void runEnded(ScriptOutcome outcome);

    @Override
    void close();

    interface Maker {

        AppDebugger make(DebuggedActivity activity) throws IOException;
    }

    interface DebuggedActivity {

        String identity();

        List<String> namesOfFolderOnComputer();

        Optional<String> readText(String name);

        void end();

        void say(String line);
    }
}
