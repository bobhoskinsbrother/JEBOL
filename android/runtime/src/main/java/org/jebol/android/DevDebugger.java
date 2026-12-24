package org.jebol.android;

import android.content.Intent;
import android.util.Log;

import org.jebol.adapter.android.LogcatOutput;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;

import java.io.IOException;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.ServiceLoader;

final class DevDebugger {

    private static final String FOLDERS_EXTRA = "debug-folders";
    private static final String BETWEEN_FOLDERS = "\n";
    private static final String LISTENS = "an editor can debug this app";
    private static final String HAS_NONE = "this package has no debugger in it: make it again with packageAndroid";
    private static Optional<DevDebugger> listening = Optional.empty();

    private final JebolActivity activity;
    private final AppInUse app;
    private List<String> namesOfFolder = List.of();
    private volatile Optional<AppDebugger> debugger = Optional.empty();

    DevDebugger(JebolActivity activity, AppInUse app) {
        this.activity = activity;
        this.app = app;
    }

    void listenAsAskedBy(Intent given) {
        List<String> asked = Optional.ofNullable(given.getStringExtra(FOLDERS_EXTRA))
                .map(written -> List.of(written.split(BETWEEN_FOLDERS))).orElse(List.of());
        if (debugger.isPresent() && asked.equals(namesOfFolder)) {
            return;
        }
        stop();
        if (!asked.isEmpty()) {
            listening.ifPresent(DevDebugger::stop);
            listen(asked);
        }
    }

    private void listen(List<String> asked) {
        Iterator<AppDebugger.Maker> carried =
                ServiceLoader.load(AppDebugger.Maker.class, DevDebugger.class.getClassLoader()).iterator();
        if (!carried.hasNext()) {
            Log.e(LogcatOutput.TAG, HAS_NONE);
            return;
        }
        try {
            debugger = Optional.of(carried.next().make(new ThisActivity(asked)));
            namesOfFolder = asked;
            listening = Optional.of(this);
            Log.i(LogcatOutput.TAG, LISTENS);
        } catch (IOException unopened) {
            Log.e(LogcatOutput.TAG, "no editor can debug this app: " + unopened.getMessage());
        }
    }

    void stop() {
        debugger.ifPresent(AppDebugger::close);
        debugger = Optional.empty();
        if (listening.equals(Optional.of(this))) {
            listening = Optional.empty();
        }
    }

    Bounds addWordTo(Bounds bounds) {
        return debugger.map(carried -> bounds.add(carried.breakpointWord())).orElse(bounds);
    }

    void watch(Interpreter interpreter) {
        debugger.ifPresent(carried -> carried.watch(interpreter));
    }

    private final class ThisActivity implements AppDebugger.DebuggedActivity {

        private final List<String> asked;

        private ThisActivity(List<String> asked) {
            this.asked = asked;
        }

        @Override
        public String identity() {
            return activity.getPackageName();
        }

        @Override
        public List<String> namesOfFolderOnComputer() {
            return asked;
        }

        @Override
        public Optional<String> readText(String name) {
            return app.readText(name);
        }

        @Override
        public void startAgain() {
            activity.runOnUiThread(activity::startAgain);
        }

        @Override
        public void end() {
            activity.runOnUiThread(activity::finish);
        }

        @Override
        public void say(String line) {
            Log.i(LogcatOutput.TAG, line);
        }
    }
}
