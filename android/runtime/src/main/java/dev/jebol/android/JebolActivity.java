package dev.jebol.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.os.Bundle;
import android.util.Log;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import dev.jebol.adapter.android.ActivityRequests;
import dev.jebol.adapter.android.AndroidNotifications;
import dev.jebol.adapter.android.LogcatOutput;
import dev.jebol.android.runtime.R;
import dev.jebol.application.Interpreter;
import dev.jebol.application.ScriptOutcome;
import dev.jebol.domain.host.OutputPort;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

public final class JebolActivity extends Activity {

    static final String SCRIPT_EXTRA = "script";
    static final String RESTART_EXTRA = "restart";
    static final String TRUST_EXTRA = "trust";
    static final String DEV_SERVER_EXTRA = "dev-server";
    private static final String ENTRYS_FOLDER = "/";
    private static final int LAST_PORT = 65_535;
    private static final String ROOTS_FOR_THIS_LAUNCH = "roots-for-this-launch.pem";
    static final String RESTART_MARKER = "restarted ";

    private static final String SAVED_PLACE = "place";
    private static final Duration TO_END_AN_INTERPRETER = Duration.ofSeconds(10);
    private static final Duration TO_CANCEL_AGAIN = Duration.ofMillis(100);

    private final OnBackInvokedCallback back = this::goBack;
    private final ActivityRequests requests = new ActivityRequests(this);
    private JebolView view;
    private volatile AppSession session;
    private volatile boolean inFront;
    private volatile boolean hasFinished;
    private final DevProblems problems = new DevProblems(this);
    private final AppInUse appInUse = new AppInUse();
    private final DevDebugger debugger = new DevDebugger(this, appInUse);
    private Thread interpreting;
    private AlertDialog askingToLeave;
    private int restarts;
    private boolean isTakingBack;
    private boolean hasStartedBefore;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        view = new JebolView(this);
        setContentView(keepClearOfSystemBars(view));
        Optional<String> resumeAt = Optional.ofNullable(saved).map(state -> state.getString(SAVED_PLACE));
        AndroidNotifications.takeClickFrom(getIntent());
        if (DebugBuild.isRunning(this)) {
            problems.listen();
            debugger.listenAsAskedBy(getIntent());
        }
        Intent given = getIntent();
        interpreting = startInterpreting(() -> run(given, resumeAt));
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        inFront = focused;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (AndroidNotifications.takeClickFrom(intent).isPresent()) {
            return;
        }
        if (DebugBuild.isRunning(this) && intent.getBooleanExtra(RESTART_EXTRA, false)) {
            setIntent(intent);
            debugger.listenAsAskedBy(intent);
            restartInPlace(intent);
        }
    }

    private void restartInPlace(Intent given) {
        problems.dismiss();
        if (askingToLeave != null) {
            askingToLeave.dismiss();
            askingToLeave = null;
        }
        view.releaseTyping();
        requests.cancelAll();
        Thread ending = interpreting;
        int restart = ++restarts;
        interpreting = startInterpreting(() -> {
            if (!cancelUntilEnded(ending)) {
                Log.e(LogcatOutput.TAG, "the last interpreter did not end in " + TO_END_AN_INTERPRETER);
                return;
            }
            session = null;
            runOnUiThread(() -> takeBack(false));
            view.paint(List.of());
            Log.i(LogcatOutput.TAG, RESTART_MARKER + restart);
            run(given, Optional.empty());
        });
    }

    private boolean cancelUntilEnded(Thread ending) {
        long givenUpAt = System.nanoTime() + TO_END_AN_INTERPRETER.toNanos();
        while (ending.isAlive() && System.nanoTime() < givenUpAt) {
            AppSession stale = session;
            if (stale != null) {
                stale.close();
            }
            try {
                ending.join(TO_CANCEL_AGAIN.toMillis());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return !ending.isAlive();
    }

    private static Thread startInterpreting(Runnable work) {
        return InterpreterThreads.start("jebol-interpreter", work);
    }

    private FrameLayout keepClearOfSystemBars(JebolView content) {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.WHITE);
        frame.setOnApplyWindowInsetsListener((padded, given) -> {
            Insets bars = given.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            padded.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            Insets keyboard = given.getInsets(WindowInsets.Type.ime());
            content.measureKeyboard(Math.max(0, keyboard.bottom - bars.bottom));
            return WindowInsets.CONSUMED;
        });
        frame.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return frame;
    }

    private Optional<String> givenToDebugBuild(Intent intent, String extra) {
        return DebugBuild.isRunning(this) ? Optional.ofNullable(intent.getStringExtra(extra)) : Optional.empty();
    }

    private CarriedApp appGivenBy(Intent intent) {
        CarriedApp carried = CarriedApp.read();
        Path folder = FetchedFiles.folder(this);
        int port = DebugBuild.isRunning(this) ? intent.getIntExtra(DEV_SERVER_EXTRA, 0) : 0;
        if (port > 0 && port <= LAST_PORT) {
            Optional<FetchedFiles> fetched = FetchedFiles.fetch(port, folder);
            if (fetched.isPresent()) {
                return carried.withFiles(fetched.get());
            }
            Log.i(LogcatOutput.TAG, "no dev server is there, so this is the app that was installed");
        }
        FetchedFiles.forget(folder);
        return carried;
    }

    private Optional<Path> rootsGivenBy(Intent intent) {
        File written = new File(getCacheDir(), ROOTS_FOR_THIS_LAUNCH);
        written.delete();
        Optional<String> given = givenToDebugBuild(intent, TRUST_EXTRA);
        if (given.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.write(written.toPath(), given.get().getBytes(StandardCharsets.US_ASCII)));
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
    }

    private void run(Intent given, Optional<String> resumeAt) {
        CarriedApp app = appInUse.change(() -> appGivenBy(given));
        Optional<String> script = givenToDebugBuild(given, SCRIPT_EXTRA);
        Optional<String> source = script.or(app::readEntry);
        if (source.isEmpty()) {
            Log.e(LogcatOutput.TAG, "the app has no " + app.entry() + " to start with");
            return;
        }
        if (hasFinished) {
            return;
        }
        OutputPort output = debugger.addComputerTo(LogcatOutput.toLogcat());
        AppSession opened = AppSession.open(view, app.asFiles(), output,
                wanted -> runOnUiThread(() -> takeBack(wanted)), () -> inFront, rootsGivenBy(given),
                Optional.of(requests), debugger.addWordTo(AppSession.appBounds()));
        session = opened;
        if (hasFinished) {
            opened.close();
            return;
        }
        resumeAt.ifPresent(opened::resumeAt);
        try (Interpreter interpreter = opened.interpreter()) {
            interpreter.declareApp(app.declared());
            debugger.runBegins(interpreter, given);
            ScriptOutcome outcome = script.isPresent()
                    ? interpreter.run(source.get())
                    : interpreter.runScript(source.get(), ENTRYS_FOLDER + app.entry());
            output.flush();
            debugger.runEnded(outcome);
            switch (outcome.conclusion()) {
                case QUIT_EARLY -> runOnUiThread(this::finish);
                case PRODUCED_VALUE, CANCELLED -> {
                }
                default -> Log.e(LogcatOutput.TAG, interpreter.display(outcome));
            }
        }
    }

    private void takeBack(boolean wanted) {
        if (wanted == isTakingBack) {
            return;
        }
        isTakingBack = wanted;
        OnBackInvokedDispatcher dispatcher = getOnBackInvokedDispatcher();
        if (wanted) {
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, back);
        } else {
            dispatcher.unregisterOnBackInvokedCallback(back);
        }
    }

    private void goBack() {
        AppSession running = session;
        if (running == null) {
            finish();
            return;
        }
        if (running.history().hasAPlaceBehind()) {
            running.followOperatorBack();
            return;
        }
        if (running.history().isGuarding()) {
            askBeforeLeaving();
            return;
        }
        finish();
    }

    private void askBeforeLeaving() {
        askingToLeave = new AlertDialog.Builder(this)
                .setMessage(R.string.leave_with_unsaved_work)
                .setPositiveButton(R.string.leave, (dialog, which) -> finish())
                .setNegativeButton(android.R.string.cancel, null)
                .setOnDismissListener(dialog -> askingToLeave = null)
                .show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        AppSession running = session;
        if (hasStartedBefore && running != null) {
            running.screen().showSurface();
        }
        view.startPainting();
        hasStartedBefore = true;
    }

    @Override
    protected void onStop() {
        view.stopPainting();
        AppSession running = session;
        if (running != null) {
            running.screen().hideSurface();
        }
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        AppSession running = session;
        if (running != null) {
            state.putString(SAVED_PLACE, running.history().currentAddress());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        requests.deliverPermissions(requestCode, permissions, grantResults);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        requests.deliver(requestCode, resultCode, data);
    }

    @Override
    protected void onDestroy() {
        requests.cancelAll();
        if (DebugBuild.isRunning(this)) {
            problems.stopListening();
            debugger.stop();
        }
        hasFinished = isFinishing();
        AppSession running = session;
        if (hasFinished && running != null) {
            running.close();
        }
        super.onDestroy();
    }
}
