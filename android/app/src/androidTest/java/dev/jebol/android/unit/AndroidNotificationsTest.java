package dev.jebol.android.unit;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.service.notification.StatusBarNotification;

import androidx.test.platform.app.InstrumentationRegistry;

import dev.jebol.adapter.android.AndroidNotifications;
import dev.jebol.android.ShownNotifications;
import dev.jebol.domain.host.Notification;
import dev.jebol.domain.host.NotificationAnswers;
import dev.jebol.domain.value.Lists;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static android.app.Notification.EXTRA_TEXT;
import static android.app.Notification.EXTRA_TITLE;
import static org.assertj.core.api.Assertions.assertThat;

class AndroidNotificationsTest {

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final NotificationManager manager = context.getSystemService(NotificationManager.class);
    private final List<String> heard = new ArrayList<>();
    private final AndroidNotifications notifications = new AndroidNotifications(context, Optional.empty(),
            () -> new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName()));

    @BeforeAll
    static void listen() throws InterruptedException {
        ShownNotifications.startListening();
    }

    @AfterAll
    static void stopListening() {
        ShownNotifications.stopListening();
    }

    @BeforeEach
    void allowNotifications() {
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(context.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
    }

    @AfterEach
    void takeEverythingBack() throws InterruptedException {
        manager.cancelAll();
        shownOnceTagged();
    }

    private List<StatusBarNotification> shownOnceTagged(String... tags) throws InterruptedException {
        Set<String> awaited = Set.of(tags);
        return ofThisTest(ShownNotifications.awaitUntil(active -> ofThisTest(active).stream()
                .map(StatusBarNotification::getTag)
                .collect(Collectors.toSet())
                .equals(awaited)));
    }

    private static List<StatusBarNotification> ofThisTest(List<StatusBarNotification> active) {
        return active.stream()
                .filter(each -> each.getTag() != null && each.getTag().startsWith("t")).collect(Lists.snapshot());
    }

    private NotificationAnswers recording() {
        return new NotificationAnswers() {
            @Override
            public void clicked(String key) {
                heard.add("clicked " + key);
            }

            @Override
            public void dismissed(String key) {
                heard.add("dismissed " + key);
            }
        };
    }

    @Test
    @DisplayName("show posts it under its key, with the title and body")
    void showPostsIt() throws InterruptedException {
        notifications.show(new Notification("tinbox", "New message", Optional.of("From Ada")));

        assertThat(shownOnceTagged("tinbox")).singleElement().satisfies(posted -> {
            assertThat(posted.getTag()).isEqualTo("tinbox");
            assertThat(posted.getNotification().extras.getString(EXTRA_TITLE)).isEqualTo("New message");
            assertThat(posted.getNotification().extras.getString(EXTRA_TEXT)).isEqualTo("From Ada");
        });
    }

    @Test
    @DisplayName("it is shown with the app's one-colour icon, whose shape is still seen when Android fills it with a single colour")
    void showsTheOneColourIcon() throws InterruptedException {
        notifications.show(new Notification("tinbox", "New message", Optional.empty()));

        Drawable icon = shownOnceTagged("tinbox").get(0).getNotification().getSmallIcon().loadDrawable(context);
        Bitmap drawn = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, 96, 96);
        icon.draw(new Canvas(drawn));

        assertThat(Color.alpha(drawn.getPixel(48, 48))).as("the dot").isEqualTo(255);
        assertThat(Color.alpha(drawn.getPixel(48 + 19, 48))).as("the gap").isZero();
        assertThat(Color.alpha(drawn.getPixel(48 + 29, 48))).as("the ring").isEqualTo(255);
        assertThat(Color.alpha(drawn.getPixel(48 + 42, 48))).as("round the ring").isZero();
    }

    @Test
    @DisplayName("the same key replaces what was shown, and takeBack removes it")
    void theSameKeyReplacesAndTakeBackRemoves() throws InterruptedException {
        notifications.show(new Notification("tinbox", "One", Optional.empty()));
        notifications.show(new Notification("tinbox", "Two", Optional.empty()));
        notifications.show(new Notification("tother", "Three", Optional.empty()));
        assertThat(shownOnceTagged("tinbox", "tother")).extracting(StatusBarNotification::getTag)
                .containsExactlyInAnyOrder("tinbox", "tother");

        notifications.takeBack("tinbox");

        assertThat(shownOnceTagged("tother")).extracting(StatusBarNotification::getTag).containsExactly("tother");
    }

    @Test
    @DisplayName("the intent a click opens carries the key, and taking it from the intent tells whoever hears")
    void aClickIsTakenFromTheIntent() {
        notifications.hear(recording());

        Optional<String> taken = AndroidNotifications.takeClickFrom(
                new Intent().putExtra(AndroidNotifications.CLICKED_EXTRA, "tinbox"));

        assertThat(taken).contains("tinbox");
        assertThat(heard).containsExactly("clicked tinbox");
    }

    @Test
    @DisplayName("an intent that is not a click is not taken, and a click is taken from its intent once")
    void aClickIsTakenOnce() {
        notifications.hear(recording());
        Intent clicked = new Intent().putExtra(AndroidNotifications.CLICKED_EXTRA, "tinbox");

        AndroidNotifications.takeClickFrom(clicked);

        assertThat(AndroidNotifications.takeClickFrom(clicked)).isEmpty();
        assertThat(AndroidNotifications.takeClickFrom(new Intent())).isEmpty();
        assertThat(heard).containsExactly("clicked tinbox");
    }
}
