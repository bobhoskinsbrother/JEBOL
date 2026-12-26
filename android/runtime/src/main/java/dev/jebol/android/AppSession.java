package dev.jebol.android;

import android.content.Context;
import android.content.Intent;

import dev.jebol.adapter.android.ActivityRequests;
import dev.jebol.adapter.android.AndroidBackground;
import dev.jebol.adapter.android.AndroidCamera;
import dev.jebol.adapter.android.AndroidLocation;
import dev.jebol.adapter.android.AndroidNotifications;
import dev.jebol.adapter.android.NotificationHub;
import dev.jebol.adapter.android.AndroidHistory;
import dev.jebol.adapter.android.AndroidHost;
import dev.jebol.adapter.android.BrowsedFiles;
import dev.jebol.adapter.android.LogcatOutput;
import dev.jebol.adapter.host.ExtensionDescriptors;
import dev.jebol.adapter.host.JavaCertificateAuthority;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.application.OneSurfaceScreen;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.Fired;
import dev.jebol.domain.host.HistoryEntry;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.ScreenEventType;

import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public final class AppSession implements AutoCloseable {

    private final AndroidHistory history;
    private final OneSurfaceScreen screen;
    private final Interpreter interpreter;
    private final AtomicBoolean closed = new AtomicBoolean();

    private AppSession(AndroidHistory history, OneSurfaceScreen screen, Interpreter interpreter) {
        this.history = history;
        this.screen = screen;
        this.interpreter = interpreter;
    }

    public static AppSession open(JebolView view, FilePort carriedApp, OutputPort output,
            Consumer<Boolean> backWanted, BooleanSupplier inFront) {

        return open(view, carriedApp, output, backWanted, inFront, Optional.empty(), Optional.empty(), appBounds());
    }

    public static AppSession open(JebolView view, FilePort carriedApp, OutputPort output,
            Consumer<Boolean> backWanted, BooleanSupplier inFront, Optional<Path> rootsForThisLaunch,
            Optional<ActivityRequests> requests, Bounds bounds) {

        Context context = view.getContext().getApplicationContext();
        AndroidHost.emptyTemporaryFolder(context);
        BrowsedFiles.forgetAll(context);
        AndroidHistory history = new AndroidHistory(backWanted);
        HostPorts given = AndroidHost.appPorts(context, carriedApp, inFront, bounds, requests);
        HostPorts ports = rootsForThisLaunch
                .map(roots -> given.withCertificateAuthority(JavaCertificateAuthority.trustingMachineAnd(roots)))
                .orElse(given);
        OneSurfaceScreen screen = OneSurfaceScreen.showTo(view, history, ports.carriedFiles());
        view.reportTo(screen);
        Interpreter interpreter = Interpreter.createOn(ports.withScreen(screen)
                .withBackground(AndroidBackground.of(context))
                .withNotifications(new AndroidNotifications(context, requests, () -> reopening(context, requests)))
                .withLocation(new AndroidLocation(context, requests))
                .withCamera(new AndroidCamera(context, requests)),
                output, bounds);
        AndroidBackground.FIRINGS.registerRunningApp();
        return new AppSession(history, screen, interpreter);
    }

    private static Intent reopening(Context context, Optional<ActivityRequests> requests) {
        return requests.map(asked -> asked.activity().getIntent())
                .orElseGet(() -> context.getPackageManager().getLaunchIntentForPackage(context.getPackageName()));
    }

    static void dispatch(Context context, Fired fired) {
        AndroidBackground background = AndroidBackground.of(context);
        AndroidBackground.FIRINGS.dispatch(fired, background, () -> {
            Bounds bounds = appBounds();
            return Interpreter.createOn(
                    AndroidHost.appPorts(context.getApplicationContext(), CarriedApp.lastRun(context).asFiles(),
                            () -> false, bounds).withBackground(background),
                    LogcatOutput.toLogcat(), bounds);
        });
    }

    public static Bounds appBounds() {
        Bounds withExtensions = new ExtensionDescriptors(AppSession.class.getClassLoader(), ExtensionDescriptors.ANDROID_SETUP)
                .addSetupsTo(Bounds.forApp());
        return withExtensions
                .withMemoryCeiling(AndroidHost.memoryCeiling())
                .grant(HostService.FILES)
                .grant(HostService.WORKING_DIRECTORY)
                .grant(HostService.ENVIRONMENT)
                .grant(HostService.CLOCK)
                .grant(HostService.WINDOWS)
                .grant(HostService.NAVIGATION)
                .grant(HostService.CLIPBOARD)
                .grant(HostService.NETWORK)
                .grant(HostService.CERTIFICATES)
                .grant(HostService.FOREGROUND_SERVICE)
                .grant(HostService.SCHEDULED_JOB)
                .grant(HostService.ALARM)
                .grant(HostService.NOTIFICATIONS)
                .grant(HostService.LOCATION)
                .grant(HostService.LOCATION_ALWAYS)
                .grant(HostService.CAMERA)
                .markUnavailable(HostService.MIDI)
                .markUnavailable(HostService.WEB)
                .markUnavailable(HostService.PROCESSES)
                .calls("an Android app");
    }

    public void resumeAt(String address) {
        screen.navigation().reportStart(0, address);
        history.replace(new HistoryEntry(0, address));
    }

    public void followOperatorBack() {
        history.followOperatorBack();
        screen.navigation().reportMoveRequest(ScreenEventType.BACK);
    }

    public Interpreter interpreter() {
        return interpreter;
    }

    public OneSurfaceScreen screen() {
        return screen;
    }

    public AndroidHistory history() {
        return history;
    }

    @Override
    public void close() {
        if (closed.getAndSet(true)) {
            return;
        }
        AndroidBackground.FIRINGS.unregisterRunningApp();
        NotificationHub.stopHearing();
        interpreter.close();
    }
}
