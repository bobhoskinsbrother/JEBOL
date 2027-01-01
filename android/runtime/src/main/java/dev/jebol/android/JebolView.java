package dev.jebol.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.os.SystemClock;
import android.text.InputType;
import android.text.Selection;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.TextAttribute;

import dev.jebol.adapter.android.AndroidKeys;
import dev.jebol.adapter.android.AndroidPixelSurface;
import dev.jebol.adapter.android.AndroidSurface;
import dev.jebol.adapter.android.CarriedTypefaces;
import dev.jebol.adapter.android.Density;
import dev.jebol.adapter.android.AndroidPointers;
import dev.jebol.domain.host.PasswordInput;
import dev.jebol.domain.host.PressRule;
import dev.jebol.domain.host.PointerReport;
import dev.jebol.adapter.android.KeyboardEdit;
import dev.jebol.adapter.android.LogcatOutput;
import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.application.DefaultFont;
import dev.jebol.application.OneSurfaceScreen;
import dev.jebol.domain.host.ImagePort;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.host.TouchTarget;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.TextMeasurement;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class JebolView extends View implements OneSurfaceScreen.Viewer {

    public static final String TIMING_TAG = LogcatOutput.TAG + "-timing";

    private static final CarriedTypefaces CARRIED_FACES = new CarriedTypefaces(
            DefaultFont.readFrom(new ClasspathFiles()));
    private static final TextMeasurement MEASURED_AS_DRAWN = AndroidSurface.measurement(CARRIED_FACES);

    private final Density density;
    private final PressRule presses;
    private volatile List<DrawingCommand> newestPainting = List.of();
    private volatile OneSurfaceScreen screen;
    private volatile boolean painting = true;
    private volatile boolean keyboardWanted;
    private volatile int typedVariation = InputType.TYPE_TEXT_VARIATION_NORMAL;
    private boolean hasDrawnFirst;

    public JebolView(Context context) {
        super(context);
        density = new Density(context.getResources().getDisplayMetrics().density);
        presses = AndroidPointers.pressRule(context);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    public void reportTo(OneSurfaceScreen given) {
        screen = given;
        if (getWidth() > 0 && getHeight() > 0) {
            measureViewport(getWidth(), getHeight());
        }
    }

    public Density density() {
        return density;
    }

    public List<DrawingCommand> newestPainting() {
        return newestPainting;
    }

    public void measureViewport(int widePixels, int highPixels) {
        OneSurfaceScreen given = screen;
        if (given != null) {
            given.measure(density.toDp(widePixels), density.toDp(highPixels));
        }
    }

    public void stopPainting() {
        painting = false;
        releaseTyping();
    }

    public void startPainting() {
        painting = true;
        postInvalidate();
    }

    @Override
    public boolean isConnected() {
        return true;
    }

    @Override
    public int screenDpi() {
        return density.screenDpi();
    }

    @Override
    public TouchTarget touchTarget() {
        return TouchTarget.LAYOUT;
    }

    @Override
    public void paint(List<DrawingCommand> painted) {
        newestPainting = List.copyOf(painted);
        if (painting) {
            postInvalidate();
        }
    }

    void measureKeyboard(int coveredPixels) {
        OneSurfaceScreen given = screen;
        if (given != null) {
            given.measureKeyboard(density.toDp(coveredPixels));
        }
    }

    @Override
    public void takeTyping(String heading) {
        showKeyboard(InputType.TYPE_TEXT_VARIATION_NORMAL);
    }

    @Override
    public void takePassword(PasswordInput input) {
        showKeyboard(InputType.TYPE_TEXT_VARIATION_PASSWORD);
    }

    private void showKeyboard(int variation) {
        typedVariation = variation;
        keyboardWanted = true;
        post(() -> {
            requestFocus();
            InputMethodManager keyboard = getContext().getSystemService(InputMethodManager.class);
            keyboard.restartInput(this);
            keyboard.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    @Override
    public void releaseTyping() {
        keyboardWanted = false;
        post(() -> {
            InputMethodManager keyboard = getContext().getSystemService(InputMethodManager.class);
            keyboard.hideSoftInputFromWindow(getWindowToken(), 0);
            keyboard.restartInput(this);
        });
    }

    @Override
    public TextMeasurement textMeasurement(DefaultFont carried) {
        return MEASURED_AS_DRAWN;
    }

    @Override
    public Optional<ImagePort.Pixels> paintOffscreen(List<DrawingCommand> painted, int wide, int high) {
        return Optional.of(AndroidPixelSurface.paintOnWhite(painted, wide, high, CARRIED_FACES));
    }

    @Override
    protected void onSizeChanged(int wide, int high, int wasWide, int wasHigh) {
        super.onSizeChanged(wide, high, wasWide, wasHigh);
        measureViewport(wide, high);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(Color.WHITE);
        if (!painting) {
            return;
        }
        int saved = canvas.save();
        canvas.scale(density.pixelsPerDp(), density.pixelsPerDp());
        AndroidSurface surface = new AndroidSurface(canvas, CARRIED_FACES);
        List<DrawingCommand> painted = newestPainting;
        painted.forEach(surface::execute);
        canvas.restoreToCount(saved);
        if (!hasDrawnFirst && !painted.isEmpty()) {
            hasDrawnFirst = true;
            Log.i(TIMING_TAG, "first-picture " + SystemClock.uptimeMillis());
        }
        if (isTiming()) {
            Log.d(TIMING_TAG, "drawn " + SystemClock.uptimeMillis());
        }
    }

    private static boolean isTiming() {
        return Log.isLoggable(TIMING_TAG, Log.DEBUG);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            requestFocus();
        }
        AndroidPointers.reportsFor(event, density).forEach(this::reportPointer);
        return true;
    }

    private void reportPointer(PointerReport report) {
        if (isTiming()) {
            Log.d(TIMING_TAG, "touched " + report.change().name().toLowerCase(Locale.ROOT) + " " + report.atMillis());
        }
        OneSurfaceScreen given = screen;
        if (given != null) {
            given.reportPointer(report);
        }
    }

    @Override
    public PressRule pressRule() {
        return presses;
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return keyboardWanted;
    }

    @Override
    public KeysFromTheKeyboard onCreateInputConnection(EditorInfo info) {
        info.inputType = InputType.TYPE_CLASS_TEXT | typedVariation | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        info.imeOptions = EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_FULLSCREEN;
        return new KeysFromTheKeyboard(this);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        List<AndroidKeys.Report> reports = AndroidKeys.reportFor(event);
        if (!reports.isEmpty()) {
            reports.forEach(each -> report(each.type(), each.detail()));
            return true;
        }
        int typed = event.getUnicodeChar();
        if (typed != 0) {
            AndroidKeys.reportsForText(new String(Character.toChars(typed)))
                    .forEach(each -> report(each.type(), each.detail()));
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    void report(ScreenEventType type, ScreenEventDetail detail) {
        OneSurfaceScreen given = screen;
        if (given != null) {
            given.report(type, detail);
        }
    }

    private void reportEdit(KeyboardEdit edit) {
        for (int deleted = 0; deleted < edit.deletions(); deleted++) {
            reportKey(KeyEvent.KEYCODE_DEL);
        }
        AndroidKeys.reportsForText(edit.typed()).forEach(each -> report(each.type(), each.detail()));
    }

    private void reportKey(int keyCode) {
        AndroidKeys.reportFor(keyCode).forEach(each -> report(each.type(), each.detail()));
    }

    public static final class KeysFromTheKeyboard extends BaseInputConnection {

        private final JebolView view;
        private String reported = "";

        KeysFromTheKeyboard(JebolView view) {
            super(view, true);
            this.view = view;
        }

        private boolean reportChanges(boolean done) {
            String now = getEditable().toString();
            view.reportEdit(KeyboardEdit.between(reported, now));
            reported = now;
            return done;
        }

        private int charactersBeforeCursor() {
            return Math.max(0, Selection.getSelectionStart(getEditable()));
        }

        private void forgetTyped() {
            getEditable().clear();
            reported = "";
            Selection.setSelection(getEditable(), 0);
            view.getContext().getSystemService(InputMethodManager.class).updateSelection(view, 0, 0, -1, -1);
        }

        @Override
        public boolean commitText(CharSequence text, int newCursorPosition) {
            return reportChanges(super.commitText(text, newCursorPosition));
        }

        @Override
        public boolean setComposingText(CharSequence text, int newCursorPosition) {
            return reportChanges(super.setComposingText(text, newCursorPosition));
        }

        @Override
        public boolean replaceText(int start, int end, CharSequence text, int newCursorPosition,
                TextAttribute attribute) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                return reportChanges(super.replaceText(start, end, text, newCursorPosition, attribute));
            }
            return finishComposingText() && setSelection(start, end) && commitText(text, newCursorPosition);
        }

        @Override
        public boolean deleteSurroundingText(int before, int after) {
            int pastWhatWasTyped = before - charactersBeforeCursor();
            for (int deleted = 0; deleted < pastWhatWasTyped; deleted++) {
                view.reportKey(KeyEvent.KEYCODE_DEL);
            }
            return reportChanges(super.deleteSurroundingText(before, after));
        }

        @Override
        public boolean deleteSurroundingTextInCodePoints(int before, int after) {
            int pastWhatWasTyped = before - Character.codePointCount(getEditable(), 0, charactersBeforeCursor());
            for (int deleted = 0; deleted < pastWhatWasTyped; deleted++) {
                view.reportKey(KeyEvent.KEYCODE_DEL);
            }
            return reportChanges(super.deleteSurroundingTextInCodePoints(before, after));
        }

        @Override
        public boolean performEditorAction(int action) {
            forgetTyped();
            view.reportKey(KeyEvent.KEYCODE_ENTER);
            return true;
        }

        @Override
        public boolean sendKeyEvent(KeyEvent event) {
            if (event.getAction() != KeyEvent.ACTION_DOWN) {
                return true;
            }
            if (event.getKeyCode() == KeyEvent.KEYCODE_DEL) {
                return deleteSurroundingTextInCodePoints(1, 0);
            }
            int typed = event.getUnicodeChar();
            if (typed != 0 && AndroidKeys.reportFor(event).isEmpty()) {
                return commitText(new String(Character.toChars(typed)), 1);
            }
            forgetTyped();
            view.onKeyDown(event.getKeyCode(), event);
            return true;
        }
    }
}
