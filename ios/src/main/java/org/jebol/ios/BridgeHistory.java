package org.jebol.ios;

import org.jebol.domain.host.HistoryEntry;
import org.jebol.domain.host.Navigation;
import org.jebol.domain.host.NavigationPort;

final class BridgeHistory implements NavigationPort {

    @Override
    public void push(HistoryEntry entry) {
        NativeBridge.place(entry.address());
    }

    @Override
    public void replace(HistoryEntry entry) {
        NativeBridge.place(entry.address());
    }

    @Override
    public void back(HistoryEntry target, Navigation arrivals) {
        arrive(target, arrivals);
    }

    @Override
    public void forward(HistoryEntry target, Navigation arrivals) {
        arrive(target, arrivals);
    }

    @Override
    public void guardLeaving(boolean unsavedWork) {
    }

    private static void arrive(HistoryEntry target, Navigation arrivals) {
        NativeBridge.place(target.address());
        arrivals.reportArrival(target.index(), target.address());
    }
}
