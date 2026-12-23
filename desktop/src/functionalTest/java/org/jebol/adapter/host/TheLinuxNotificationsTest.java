package org.jebol.adapter.host;

import org.jebol.adapter.dbus.APrivateSessionBus;
import org.jebol.adapter.dbus.DBusConnection;
import org.jebol.adapter.dbus.DBusMessage;
import org.jebol.adapter.dbus.DBusVariant;
import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "the notifications are the Linux desktop's, over D-Bus")
class TheLinuxNotificationsTest {

    private static final String FREEDESKTOP = "org.freedesktop.Notifications";
    private static final String FREEDESKTOP_PATH = "/org/freedesktop/Notifications";
    private static final String GTK = "org.gtk.Notifications";
    private static final String GTK_PATH = "/org/gtk/Notifications";
    private static final String APP = "org.jebol.example.notes";
    private static final String APP_PATH = "/org/jebol/example/notes";
    private static final String APPLICATION = "org.freedesktop.Application";
    private static final long USER_DISMISSED = 2;
    private static final long EXPIRED = 1;

    private APrivateSessionBus bus;

    @BeforeEach
    void startBus() {
        bus = APrivateSessionBus.start();
    }

    @AfterEach
    void stopBus() {
        bus.close();
    }

    private static final class Heard implements NotificationAnswers {

        private final BlockingQueue<String> answers = new LinkedBlockingQueue<>();

        @Override
        public void clicked(String key) {
            answers.add("clicked " + key);
        }

        @Override
        public void dismissed(String key) {
            answers.add("dismissed " + key);
        }

        String next() throws InterruptedException {
            return Optional.ofNullable(answers.poll(10, TimeUnit.SECONDS)).orElse("nothing heard");
        }
    }

    private static final class AFakeService {

        private final BlockingQueue<DBusMessage> calls = new LinkedBlockingQueue<>();
        private final AtomicLong ids = new AtomicLong();
        private final DBusConnection connection;

        private AFakeService(DBusConnection connection) {
            this.connection = connection;
        }

        DBusMessage nextCall() throws InterruptedException {
            DBusMessage call = calls.poll(10, TimeUnit.SECONDS);
            assertThat(call).as("a call to the notification service").isNotNull();
            return call;
        }
    }

    private AFakeService freedesktopService() {
        return freedesktopServiceAbleTo("actions", "body");
    }

    private AFakeService freedesktopServiceAbleTo(String... abilities) {
        AFakeService service = new AFakeService(bus.connect());
        service.connection.serve(FREEDESKTOP_PATH, FREEDESKTOP, call -> {
            if (call.member().orElse("").equals("GetCapabilities")) {
                return new DBusConnection.Reply("as", List.of(List.of(abilities)));
            }
            service.calls.add(call);
            if (call.member().orElse("").equals("Notify")) {
                long replaces = (Long) call.body().get(1);
                return new DBusConnection.Reply("u", List.of(replaces != 0 ? replaces : service.ids.incrementAndGet()));
            }
            return DBusConnection.Reply.nothing();
        });
        assertThat(service.connection.takeName(FREEDESKTOP)).isTrue();
        return service;
    }

    private AFakeService gtkService() {
        AFakeService service = new AFakeService(bus.connect());
        service.connection.serve(GTK_PATH, GTK, call -> {
            service.calls.add(call);
            return DBusConnection.Reply.nothing();
        });
        assertThat(service.connection.takeName(GTK)).isTrue();
        return service;
    }

    @Nested
    @DisplayName("freedesktop's service, for a bare script or a desktop without GNOME's")
    class Freedesktop {

        private final AtomicReference<DBusConnection> notificationsBus = new AtomicReference<>();

        private FreedesktopNotifications onBus(Optional<String> desktopEntry) {
            return new FreedesktopNotifications(() -> {
                DBusConnection connected = bus.connect();
                notificationsBus.set(connected);
                return connected;
            }, "Notes", desktopEntry);
        }

