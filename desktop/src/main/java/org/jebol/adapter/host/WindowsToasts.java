package org.jebol.adapter.host;

import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

@SuppressWarnings("restricted")
public final class WindowsToasts implements NotificationPort {

    private static final String MANAGER = "Windows.UI.Notifications.ToastNotificationManager";
    private static final String TOAST = "Windows.UI.Notifications.ToastNotification";
    private static final String XML_DOCUMENT = "Windows.Data.Xml.Dom.XmlDocument";
    private static final UUID MANAGER_STATICS = UUID.fromString("50AC103F-D235-4598-BBEF-98FE4D1A3AD4");
    private static final UUID MANAGER_STATICS_2 = UUID.fromString("7AB93C52-0E48-4750-BA9D-1A4113981847");
    private static final UUID TOAST_FACTORY = UUID.fromString("04124B20-82C6-4229-B109-FD9ED4662B53");
    private static final UUID TOAST_INTERFACE = UUID.fromString("997E2675-059E-4E60-8B06-1760917C8B80");
    private static final UUID TOAST_INTERFACE_2 = UUID.fromString("9DFB9FD1-143A-490E-90BF-B9FBA7132DE7");
    private static final UUID XML_DOCUMENT_INTERFACE = UUID.fromString("F7F3A506-1E87-42D6-BCFB-B8C809FA5494");
    private static final UUID XML_DOCUMENT_IO = UUID.fromString("6CD0E74E-EE65-4489-9EBF-CA43E87BA637");
    private static final UUID DISMISSED_HANDLER = UUID.fromString("61C2402F-0ED0-5A18-AB69-59F4AA99A368");
    private static final UUID DISMISSED_ARGUMENTS = UUID.fromString("3F89D935-D9CB-4538-A0F0-FFE7659938F8");    private static final UUID CLASS_FACTORY = UUID.fromString("00000001-0000-0000-C000-000000000046");
    private static final UUID ACTIVATION_CALLBACK = UUID.fromString("53E31837-6600-4A81-9395-75CFFE746F94");

    private static final int CREATE_NOTIFIER_WITH_ID = 7;
    private static final int GET_SETTING = 8;
    private static final int SHOW = 6;
    private static final int GET_HISTORY = 6;
    private static final int REMOVE_GROUPED_TAG_WITH_ID = 8;
    private static final int CREATE_TOAST = 6;
    private static final int LOAD_XML = 6;
    private static final int ADD_DISMISSED = 9;    private static final int PUT_TAG = 6;
    private static final int GET_TAG = 7;
    private static final int PUT_GROUP = 8;
    private static final int GET_REASON = 6;
    private static final int USER_CANCELED = 0;
    private static final int ENABLED = 0;
    private static final int DISABLED_FOR_APPLICATION = 1;
    private static final int DISABLED_FOR_USER = 2;
    private static final String GROUP = "jebol";
    private static final int NOT_FOUND = 0x80070490;
    private static final String REGISTERED_APPS = "Software\\Classes\\AppUserModelId\\";
    private static final String USERS_SWITCHES = "Software\\Microsoft\\Windows\\CurrentVersion\\Notifications\\Settings\\";

    private final String identity;
    private final UUID activator;
    private final ExecutorService apartment = Executors.newSingleThreadExecutor(
            work -> Thread.ofPlatform().daemon().name("jebol-toasts").unstarted(work));
    private final Map<String, String> keysByTag = new ConcurrentHashMap<>();
    private final Map<String, MemorySegment> showing = new ConcurrentHashMap<>();
    private final List<String> clicksBeforeHearing = new ArrayList<>();
    private Optional<NotificationAnswers> hearer = Optional.empty();
    private WinRt winRt;
    private MemorySegment dismissedHandler = MemorySegment.NULL;
    private WindowsToasts(String identity, UUID activator) {
        this.identity = identity;
        this.activator = activator;
    }

    public static WindowsToasts startedFor(String identity) {
        WindowsToasts toasts = new WindowsToasts(identity, activatorOf(identity));
        toasts.apartment.submit(toasts::serveClicks);
        return toasts;
    }

