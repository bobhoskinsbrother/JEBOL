package org.jebol.android.functional;

import android.Manifest;
import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.jebol.adapter.android.AndroidCamera;
import org.jebol.adapter.android.AndroidHost;
import org.jebol.android.AppSession;
import org.jebol.application.Interpreter;
import org.jebol.application.ListedFiles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class AScriptUsesTheCameraOnAndroidTest {

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final Interpreter interpreter = Interpreter.createOn(
            AndroidHost.appPorts(context, ListedFiles.of(List.of(), name -> new byte[0]), () -> true,
                    AppSession.appBounds())
                    .withCamera(new AndroidCamera(context, Optional.empty())),
            new PrintedOutput(), AppSession.appBounds());

    @BeforeEach
    void allowTheCamera() {
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(context.getPackageName(), Manifest.permission.CAMERA);
    }

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("query lists the emulator's back and front cameras, the back first")
    void listsTheCameras() {
        assertThat(run("""
                cams: query camera:// 'devices
                reduce [length? cams cams/1/id cams/1/facing cams/2/facing]"""))
                .isEqualTo("[2 1 back front]");
    }

    @Test
    @DisplayName("read camera://front answers one image at the size asked for")
    void readsTheFront() {
        assertThat(run("""
                shot: read [scheme: 'camera host: "front" size: 640x480]
                reduce [image? shot shot/size]"""))
                .isEqualTo("[#(true) 640x480]");
    }

    @Test
    @DisplayName("an open port hears frames as read events and copy takes the newest")
    void streams() {
        assertThat(run("""
                frames: 0
                cam: open camera://
                cam/awake: func [event] [if event/type = 'read [frames: frames + 1] frames >= 3]
                wait [cam 20]
                shot: copy cam
                given: query cam 'size
                close cam
                reduce [frames >= 3 shot/size = given open? cam]"""))
                .isEqualTo("[#(true) #(true) #(false)]");
    }
}
