package org.jebol.android.endtoend;

import androidx.test.uiautomator.By;
import androidx.test.uiautomator.Until;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AScriptInTheAppEndToEndTest {

    private static final Duration PATIENCE = Duration.ofSeconds(30);

    private static final Duration A_MOMENT_TO_LEAVE_IN = Duration.ofSeconds(3);

    private static final String A_FACE_THAT_HEARS_TAPS = """
            window: view/no-wait make gob! [size: 300x200 color: 200.40.40]
            window/offset: 10x150
            show system/view/screen-gob
            handle-events [
                name: 'taps
                priority: 100
                handler: func [event] [
                    if event/type = 'up [print rejoin ["up-at " event/offset]]
                    if event/type = 'key [print rejoin ["key " to integer! event/key]]
                    if event/type = 'resize [print rejoin ["resize " event/offset]]
                    if find [minimize restore] event/type [print form event/type]
                    none
                ]
            ]
            print "ready"
            do-events
            """;

    private static final String A_FIELD_THAT_SAYS_WHAT_IS_SELECTED = """
            w: view/no-wait [words: field 300x24 "hello world"]
            walk: func [gob] [
                foreach sub any [gob/pane []] [
                    if all [object? sub/data 'words = select sub/data 'name] [words: sub/data]
                    walk sub
                ]
            ]
            walk w
            shown: first words/gob/pane
            world-at: second map-gob-offset/reverse shown
                1x8 + caret-to-offset shown back tail shown/text at words/facets/text-edit 9
            selected: does [
                any [all [words/state/mark-head copy/part words/state/mark-head words/state/mark-tail] "nothing"]
            ]
            caret: does [either words/state/cursor [index? words/state/cursor] [0]]
            loop 4 [wait [gui-event-port 0]]
            print rejoin ["world-at " w/offset + world-at]
            was: none
            forever [
                wait [gui-event-port 0:00:00.1]
                now-selected: rejoin [selected " at " caret]
                if now-selected <> was [was: now-selected  print rejoin ["selected " now-selected]]
            ]
            """;

    @Test
    @DisplayName("the app's RECYCLE gives back the space for a binary the script has finished with")
    void recycleReleasesDiscardedBinary() {
        TheApp app = TheApp.launchedAfresh("""
                recycle
                held: make binary! 5000000
                held: none
                print ["released" recycle >= 5000000]
                """);

        assertThat(app.waitForLineStarting("released", PATIENCE)).isEqualTo("released true");
    }

    @Test
    @DisplayName("a double tap on a field's word selects the word, as Android's own text fields do")
    void aDoubleTapSelectsAWord() {
        TheApp app = TheApp.runningScript(A_FIELD_THAT_SAYS_WHAT_IS_SELECTED);
        int[] world = app.readPairAfter(app.waitForLineStarting("world-at ", PATIENCE), "world-at ");

        app.doubleTapAt(world);

        assertThat(app.waitForLineStarting("selected world", PATIENCE)).startsWith("selected world at ");
    }

    @Test
    @DisplayName("a long press on a field's word selects it, and the menu's Copy puts it on the clipboard")
    void aLongPressCopiesAWord() {
        TheApp app = TheApp.runningScript("""
                write clipboard:// ""
                w: view/no-wait [words: field 300x24 "hello world" box 300x150]
                walk: func [gob] [
                    foreach sub any [gob/pane []] [
                        if all [object? sub/data 'words = select sub/data 'name] [words: sub/data]
                        walk sub
                    ]
                ]
                walk w
                shown: first words/gob/pane
                world-at: second map-gob-offset/reverse shown
                    1x8 + caret-to-offset shown back tail shown/text at words/facets/text-edit 9
                loop 4 [wait [gui-event-port 0]]
                print rejoin ["world-at " w/offset + world-at]
                menu-shown: false
                copied: ""
                forever [
                    wait [gui-event-port 0:00:00.1]
                    if all [not menu-shown block? touch-selection/menu-places not empty? touch-selection/menu-places] [
                        menu-shown: true
                        print rejoin ["copy-at " touch-menu-place 'copy]
                    ]
                    held: attempt [read clipboard://]
                    if all [string? held held <> copied] [copied: held  print rejoin ["clipboard " held]]
                ]
                """);
        int[] world = app.readPairAfter(app.waitForLineStarting("world-at ", PATIENCE), "world-at ");

        app.longPressAt(world);
        int[] copy = app.readPairAfter(app.waitForLineStarting("copy-at ", PATIENCE), "copy-at ");
        app.tapAt(copy);

        assertThat(app.waitForLineStarting("clipboard ", PATIENCE)).isEqualTo("clipboard world");
    }

    @Test
    @DisplayName("two fingers moving up together scroll a window taller than the screen")
    void twoFingersScrollATallWindow() {
        TheApp app = TheApp.runningScript("""
                w: view/no-wait [box 300x700 box 300x700 box 300x700]
                loop 4 [wait [gui-event-port 0]]
                was: w/1/offset/y
                print rejoin ["middle-at " w/offset + (w/size / 2)]
                until [
                    wait [gui-event-port 0:00:00.1]
                    w/1/offset/y <> was
                ]
                print rejoin ["scrolled-by " was - w/1/offset/y]
                """);
        int[] middle = app.readPairAfter(app.waitForLineStarting("middle-at ", PATIENCE), "middle-at ");

        app.twoFingersMoveDown(new int[] {middle[0] - 50, middle[1] + 100}, new int[] {middle[0] + 50, middle[1] + 100}, -200);

        assertThat(app.waitForLineStarting("scrolled-by ", PATIENCE)).doesNotStartWith("scrolled-by -");
    }

    @Test
    @DisplayName("two fingers drawn apart on a face that takes on-zoom zoom it by the change in their distance")
    void twoFingersDrawnApartZoom() {
        TheApp app = TheApp.runningScript("""
                load-gui
                stylize [zoomer: box [actors: [on-zoom: [set 'zoomed zoomed * arg/data  set 'how arg/flags]]]]
                zoomed: 1.0  how: none
                w: view/no-wait [z: zoomer 300x300]
                loop 4 [wait [gui-event-port 0]]
                print rejoin ["middle-at " w/offset + (w/size / 2)]
                until [
                    wait [gui-event-port 0:00:00.1]
                    zoomed >= 2.0
                ]
                print rejoin ["zoomed-past-twice " mold how]
                """);
        int[] middle = app.readPairAfter(app.waitForLineStarting("middle-at ", PATIENCE), "middle-at ");

        app.twoFingersMoveApart(middle, 80, 200);

        assertThat(app.waitForLineStarting("zoomed-past-twice ", PATIENCE)).isEqualTo("zoomed-past-twice [touch]");
    }

    @Test
    @DisplayName("a single tap on a field's word places the caret there and selects nothing")
    void aSingleTapPlacesTheCaret() {
        TheApp app = TheApp.runningScript(A_FIELD_THAT_SAYS_WHAT_IS_SELECTED);
        int[] world = app.readPairAfter(app.waitForLineStarting("world-at ", PATIENCE), "world-at ");

        app.tapAt(world);

        assertThat(app.waitForLineStarting("selected nothing at 9", PATIENCE)).isEqualTo("selected nothing at 9");
        assertThat(app.printed()).noneMatch(line -> line.startsWith("selected world"));
    }

    @Test
    @DisplayName("what a script prints is a line in logcat under the tag jebol")
    void printsToLogcat() {
        TheApp app = TheApp.runningScript("""
                print "hello, logcat"
                prin "held "
                print "until it ends"
                """);

        assertThat(app.waitForLineStarting("hello, logcat", PATIENCE)).isEqualTo("hello, logcat");
        assertThat(app.waitForLineStarting("held", PATIENCE)).isEqualTo("held until it ends");
    }

    @Test
    @DisplayName("QUIT leaves the app, and nothing is logged as an error")
    void quitLeavesTheApp() {
        TheApp app = TheApp.runningScript("""
                window: view/no-wait make gob! [size: 300x200 color: 40.200.40]
                window/offset: 10x150
                show system/view/screen-gob
                tapped: false
                handle-events [
                    name: 'taps
                    priority: 100
                    handler: func [event] [
                        if event/type = 'up [tapped: true]
                        none
                    ]
                ]
                print "ready"
                until [wait [system/ports/event 0:00:00.1] tapped]
                quit
                """);
        app.waitForLineStarting("ready", PATIENCE);

        app.tapAt(new int[] {110, 200});
        app.device().wait(Until.gone(By.pkg(TheApp.PACKAGE).depth(0)), PATIENCE.toMillis());

        assertThat(app.isInFront()).isFalse();
        assertThat(app.printedAsErrors()).isEmpty();
    }

    @Test
    @DisplayName("a script that runs to its end leaves its window showing")
    void aScriptThatEndsStays() {
        TheApp app = TheApp.runningScript("""
                view/no-wait make gob! [size: 300x200 color: 40.40.200]
                print "ended"
                """);
        app.waitForLineStarting("ended", PATIENCE);

        boolean left = app.device().wait(Until.gone(By.pkg(TheApp.PACKAGE).depth(0)), A_MOMENT_TO_LEAVE_IN.toMillis());

        assertThat(left).isFalse();
        assertThat(app.isInFront()).isTrue();
        assertThat(app.printedAsErrors()).isEmpty();
    }

    @Test
    @DisplayName("a tap on a face reaches its handler at its place in the window, in dp")
    void aTapClicksAFace() {
        TheApp app = TheApp.runningScript(A_FACE_THAT_HEARS_TAPS);
        app.waitForLineStarting("ready", PATIENCE);

        app.tapAt(new int[] {110, 200});

        assertThat(app.waitForLineStarting("up-at", PATIENCE)).isEqualTo("up-at 100x50");
    }

    @Test
    @DisplayName("a window placed past the screen's right edge is shown against it, and a tap counts from where it is shown")
    void aTapClicksAWindowMovedOnToTheScreen() {
        TheApp app = TheApp.runningScript("""
                window: view/no-wait make gob! [size: 300x200 color: 40.200.200]
                window/offset: 5000x150
                show system/view/screen-gob
                handle-events [
                    name: 'taps
                    priority: 100
                    handler: func [event] [
                        if event/type = 'up [print rejoin ["up-at " event/offset]]
                        none
                    ]
                ]
                print rejoin ["ready " to integer! system/view/screen-gob/size/x]
                do-events
                """);
        int screenWide = Integer.parseInt(app.waitForLineStarting("ready", PATIENCE).substring("ready ".length()));

        app.tapAt(new int[] {screenWide - 50, 200});

        assertThat(app.waitForLineStarting("up-at", PATIENCE)).isEqualTo("up-at 250x50");
    }

    @Test
    @DisplayName("keys typed reach the script as key events, one a character")
    void typingReachesTheScript() {
        TheApp app = TheApp.runningScript(A_FACE_THAT_HEARS_TAPS);
        app.waitForLineStarting("ready", PATIENCE);
        app.tapAt(new int[] {200, 200});

        app.typeOnKeys("hi");

        assertThat(app.waitForLineStartingOtherThan("key", "key 104", PATIENCE)).isEqualTo("key 105");
        assertThat(app.printed()).contains("key 104");
    }

    @Test
    @DisplayName("turning the device reaches the script as a resize")
    void aRotationIsAResize() {
        TheApp app = TheApp.runningScript("""
                window: view/no-wait make gob! [size: 300x200 color: 40.40.200]
                handle-events [
                    name: 'sizes
                    priority: 100
                    handler: func [event] [
                        if event/type = 'resize [print rejoin ["resize " event/offset]]
                        none
                    ]
                ]
                gui-metric/set 'maximize window
                print rejoin ["ready " system/view/screen-gob/size]
                do-events
                """);
        String upright = app.waitForLineStarting("ready", PATIENCE).substring("ready ".length());

        app.turnSideways();

        String sideways = app.waitForLineStartingOtherThan("resize", "resize " + upright, PATIENCE);
        assertThat(sideways).isNotEqualTo("resize " + upright);
        app.turnUpright();
    }

    @Test
    @DisplayName("Home, then coming back, reaches the script as minimize then restore")
    void theBackgroundIsMinimizeAndRestore() {
        TheApp app = TheApp.runningScript(A_FACE_THAT_HEARS_TAPS);
        app.waitForLineStarting("ready", PATIENCE);

        app.pressHome();
        assertThat(app.waitForLineStarting("minimize", PATIENCE)).isEqualTo("minimize");
        app.bringBack();

        assertThat(app.waitForLineStarting("restore", PATIENCE)).isEqualTo("restore");
    }
}