        private void awaitEverySignalSoFarHandled(AFakeService service) throws InterruptedException {
            CountDownLatch handled = new CountDownLatch(1);
            notificationsBus.get().hear(FREEDESKTOP, "EverySignalSoFar", signal -> handled.countDown());
            service.connection.emit(FREEDESKTOP_PATH, FREEDESKTOP, "EverySignalSoFar", "u", List.of(0L));
            assertThat(handled.await(10, TimeUnit.SECONDS)).as("the signals before it handled").isTrue();
        }

        @Test
        @DisplayName("show is Notify with the title, the body, a default action and the desktop entry")
        void show() throws InterruptedException {
            AFakeService service = freedesktopService();
            onBus(Optional.of(APP)).show(new Notification(Notification.keyForTag("inbox"), "New message",
                    Optional.of("From Ada")));
            DBusMessage notify = service.nextCall();
            assertThat(notify.member()).contains("Notify");
            assertThat(notify.body().subList(0, 5)).containsExactly("Notes", 0L, "", "New message", "From Ada");
            assertThat(notify.body().get(5)).isEqualTo(List.of("default", "Open"));
            assertThat(notify.body().get(6)).isEqualTo(Map.of("desktop-entry", DBusVariant.ofString(APP)));
            assertThat(notify.body().get(7)).isEqualTo(-1);
        }

        @Test
        @DisplayName("a bare script names no desktop entry, and a title alone has an empty body")
        void bareScript() throws InterruptedException {
            AFakeService service = freedesktopService();
            onBus(Optional.empty()).show(new Notification(Notification.keyForUntagged(), "Backup", Optional.empty()));
            DBusMessage notify = service.nextCall();
            assertThat(notify.body().get(4)).isEqualTo("");
            assertThat(notify.body().get(6)).isEqualTo(Map.of());
        }

        @Test
        @DisplayName("a desktop that reads a body as markup is sent its characters escaped, and never the title's")
        void escapesBodyForMarkup() throws InterruptedException {
            AFakeService service = freedesktopServiceAbleTo("body", "body-markup", "body-hyperlinks");
            onBus(Optional.empty()).show(new Notification(Notification.keyForUntagged(), "a < b & c",
                    Optional.of("<a href='http://x.test'>1 < 2 & 3</a>")));
            DBusMessage notify = service.nextCall();
            assertThat(notify.body().subList(3, 5)).containsExactly("a < b & c",
                    "&lt;a href='http://x.test'&gt;1 &lt; 2 &amp; 3&lt;/a&gt;");
        }

        @Test
        @DisplayName("and one that does not is sent the body as it is written")
        void sendsPlainBodyAsWritten() throws InterruptedException {
            AFakeService service = freedesktopServiceAbleTo("body");
            onBus(Optional.empty()).show(new Notification(Notification.keyForUntagged(), "Sums",
                    Optional.of("1 < 2 & 3")));
            assertThat(service.nextCall().body().get(4)).isEqualTo("1 < 2 & 3");
        }

        @Test
        @DisplayName("a second show under the same key replaces the first, and a new key does not")
        void replaces() throws InterruptedException {
            AFakeService service = freedesktopService();
            FreedesktopNotifications notifications = onBus(Optional.empty());
            notifications.show(new Notification(Notification.keyForTag("inbox"), "One", Optional.empty()));
            notifications.show(new Notification(Notification.keyForTag("inbox"), "Two", Optional.empty()));
            notifications.show(new Notification(Notification.keyForTag("other"), "Three", Optional.empty()));
            assertThat(service.nextCall().body().get(1)).isEqualTo(0L);
            assertThat(service.nextCall().body().get(1)).isEqualTo(1L);
            assertThat(service.nextCall().body().get(1)).isEqualTo(0L);
        }

