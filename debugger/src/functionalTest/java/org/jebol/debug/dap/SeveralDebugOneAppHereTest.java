package org.jebol.debug.dap;

import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.application.PlatformUnderTest;
import org.jebol.debug.Debugger;
import org.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SeveralDebugOneAppHereTest extends SeveralDebugOneApp {

    private final Debugger debugger = new Debugger(files);
    private final FollowedRuns runs = new FollowedRuns();
    private final Interpreter interpreter = Interpreter.createOn(PlatformUnderTest.current().ports(),
            OutputPort.discard(), Bounds.standard().withoutTimeLimit());
    private boolean endsWithItsEditors;

    private final class AppHere implements ConnectedEditors.RunningApp {

        @Override
        public RunningCopy checkFiles(RunFollower follower) {
            return runs.describe(follower, List.of(), true);
        }

        @Override
        public void forgetFollower(RunFollower follower) {
            runs.forgetFollower(follower);
        }

        @Override
        public void startAgain() {
        }

        @Override
        public void end() {
            askedOfApp.add("end");
        }

        @Override
        public boolean endsWithItsEditors() {
            return endsWithItsEditors;
        }
    }

    @Override
    ConnectedEditors listenForEditors() {
        return new ConnectedEditors(debugger, files, new AppHere(), askedOfApp::add);
    }

    @Override
    void startApp() {
        String source = files.read(OneFile.PATH).orElseThrow();
        runs.began();
        new Thread(() -> {
            debugger.watch(interpreter);
            interpreter.runScript(source, OneFile.PATH);
            runs.ended("The app has ended.");
        }).start();
    }

    @Override
    void closeApp() {
        interpreter.close();
    }

    @Test
    @DisplayName("an app that ends with its editors ends when the last of them leaves")
    void endsWithTheLast() throws Exception {
        endsWithItsEditors = true;

        model().leave(false);
        model().awaitConnectionEnded();
        assertThat(askedOfApp).isEmpty();
        window().leave(false);

        assertThat(askedOfApp.take()).isEqualTo("end");
    }
}
