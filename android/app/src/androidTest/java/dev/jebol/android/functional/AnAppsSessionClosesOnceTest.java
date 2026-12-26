package dev.jebol.android.functional;

import android.content.Context;

import androidx.test.platform.app.InstrumentationRegistry;

import dev.jebol.adapter.android.AndroidBackground;
import dev.jebol.android.AppSession;
import dev.jebol.android.JebolView;
import dev.jebol.application.MemoryFiles;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class AnAppsSessionClosesOnceTest {

    private static AppSession openSession() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AtomicReference<JebolView> made = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> made.set(new JebolView(context)));
        return AppSession.open(made.get(), new MemoryFiles(), OutputPort.discard(), wanted -> {
        }, () -> false);
    }

    @Test
    @DisplayName("a session closed again and again ends one running app, so an alarm still reaches the other")
    void countsOneApp() {
        AppSession first = openSession();
        try (AppSession second = openSession()) {
            first.close();
            first.close();
            first.close();

            assertThat(AndroidBackground.FIRINGS.hasRunningApp()).isTrue();
            assertThat(first.interpreter().isClosed()).isTrue();
            assertThat(second.interpreter().isClosed()).isFalse();
        }
        assertThat(AndroidBackground.FIRINGS.hasRunningApp()).isFalse();
    }
}
