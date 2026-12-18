package org.jebol.ios;

import org.jebol.adapter.host.DrawingJson;
import org.jebol.application.DefaultFont;
import org.jebol.application.OneSurfaceScreen;
import org.jebol.domain.host.FilePort;
import org.jebol.domain.host.ImagePort;
import org.jebol.domain.render.DrawingCommand;
import org.jebol.domain.render.TextMeasurement;

import java.util.List;
import java.util.Optional;

final class BridgeViewer implements OneSurfaceScreen.Viewer {

    private static final int TYPING_TAKEN = 1;
    private static final int TYPING_RELEASED = 0;
    private static final int CHANNELS = 4;
    private static final long LARGEST_OFFSCREEN_OCTETS = 64L * 1024 * 1024;

    private final int[] reportedSize = new int[2];
    private int reportSeen;
    private OneSurfaceScreen screen;

    private BridgeViewer() {
    }

    static OneSurfaceScreen showOn(FilePort carriedFiles, String resumePlace) {
        BridgeViewer viewer = new BridgeViewer();
        viewer.screen = OneSurfaceScreen.showTo(viewer, new BridgeHistory(), carriedFiles);
        if (!resumePlace.isEmpty()) {
            viewer.screen.navigation().reportStart(0, resumePlace);
            NativeBridge.place(resumePlace);
        }
        viewer.takePostedLines();
        return viewer.screen;
    }

    @Override
    public boolean isConnected() {
        takePostedLines();
        return reportedSize[0] > 0 && reportedSize[1] > 0;
    }

    @Override
    public void paint(List<DrawingCommand> painting) {
        NativeBridge.draw(DrawingJson.write(painting,
                (int) Math.round(screen.viewport().x()), (int) Math.round(screen.viewport().y())));
    }

    @Override
    public TextMeasurement textMeasurement(DefaultFont carried) {
        return carried.measurement();
    }

    @Override
    public Optional<ImagePort.Pixels> paintOffscreen(List<DrawingCommand> painting, int wide, int high) {
        if (wide <= 0 || high <= 0) {
            return Optional.of(new ImagePort.Pixels(Math.max(0, wide), Math.max(0, high), new byte[0]));
        }
        long octets = (long) wide * high * CHANNELS;
        if (octets > LARGEST_OFFSCREEN_OCTETS) {
            return Optional.empty();
        }
        byte[] rgba = new byte[(int) octets];
        return NativeBridge.paintOffscreen(DrawingJson.write(painting, wide, high), wide, high, rgba)
                ? Optional.of(new ImagePort.Pixels(wide, high, rgba))
                : Optional.empty();
    }

    @Override
    public void takeTyping(String heading) {
        NativeBridge.typing(TYPING_TAKEN);
    }

    @Override
    public void releaseTyping() {
        NativeBridge.typing(TYPING_RELEASED);
    }

    @Override
    public void takePostedLines() {
        int report = NativeBridge.viewport(reportedSize);
        if (report != reportSeen) {
            reportSeen = report;
            screen.measure(reportedSize[0], reportedSize[1]);
        }
        for (String line = NativeBridge.takeInput(); line != null; line = NativeBridge.takeInput()) {
            BridgeInput.deliver(line, screen);
        }
    }
}
