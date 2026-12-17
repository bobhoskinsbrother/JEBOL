package org.jebol.ios;

import org.jebol.adapter.host.DrawingJson;
import org.jebol.application.DefaultFont;
import org.jebol.application.OneSurfaceScreen;
import org.jebol.domain.host.FilePort;
import org.jebol.domain.host.WindowHistory;
import org.jebol.domain.render.DrawingCommand;
import org.jebol.domain.render.TextMeasurement;

import java.util.List;

final class BridgeViewer implements OneSurfaceScreen.Viewer {

    private final int[] reportedSize = new int[2];
    private int reportSeen;
    private OneSurfaceScreen screen;

    private BridgeViewer() {
    }

    static OneSurfaceScreen showOn(FilePort carriedFiles) {
        BridgeViewer viewer = new BridgeViewer();
        viewer.screen = OneSurfaceScreen.showTo(viewer, new WindowHistory(), carriedFiles);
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
    public void takePostedLines() {
        int report = NativeBridge.viewport(reportedSize);
        if (report != reportSeen) {
            reportSeen = report;
            screen.measure(reportedSize[0], reportedSize[1]);
        }
    }
}