        @Test
        @DisplayName("take back is CloseNotification with the id the service gave")
        void takeBack() throws InterruptedException {
            AFakeService service = freedesktopService();
            FreedesktopNotifications notifications = onBus(Optional.empty());
            notifications.show(new Notification(Notification.keyForTag("a"), "One", Optional.empty()));
            notifications.show(new Notification(Notification.keyForTag("b"), "Two", Optional.empty()));
            notifications.takeBack(Notification.keyForTag("b"));
            service.nextCall();
            service.nextCall();
            DBusMessage close = service.nextCall();
            assertThat(close.member()).contains("CloseNotification");
            assertThat(close.body()).containsExactly(2L);
        }

        @Test
        @DisplayName("a click is ActionInvoked, and the close that follows it is not heard as a dismissal")
        void click() throws InterruptedException {
            AFakeService service = freedesktopService();
            FreedesktopNotifications notifications = onBus(Optional.empty());
            Heard heard = new Heard();
            notifications.hear(heard);
            notifications.show(new Notification(Notification.keyForTag("inbox"), "One", Optional.empty()));
            service.nextCall();
            service.connection.emit(FREEDESKTOP_PATH, FREEDESKTOP, "ActionInvoked", "us", List.of(1L, "default"));
            service.connection.emit(FREEDESKTOP_PATH, FREEDESKTOP, "NotificationClosed", "uu",
                    List.of(1L, USER_DISMISSED));
            notifications.show(new Notification(Notification.keyForTag("next"), "Two", Optional.empty()));
            service.nextCall();
            service.connection.emit(FREEDESKTOP_PATH, FREEDESKTOP, "NotificationClosed", "uu",
                    List.of(2L, USER_DISMISSED));
            assertThat(heard.next()).isEqualTo("clicked " + Notification.keyForTag("inbox"));
            assertThat(heard.next()).isEqualTo("dismissed " + Notification.keyForTag("next"));
        }

        @Test
        @DisplayName("one that expires or is taken back is not heard, and another program's is not heard")
        void unheard() throws InterruptedException {
            AFakeService service = freedesktopService();
            FreedesktopNotifications notifications = onBus(Optional.empty());
            Heard heard = new Heard();
            notifications.hear(heard);
            notifications.show(new Notification(Notification.keyForTag("a"), "One", Optional.empty()));
            service.nextCall();
            service.connection.emit(FREEDESKTOP_PATH, FREEDESKTOP, "NotificationClosed", "uu", List.of(1L, EXPIRED));
            service.connection.emit(FREEDESKTOP_PATH, FREEDESKTOP, "ActionInvoked", "us", List.of(77L, "default"));
            notifications.show(new Notification(Notification.keyForTag("b"), "Two", Optional.empty()));
            service.nextCall();
            service.connection.emit(FREEDESKTOP_PATH, FREEDESKTOP, "ActionInvoked", "us", List.of(2L, "default"));
            assertThat(heard.next()).isEqualTo("clicked " + Notification.keyForTag("b"));
        }

        @Test
        @DisplayName("a click before anything hears is held for the hearer, and a dismissal is not")
        void heldClick() throws InterruptedException {
            AFakeService service = freedesktopService();
            FreedesktopNotifications notifications = onBus(Optional.empty());
            notifications.show(new Notification(Notification.keyForTag("a"), "One", Optional.empty()));
            notifications.show(new Notification(Notification.keyForTag("b"), "Two", Optional.empty()));
            service.nextCall();
            service.nextCall();
            service.connection.emit(FREEDESKTOP_PATH, FREEDESKTOP, "NotificationClosed", "uu",
                    List.of(1L, USER_DISMISSED));
            service.connection.emit(FREEDESKTOP_PATH, FREEDESKTOP, "ActionInvoked", "us", List.of(2L, "default"));
            awaitEverySignalSoFarHandled(service);
            Heard heard = new Heard();
            notifications.hear(heard);
            assertThat(heard.next()).isEqualTo("clicked " + Notification.keyForTag("b"));
            assertThat(heard.answers).isEmpty();
        }

