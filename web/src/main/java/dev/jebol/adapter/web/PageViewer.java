package dev.jebol.adapter.web;

import dev.jebol.application.OneSurfaceScreen;
import dev.jebol.domain.host.HistoryEntry;
import dev.jebol.domain.host.ScreenCursor;

public interface PageViewer extends OneSurfaceScreen.Viewer {

    @Override
    default void useCursor(ScreenCursor cursor) {
        useCursor(new CursorMessage(cursor).write());
    }

    default void useCursor(String message) {
    }

    default void changeHistory(String move, HistoryEntry entry) {
    }

    default void guardLeaving(boolean unsavedWork) {
    }
}