    private static UUID activatorOf(String identity) {
        String braced = WindowsAppRegistration.activatorFor(identity);
        return UUID.fromString(braced.substring(1, braced.length() - 1));
    }

    private void serveClicks() {
        try {
            winRt = new WinRt();
            winRt.enterApartment();
            dismissedHandler = WinRt.object(handlerMethods());            MemorySegment factory = WinRt.object(factoryMethods(WinRt.object(activationMethods())));
            try (Arena arena = Arena.ofConfined()) {
                int ignoredRegistered = winRt.registerClassObject(activator, factory, arena.allocate(ValueLayout.JAVA_INT));            }
        } catch (RuntimeException | LinkageError unserved) {
            winRt = null;
        }
    }

    @Override
    public void show(Notification notification) {
        onApartment(() -> {
            showOnApartment(notification);
            return null;
        });
    }

    private void showOnApartment(Notification notification) {
        if (winRt == null) {
            throw new Unreachable("Windows' notification service could not be reached from this process");
        }
        MemorySegment notifier = makeNotifier();
        try {
            requireAllowed(notifier);
            MemorySegment toast = makeToast(notification);
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment token = arena.allocate(ValueLayout.JAVA_LONG);
                WinRt.check(winRt.invoke(toast, ADD_DISMISSED, List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                        dismissedHandler, token), "hearing a dismissal");            }
            keysByTag.put(ToastXml.tagFor(notification.key()), notification.key());
            WinRt.check(winRt.invoke(notifier, SHOW, List.of(ValueLayout.ADDRESS), toast), "showing the toast");
            Optional.ofNullable(showing.put(notification.key(), toast)).ifPresent(winRt::release);
        } finally {
            winRt.release(notifier);
        }
    }

    private void requireAllowed(MemorySegment notifier) {
        int setting;
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment answer = arena.allocate(ValueLayout.JAVA_INT);
            int result = winRt.invoke(notifier, GET_SETTING, List.of(ValueLayout.ADDRESS), answer);
            setting = result == NOT_FOUND ? settingInTheRegistry() : answer.get(ValueLayout.JAVA_INT, 0);
            if (result != NOT_FOUND) {
                WinRt.check(result, "reading whether " + identity + " may notify");
            }
        }
        if (setting == DISABLED_FOR_APPLICATION || setting == DISABLED_FOR_USER) {
            throw new RefusedByUser();
        }
        if (setting != ENABLED) {
            throw new Unreachable("Windows' policy turns notifications off on this machine");
        }
    }

    private int settingInTheRegistry() {
        if (!WindowsRegistry.exists(REGISTERED_APPS + identity)) {
            throw new Unreachable("Windows does not know " + identity + " as an app that may notify");
        }
        return WindowsRegistry.readNumber(USERS_SWITCHES + identity, "Enabled")
                .filter(enabled -> enabled == 0)
                .map(off -> DISABLED_FOR_APPLICATION)
                .orElse(ENABLED);
    }

    private MemorySegment makeNotifier() {
        MemorySegment statics = winRt.factory(MANAGER, MANAGER_STATICS);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment name = winRt.string(identity);
            MemorySegment answer = arena.allocate(ValueLayout.ADDRESS);
            int result = winRt.invoke(statics, CREATE_NOTIFIER_WITH_ID,
                    List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS), name, answer);
            winRt.deleteString(name);
            WinRt.check(result, "making the notifier of " + identity);
            return answer.get(ValueLayout.ADDRESS, 0);
        } finally {
            winRt.release(statics);
        }
    }

    private MemorySegment makeToast(Notification notification) {
        MemorySegment document = winRt.activate(XML_DOCUMENT);
        MemorySegment loading = winRt.query(document, XML_DOCUMENT_IO);
        MemorySegment content = winRt.query(document, XML_DOCUMENT_INTERFACE);
        MemorySegment factory = winRt.factory(TOAST, TOAST_FACTORY);
        try (Arena arena = Arena.ofConfined()) {
            withString(ToastXml.of(notification), xml ->
                    WinRt.check(winRt.invoke(loading, LOAD_XML, List.of(ValueLayout.ADDRESS), xml), "reading the toast"));
            MemorySegment answer = arena.allocate(ValueLayout.ADDRESS);
            WinRt.check(winRt.invoke(factory, CREATE_TOAST, List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                    content, answer), "making the toast");
            MemorySegment toast = answer.get(ValueLayout.ADDRESS, 0);
            MemorySegment tagged = winRt.query(toast, TOAST_INTERFACE_2);
            withString(ToastXml.tagFor(notification.key()), tag ->
                    WinRt.check(winRt.invoke(tagged, PUT_TAG, List.of(ValueLayout.ADDRESS), tag), "tagging the toast"));
            withString(GROUP, group ->
                    WinRt.check(winRt.invoke(tagged, PUT_GROUP, List.of(ValueLayout.ADDRESS), group), "grouping the toast"));
            winRt.release(tagged);
            MemorySegment shown = winRt.query(toast, TOAST_INTERFACE);
            winRt.release(toast);
            return shown;
        } finally {
            winRt.release(factory);
            winRt.release(content);
            winRt.release(loading);
            winRt.release(document);
        }
    }

    private void withString(String text, Consumer<MemorySegment> using) {
        MemorySegment string = winRt.string(text);
        try {
            using.accept(string);
        } finally {
            winRt.deleteString(string);
        }
    }

    @Override
    public void takeBack(String key) {
        onApartment(() -> {
            if (winRt == null) {
                return null;
            }
            Optional.ofNullable(showing.remove(key)).ifPresent(winRt::release);
            MemorySegment statics = winRt.factory(MANAGER, MANAGER_STATICS_2);
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment answer = arena.allocate(ValueLayout.ADDRESS);
                WinRt.check(winRt.invoke(statics, GET_HISTORY, List.of(ValueLayout.ADDRESS), answer), "reading the history");
                MemorySegment history = answer.get(ValueLayout.ADDRESS, 0);
                withString(ToastXml.tagFor(key), tag -> withString(GROUP, group -> withString(identity, app ->
                        WinRt.check(winRt.invoke(history, REMOVE_GROUPED_TAG_WITH_ID,
                                List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS), tag, group, app),
                                "taking the toast back"))));
                winRt.release(history);
            } finally {
                winRt.release(statics);
            }
            return null;
        });
    }

    @Override
    public void hear(NotificationAnswers answers) {
        List<String> held;
        synchronized (this) {
            hearer = Optional.of(answers);
            held = List.copyOf(clicksBeforeHearing);
            clicksBeforeHearing.clear();
        }
        held.forEach(answers::clicked);
    }

    private void clicked(String key) {
        Optional<NotificationAnswers> answers;
        synchronized (this) {
            answers = hearer;
            if (answers.isEmpty()) {
                clicksBeforeHearing.add(key);
            }
        }
        answers.ifPresent(heard -> heard.clicked(key));
    }

    private void dismissed(String key) {
        Optional<NotificationAnswers> answers;
        synchronized (this) {
            answers = hearer;
        }
        answers.ifPresent(heard -> heard.dismissed(key));
    }

    private <T> T onApartment(Callable<T> work) {
        Future<T> done = apartment.submit(work);
        try {
            return done.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new Unreachable("interrupted while Windows was asked");
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof RuntimeException thrown) {
                if (thrown instanceof WinRt.Failure winRtFailure) {
                    throw new Unreachable("Windows would not show the notification: " + winRtFailure.getMessage());
                }
                throw thrown;
            }
            throw new IllegalStateException(failed.getCause());
        }
    }

    private int dismissedInvoke(MemorySegment self, MemorySegment sender, MemorySegment arguments) {
        try {
            MemorySegment reason = winRt.query(arguments, DISMISSED_ARGUMENTS);
            int why;
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment answer = arena.allocate(ValueLayout.JAVA_INT);
                WinRt.check(winRt.invoke(reason, GET_REASON, List.of(ValueLayout.ADDRESS), answer), "reading why");
                why = answer.get(ValueLayout.JAVA_INT, 0);
            } finally {
                winRt.release(reason);
            }
            if (why == USER_CANCELED) {
                readTag(sender).map(keysByTag::get).ifPresent(this::dismissed);
            }
            return WinRt.OK;
        } catch (RuntimeException unread) {
            return WinRt.FAILED;
        }
    }

    private Optional<String> readTag(MemorySegment toast) {
        MemorySegment tagged = winRt.query(toast, TOAST_INTERFACE_2);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment answer = arena.allocate(ValueLayout.ADDRESS);
            WinRt.check(winRt.invoke(tagged, GET_TAG, List.of(ValueLayout.ADDRESS), answer), "reading the tag");
            MemorySegment tag = answer.get(ValueLayout.ADDRESS, 0);
            String read = winRt.read(tag);
            winRt.deleteString(tag);
            return Optional.of(read);
        } finally {
            winRt.release(tagged);
        }
    }

    private int activate(MemorySegment self, MemorySegment application, MemorySegment arguments,
                         MemorySegment data, int count) {
        try {
            clicked(arguments.reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE));
            return WinRt.OK;
        } catch (RuntimeException unread) {
            return WinRt.FAILED;
        }
    }

    private int createInstance(MemorySegment callback, MemorySegment self, MemorySegment outer, MemorySegment wanted,
                               MemorySegment answer) {
        MemorySegment out = answer.reinterpret(ValueLayout.ADDRESS.byteSize());
        UUID asked = WinRt.readGuid(wanted);        if (asked.equals(ACTIVATION_CALLBACK) || asked.equals(WinRt.UNKNOWN)) {
            out.set(ValueLayout.ADDRESS, 0, callback);
            return WinRt.OK;
        }
        out.set(ValueLayout.ADDRESS, 0, MemorySegment.NULL);
        return WinRt.NO_INTERFACE;
    }

    private static int lockServer(MemorySegment self, int lock) {
        return WinRt.OK;
    }
    private List<MemorySegment> handlerMethods() {
        List<MemorySegment> methods = new ArrayList<>(WinRt.unknownMethods(Set.of(DISMISSED_HANDLER)));
        methods.add(WinRt.upcall(bound("dismissedInvoke", MemorySegment.class, MemorySegment.class, MemorySegment.class),
                shape(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS)));
        return methods;
    }

    private List<MemorySegment> activationMethods() {
        List<MemorySegment> methods = new ArrayList<>(WinRt.unknownMethods(Set.of(ACTIVATION_CALLBACK)));
        methods.add(WinRt.upcall(bound("activate", MemorySegment.class, MemorySegment.class, MemorySegment.class,
                MemorySegment.class, int.class),
                shape(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT)));
        return methods;
    }

    private List<MemorySegment> factoryMethods(MemorySegment callback) {
        List<MemorySegment> methods = new ArrayList<>(WinRt.unknownMethods(Set.of(CLASS_FACTORY)));
        MethodHandle create = MethodHandles.insertArguments(bound("createInstance", MemorySegment.class,
                MemorySegment.class, MemorySegment.class, MemorySegment.class, MemorySegment.class), 0, callback);
        methods.add(WinRt.upcall(create, shape(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                ValueLayout.ADDRESS)));
        try {
            methods.add(WinRt.upcall(MethodHandles.lookup().findStatic(WindowsToasts.class, "lockServer",
                    MethodType.methodType(int.class, MemorySegment.class, int.class)),
                    shape(ValueLayout.ADDRESS, ValueLayout.JAVA_INT)));
        } catch (ReflectiveOperationException missing) {
            throw new IllegalStateException(missing);
        }
        return methods;
    }

    private MethodHandle bound(String name, Class<?>... parameters) {
        try {
            return MethodHandles.lookup().findVirtual(WindowsToasts.class, name,
                    MethodType.methodType(int.class, parameters)).bindTo(this);
        } catch (ReflectiveOperationException missing) {
            throw new IllegalStateException(missing);
        }
    }

    private static FunctionDescriptor shape(MemoryLayout... parameters) {
        return FunctionDescriptor.of(ValueLayout.JAVA_INT, parameters);
    }
}