        @Test
        @DisplayName("a desktop with no notification service is unreachable, saying so")
        void noService() {
            assertThatThrownBy(() -> onBus(Optional.empty())
                    .show(new Notification(Notification.keyForUntagged(), "Backup", Optional.empty())))
                    .isInstanceOf(NotificationPort.Unreachable.class)
                    .hasMessageContaining("no notification service");
        }
    }

    @Nested
    @DisplayName("GNOME's own service, for a packaged app")
    class Gnome {

        @Test
        @DisplayName("show is AddNotification with the app's identity, the key as its id and the key as the click's target")
        void show() throws InterruptedException {
            AFakeService service = gtkService();
            GnomeNotifications notifications = GnomeNotifications.claim(bus.connect(), APP);
            notifications.show(new Notification(Notification.keyForTag("inbox"), "New message",
                    Optional.of("From Ada")));
            DBusMessage add = service.nextCall();
            assertThat(add.member()).contains("AddNotification");
            assertThat(add.body().subList(0, 2)).containsExactly(APP, Notification.keyForTag("inbox"));
            assertThat(add.body().get(2)).isEqualTo(Map.of(
                    "title", DBusVariant.ofString("New message"),
                    "body", DBusVariant.ofString("From Ada"),
                    "default-action", DBusVariant.ofString("app.notification-clicked"),
                    "default-action-target", DBusVariant.ofString(Notification.keyForTag("inbox"))));
        }

        @Test
        @DisplayName("a title alone sends no body, and take back is RemoveNotification")
        void titleAloneAndTakeBack() throws InterruptedException {
            AFakeService service = gtkService();
            GnomeNotifications notifications = GnomeNotifications.claim(bus.connect(), APP);
            String key = Notification.keyForUntagged();
            notifications.show(new Notification(key, "Backup", Optional.empty()));
            notifications.takeBack(key);
            assertThat(((Map<?, ?>) service.nextCall().body().get(2)).containsKey("body")).isFalse();
            DBusMessage remove = service.nextCall();
            assertThat(remove.member()).contains("RemoveNotification");
            assertThat(remove.body()).containsExactly(APP, key);
        }

        @Test
        @DisplayName("the app owns its identity on the bus, so GNOME can start it")
        void ownsItsName() {
            GnomeNotifications.claim(bus.connect(), APP);
            assertThat(bus.connect().isNameOwned(APP)).isTrue();
        }

        @Test
        @DisplayName("an app started while its last copy is still quitting takes the name when that copy goes, and hears the click")
        void takesTheNameFromTheCopyThatIsQuitting() throws InterruptedException {
            DBusConnection quitting = bus.connect();
            assertThat(quitting.takeName(APP)).isTrue();
            DBusConnection started = bus.connect();
            GnomeNotifications notifications = GnomeNotifications.claim(started, APP);
            DBusConnection shell = bus.connect();
            BlockingQueue<List<?>> owners = new LinkedBlockingQueue<>();
            shell.hear(DBusConnection.BUS_NAME, "NameOwnerChanged", change -> owners.add(change.body()));

            quitting.close();

            assertThat(owners.poll(10, TimeUnit.SECONDS)).isEqualTo(List.of(APP, quitting.uniqueName(),
                    started.uniqueName()));
            Heard heard = new Heard();
            notifications.hear(heard);
            shell.call(APP, APP_PATH, APPLICATION, "ActivateAction", "sava{sv}",
                    List.of("notification-clicked", List.of(DBusVariant.ofString(Notification.keyForTag("inbox"))),
                            Map.of()));
            assertThat(heard.next()).isEqualTo("clicked " + Notification.keyForTag("inbox"));
        }

