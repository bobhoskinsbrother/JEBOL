package org.jebol.android.unit;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;

import org.jebol.android.AppDebugger;
import org.jebol.android.debugging.DebuggerOnPhone;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(60)
class OnlyAdbReachesTheDebuggerOfThisAppTest {

    private static final String IDENTITY = "org.jebol.test.debugged";

    private final List<String> said = new CopyOnWriteArrayList<>();

    private AppDebugger open() throws IOException {
        return new DebuggerOnPhone.Maker().make(new AppDebugger.DebuggedActivity() {
            @Override
            public String identity() {
                return IDENTITY;
            }

            @Override
            public List<String> namesOfFolderOnComputer() {
                return List.of("/home/ann/notes");
            }

            @Override
            public Optional<String> readText(String name) {
                return Optional.empty();
            }

            @Override
            public void startAgain() {
                said.add("started again");
            }

            @Override
            public void end() {
                said.add("ended");
            }

            @Override
            public void say(String line) {
                said.add(line);
            }
        });
    }

    private static LocalSocket connect() throws IOException {
        LocalSocket socket = new LocalSocket();
        socket.connect(new LocalSocketAddress("jebol-debug-" + IDENTITY));
        return socket;
    }

    @Test
    @DisplayName("an app on the phone that connects is turned away without a word, each time it tries")
    void turnsAnAppAway() throws IOException {
        try (AppDebugger debugger = open()) {
            for (int attempt = 0; attempt < 3; attempt++) {
                try (LocalSocket socket = connect()) {
                    assertThat(socket.getInputStream().read()).isEqualTo(-1);
                }
            }
        }
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("a debugger that is closed no longer listens, and another can take its place at once")
    void letsAnotherTakeItsPlace() throws IOException {
        for (int time = 0; time < 20; time++) {
            open().close();
        }
        assertThatThrownBy(OnlyAdbReachesTheDebuggerOfThisAppTest::connect).isInstanceOf(IOException.class);
        assertThat(said).isEmpty();
    }
}
