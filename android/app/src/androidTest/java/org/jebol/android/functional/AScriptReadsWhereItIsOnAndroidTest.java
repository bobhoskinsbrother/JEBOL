package org.jebol.android.functional;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.jebol.adapter.android.AndroidHost;
import org.jebol.adapter.android.AndroidLocation;
import org.jebol.android.AppSession;
import org.jebol.android.fixtures.TestLocationProviders;
import org.jebol.application.Interpreter;
import org.jebol.application.ListedFiles;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class AScriptReadsWhereItIsOnAndroidTest {

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final TestLocationProviders providers = TestLocationProviders.takeOver();
    private final Interpreter interpreter = Interpreter.createOn(
            AndroidHost.appPorts(context, ListedFiles.of(List.of(), name -> new byte[0]), () -> true,
                    AppSession.appBounds())
                    .withLocation(new AndroidLocation(context, Optional.empty())),
            new PrintedOutput(), AppSession.appBounds());

    @AfterEach
    void giveTheDeviceItsProvidersBack() {
        providers.close();
    }

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("read location://fine answers an object with the position, its time and precision fine")
    void readsFine() {
        providers.placeAt(52.5163, 13.3777, 34.0);

        assertThat(run("""
                here: read location://fine
                reduce [here/latitude here/longitude here/accuracy here/altitude date? here/time here/precision]"""))
                .isEqualTo("[52.5163 13.3777 12.5 34.0 #(true) fine]");
    }

    @Test
    @DisplayName("read location:coarse says coarse")
    void readsCoarse() {
        providers.placeAt(52.5163, 13.3777, 34.0);

        assertThat(run("get in read location:coarse 'precision")).isEqualTo("coarse");
    }

    @Test
    @DisplayName("location switched off is no-service, saying location is off")
    void offIsNoService() {
        providers.switchLocation(false);

        assertThat(run("""
                e: try [read location://]
                reduce [e/id e/arg1 = {location} not none? find form e {location is off}]"""))
                .isEqualTo("[no-service #(true) #(true)]");
    }

    @Test
    @DisplayName("no position within the port's timeout is the timeout error")
    void timesOut() {
        assertThat(run("""
                e: try [read make port! [scheme: 'location timeout: 1]]
                e/id""")).isEqualTo("timeout");
    }

    @Test
    @DisplayName("an open port hears a move, the position in port/data, and close stops it")
    void hearsAMove() {
        run("""
                p: open location://fine
                p/awake: func [event] [event/type = 'read]""");

        providers.placeAt(48.8584, 2.2945, 35.0);

        assertThat(run("""
                wait [p 10]
                lat: p/data/latitude
                close p
                reduce [lat open? p]""")).isEqualTo("[48.8584 #(false)]");
    }
}
