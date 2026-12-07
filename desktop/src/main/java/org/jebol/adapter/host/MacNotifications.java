package org.jebol.adapter.host;

import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class MacNotifications implements NotificationPort {

    private static final String CATEGORY = "jebol";
    private static final String DEFAULT_ACTION = "com.apple.UNNotificationDefaultActionIdentifier";
    private static final String DISMISS_ACTION = "com.apple.UNNotificationDismissActionIdentifier";
    private static final long CUSTOM_DISMISS_ACTION = 1;
    private static final long NOT_DETERMINED = 0;
    private static final long DENIED = 1;
    private static final long ALERT_AND_SOUND = (1 << 2) | (1 << 1);
    private static final long BANNER_LIST_AND_SOUND = (1 << 4) | (1 << 3) | (1 << 1);
    private static final Duration TO_ANSWER = Duration.ofSeconds(30);
    private static final String DELEGATE_TYPES = "v@:@@@?";
    private static final FunctionDescriptor TWO_POINTERS = FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,
            ValueLayout.ADDRESS);
    private static final FunctionDescriptor DELEGATE_METHOD = FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,
            ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);

    private final Optional<ObjC> objC;
    private final Optional<String> unreachable;
    private MemorySegment center = MemorySegment.NULL;
    private MemorySegment settingsArrived;
    private MemorySegment authorised;
    private MemorySegment added;
    private CompletableFuture<Long> settings = new CompletableFuture<>();
    private CompletableFuture<Optional<String>> authorisation = new CompletableFuture<>();
    private CompletableFuture<Optional<String>> adding = new CompletableFuture<>();
    private final Map<String, CompletableFuture<Boolean>> presenting = new ConcurrentHashMap<>();
    private final List<String> clicksBeforeHearing = new ArrayList<>();
    private Optional<NotificationAnswers> hearer = Optional.empty();

    private MacNotifications(Optional<ObjC> objC, Optional<String> unreachable) {
        this.objC = objC;
        this.unreachable = unreachable;
    }

    public static MacNotifications startedFor(String identity) {
        ObjC objC = new ObjC(List.of("Foundation", "AppKit", "UserNotifications"));
        String bundle = objC.read(objC.send(objC.send(objC.type("NSBundle"), "mainBundle"), "bundleIdentifier"));
        if (!bundle.equals(identity)) {
            return new MacNotifications(Optional.empty(), Optional.of("a packaged app is needed: this process is "
                    + (bundle.isEmpty() ? "in no app bundle" : "the bundle " + bundle) + ", not " + identity));
        }
        MacNotifications notifications = new MacNotifications(Optional.of(objC), Optional.empty());
        notifications.listen();
        return notifications;
    }

    private void listen() {
        ObjC runtime = objC.orElseThrow();
        center = runtime.send(runtime.type("UNUserNotificationCenter"), "currentNotificationCenter");
        settingsArrived = runtime.block(ObjC.upcall(bound("settingsArrived", MemorySegment.class, MemorySegment.class),
                TWO_POINTERS));
        authorised = runtime.block(ObjC.upcall(bound("authorised", MemorySegment.class, boolean.class,
                MemorySegment.class), FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_BOOLEAN,
                ValueLayout.ADDRESS)));
        added = runtime.block(ObjC.upcall(bound("added", MemorySegment.class, MemorySegment.class), TWO_POINTERS));
        MemorySegment delegate = runtime.makeClass("JebolNotificationDelegate", "UNUserNotificationCenterDelegate",
                List.of(new ObjC.Method("userNotificationCenter:willPresentNotification:withCompletionHandler:",
                                delegateMethod("willPresent"), DELEGATE_TYPES),
                        new ObjC.Method("userNotificationCenter:didReceiveNotificationResponse:withCompletionHandler:",
                                delegateMethod("didReceive"), DELEGATE_TYPES)));
        runtime.send(center, "setDelegate:", delegate);
        MemorySegment none = runtime.send(runtime.type("NSArray"), "array");
        MemorySegment category = runtime.send(runtime.type("UNNotificationCategory"),
                "categoryWithIdentifier:actions:intentIdentifiers:options:", runtime.string(CATEGORY), none, none,
                CUSTOM_DISMISS_ACTION);
        runtime.send(center, "setNotificationCategories:",
                runtime.send(runtime.type("NSSet"), "setWithObject:", category));
    }

    @Override
    public synchronized void show(Notification notification) {
        unreachable.ifPresent(why -> {
            throw new Unreachable(why);
        });
        ObjC runtime = objC.orElseThrow();
        requireAllowed(runtime);
        MemorySegment content = runtime.send(runtime.send(runtime.type("UNMutableNotificationContent"), "alloc"), "init");
        runtime.send(content, "setTitle:", runtime.string(notification.title()));
        notification.body().ifPresent(body -> runtime.send(content, "setBody:", runtime.string(body)));
        runtime.send(content, "setCategoryIdentifier:", runtime.string(CATEGORY));
        MemorySegment request = runtime.send(runtime.type("UNNotificationRequest"),
                "requestWithIdentifier:content:trigger:", runtime.string(notification.key()), content, MemorySegment.NULL);
        Optional<CompletableFuture<Boolean>> presented = isInFront(runtime)
                ? Optional.of(presenting.computeIfAbsent(notification.key(), key -> new CompletableFuture<>()))
                : Optional.empty();
        adding = new CompletableFuture<>();
        runtime.send(center, "addNotificationRequest:withCompletionHandler:", request, added);
        await(adding, TO_ANSWER).ifPresent(why -> {
            presenting.remove(notification.key());
            throw new Unreachable("macOS would not show the notification: " + why);
        });
        presented.ifPresent(MacNotifications::awaitPresented);
        presenting.remove(notification.key());
    }

    private static boolean isInFront(ObjC runtime) {
        return runtime.sendForBoolean(runtime.send(runtime.type("NSRunningApplication"), "currentApplication"),
                "isActive");
    }

    private static void awaitPresented(CompletableFuture<Boolean> presented) {
        try {
            presented.get(TO_ANSWER.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException presentedByMacOsItself) {
            presented.cancel(false);
        }
    }

    private void requireAllowed(ObjC runtime) {
        settings = new CompletableFuture<>();
        runtime.send(center, "getNotificationSettingsWithCompletionHandler:", settingsArrived);
        long status = await(settings, TO_ANSWER);
        if (status == DENIED) {
            throw new RefusedByUser();
        }
        if (status != NOT_DETERMINED) {
            return;
        }
        authorisation = new CompletableFuture<>();
        runtime.send(center, "requestAuthorizationWithOptions:completionHandler:", ALERT_AND_SOUND, authorised);
        Optional<String> refused = await(authorisation, Duration.ZERO);
        refused.ifPresent(why -> {
            if (why.isEmpty()) {
                throw new RefusedByUser();
            }
            throw new Unreachable("macOS would not ask the user: " + why);
        });
    }

    @Override
    public void takeBack(String key) {
        if (objC.isEmpty()) {
            return;
        }
        ObjC runtime = objC.get();
        MemorySegment keys = runtime.send(runtime.type("NSArray"), "arrayWithObject:", runtime.string(key));
        runtime.send(center, "removeDeliveredNotificationsWithIdentifiers:", keys);
        runtime.send(center, "removePendingNotificationRequestsWithIdentifiers:", keys);
    }

    @Override
    public void hear(NotificationAnswers answers) {
        List<String> held;
        synchronized (clicksBeforeHearing) {
            hearer = Optional.of(answers);
            held = List.copyOf(clicksBeforeHearing);
            clicksBeforeHearing.clear();
        }
        held.forEach(answers::clicked);
    }

    private void settingsArrived(MemorySegment block, MemorySegment arrived) {
        try {
            settings.complete(objC.orElseThrow().sendForNumber(arrived, "authorizationStatus"));
        } catch (RuntimeException unread) {
            settings.completeExceptionally(unread);
        }
    }

    private void authorised(MemorySegment block, boolean granted, MemorySegment error) {
        try {
            authorisation.complete(granted ? Optional.empty()
                    : Optional.of(error.equals(MemorySegment.NULL) ? "" : objC.orElseThrow().describe(error)));
        } catch (RuntimeException unread) {
            authorisation.completeExceptionally(unread);
        }
    }

    private void added(MemorySegment block, MemorySegment error) {
        try {
            adding.complete(error.equals(MemorySegment.NULL) ? Optional.empty()
                    : Optional.of(objC.orElseThrow().describe(error)));
        } catch (RuntimeException unread) {
            adding.completeExceptionally(unread);
        }
    }

    private void willPresent(MemorySegment self, MemorySegment command, MemorySegment from, MemorySegment shown,
                             MemorySegment handler) {
        ObjC runtime = objC.orElseThrow();
        runtime.callBlock(handler, FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG),
                BANNER_LIST_AND_SOUND);
        String key = runtime.read(runtime.send(runtime.send(shown, "request"), "identifier"));
        presenting.computeIfAbsent(key, unasked -> new CompletableFuture<>()).complete(true);
    }

    private void didReceive(MemorySegment self, MemorySegment command, MemorySegment from, MemorySegment response,
                            MemorySegment handler) {
        ObjC runtime = objC.orElseThrow();
        try {
            String action = runtime.read(runtime.send(response, "actionIdentifier"));
            String key = runtime.read(runtime.send(runtime.send(runtime.send(response, "notification"), "request"),
                    "identifier"));
            if (action.equals(DEFAULT_ACTION)) {
                clicked(key);
            } else if (action.equals(DISMISS_ACTION)) {
                dismissed(key);
            }
        } finally {
            runtime.callBlock(handler, FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        }
    }

    private void clicked(String key) {
        Optional<NotificationAnswers> answers;
        synchronized (clicksBeforeHearing) {
            answers = hearer;
            if (answers.isEmpty()) {
                clicksBeforeHearing.add(key);
            }
        }
        answers.ifPresent(heard -> heard.clicked(key));
    }

    private void dismissed(String key) {
        Optional<NotificationAnswers> answers;
        synchronized (clicksBeforeHearing) {
            answers = hearer;
        }
        answers.ifPresent(heard -> heard.dismissed(key));
    }

    private MemorySegment delegateMethod(String name) {
        return ObjC.upcall(bound(name, MemorySegment.class, MemorySegment.class, MemorySegment.class,
                MemorySegment.class, MemorySegment.class), DELEGATE_METHOD);
    }

    private MethodHandle bound(String name, Class<?>... parameters) {
        try {
            return MethodHandles.lookup().findVirtual(MacNotifications.class, name,
                    MethodType.methodType(void.class, parameters)).bindTo(this);
        } catch (ReflectiveOperationException missing) {
            throw new IllegalStateException(missing);
        }
    }

    private static <T> T await(CompletableFuture<T> answer, Duration patience) {
        try {
            return patience.isZero() ? answer.get() : answer.get(patience.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new Unreachable("interrupted while macOS was asked");
        } catch (ExecutionException failed) {
            throw new Unreachable("macOS's answer could not be read: " + failed.getCause().getMessage());
        } catch (TimeoutException unanswered) {
            throw new Unreachable("macOS did not answer in " + patience.toSeconds() + " seconds");
        }
    }
}
