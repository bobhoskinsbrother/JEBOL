package dev.jebol.adapter.host;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Frame;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.InvocationTargetException;
import java.time.Duration;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("opens-a-real-window")
@Execution(ExecutionMode.SAME_THREAD)
@Timeout(120)
class AWindowIsDrawnAsItWasLastShownEndToEndTest {

    private static final String TITLE = "JEBOL drawing what was shown";
    private static final int ACROSS = 60;
    private static final int DOWN = 40;

    private static final String OPEN_A_RED_WINDOW = """
            system/view/screen-gob: any [system/view/screen-gob make gob! []]
            drawing: make gob! [size: 120x80]
            drawing/draw: reduce ['pen false 'fill-pen 255.0.0 'box 0x0 120x80]
            win: view/no-wait/options make gob! [size: 120x80] [title: "%s"]
            append win drawing
            show win""".formatted(TITLE);

    private Interpreter interpreter;

    @AfterEach
    void closeTheWindow() {
        if (interpreter != null) {
            run("unview win");
        }
    }

    @Test
    @DisplayName("a window drawn again while a script is changing it shows what was last shown, and the change once it is shown")
    void drawsWhatWasLastShown() {
        interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(DesktopScreen.onThisMachine(new ClasspathFiles())),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(100)));
        run(OPEN_A_RED_WINDOW);
        assertThat(colourDrawnAgain()).isEqualTo(Color.RED);

        run("clear drawing/draw");
        assertThat(colourDrawnAgain()).isEqualTo(Color.RED);

        run("append drawing/draw reduce ['pen false 'fill-pen 0.0.255 'box 0x0 120x80]");
        assertThat(colourDrawnAgain()).isEqualTo(Color.RED);

        run("show win");
        assertThat(colourDrawnAgain()).isEqualTo(Color.BLUE);
    }

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static Color colourDrawnAgain() {
        BufferedImage drawn = new BufferedImage(120, 80, BufferedImage.TYPE_INT_RGB);
        onTheToolkit(() -> {
            Graphics2D onto = drawn.createGraphics();
            findTheFrame().getContentPane().paint(onto);
            onto.dispose();
        });
        return new Color(drawn.getRGB(ACROSS, DOWN));
    }

    private static JFrame findTheFrame() {
        return Arrays.stream(Frame.getFrames())
                .filter(JFrame.class::isInstance)
                .map(JFrame.class::cast)
                .filter(each -> TITLE.equals(each.getTitle()) && each.isDisplayable())
                .findFirst()
                .orElseThrow();
    }

    private static void onTheToolkit(Runnable work) {
        try {
            SwingUtilities.invokeAndWait(work);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(stopped);
        } catch (InvocationTargetException failed) {
            throw new IllegalStateException(failed.getCause());
        }
    }
}