        @Test
        @DisplayName("a click is ActivateAction on the app's own name, held until something hears it")
        void click() throws InterruptedException {
            GnomeNotifications notifications = GnomeNotifications.claim(bus.connect(), APP);
            DBusConnection shell = bus.connect();
            shell.call(APP, APP_PATH, APPLICATION, "ActivateAction", "sava{sv}",
                    List.of("notification-clicked", List.of(DBusVariant.ofString(Notification.keyForTag("inbox"))),
                            Map.of()));
            Heard heard = new Heard();
            notifications.hear(heard);
            assertThat(heard.next()).isEqualTo("clicked " + Notification.keyForTag("inbox"));
            shell.call(APP, APP_PATH, APPLICATION, "ActivateAction", "sava{sv}",
                    List.of("notification-clicked", List.of(DBusVariant.ofString(Notification.keyForTag("later"))),
                            Map.of()));
            assertThat(heard.next()).isEqualTo("clicked " + Notification.keyForTag("later"));
        }

        @Test
        @DisplayName("being started from the menu is Activate, which is answered and heard as nothing")
        void activate() throws InterruptedException {
            GnomeNotifications notifications = GnomeNotifications.claim(bus.connect(), APP);
            Heard heard = new Heard();
            notifications.hear(heard);
            DBusConnection shell = bus.connect();
            shell.call(APP, APP_PATH, APPLICATION, "Activate", "a{sv}", List.of(Map.of()));
            shell.call(APP, APP_PATH, APPLICATION, "ActivateAction", "sava{sv}",
                    List.of("something-else", List.of(), Map.of()));
            shell.call(APP, APP_PATH, APPLICATION, "ActivateAction", "sava{sv}",
                    List.of("notification-clicked", List.of(DBusVariant.ofString(Notification.keyForTag("x"))),
                            Map.of()));
            assertThat(heard.next()).isEqualTo("clicked " + Notification.keyForTag("x"));
            assertThat(heard.answers).isEmpty();
        }

        @Test
        @DisplayName("GNOME refusing the app is unreachable, saying so")
        void refused() {
            AFakeService service = new AFakeService(bus.connect());
            service.connection.serve(GTK_PATH, GTK, call -> {
                throw new DBusConnection.Failure("org.gtk.Notifications.InvalidApp", "InvalidApp");
            });
            assertThat(service.connection.takeName(GTK)).isTrue();
            GnomeNotifications notifications = GnomeNotifications.claim(bus.connect(), APP);
            assertThatThrownBy(() -> notifications.show(
                    new Notification(Notification.keyForUntagged(), "Backup", Optional.empty())))
                    .isInstanceOf(NotificationPort.Unreachable.class)
                    .hasMessageContaining("InvalidApp");
        }
    }

    @Nested
    @DisplayName("which service a launch uses")
    class Choosing {

        @Test
        @DisplayName("a packaged app on a desktop with GNOME's service uses GNOME's")
        void packagedOnGnome() {
            gtkService();
            freedesktopService();
            assertThat(LinuxNotifications.forLaunch(Optional.of(APP), Optional.of(bus.address())))
                    .isInstanceOf(GnomeNotifications.class);
        }

        @Test
        @DisplayName("a packaged app on another desktop, and a bare script anywhere, use freedesktop's")
        void elsewhere() {
            freedesktopService();
            assertThat(LinuxNotifications.forLaunch(Optional.of(APP), Optional.of(bus.address())))
                    .isInstanceOf(FreedesktopNotifications.class);
            gtkService();
            assertThat(LinuxNotifications.forLaunch(Optional.empty(), Optional.of(bus.address())))
                    .isInstanceOf(FreedesktopNotifications.class);
        }

        @Test
        @DisplayName("no session bus is unreachable, saying so")
        void noBus() {
            assertThatThrownBy(() -> LinuxNotifications.forLaunch(Optional.empty(), Optional.empty())
                    .show(new Notification(Notification.keyForUntagged(), "Backup", Optional.empty())))
                    .isInstanceOf(NotificationPort.Unreachable.class)
                    .hasMessageContaining("no session bus");
        }
    }
}
