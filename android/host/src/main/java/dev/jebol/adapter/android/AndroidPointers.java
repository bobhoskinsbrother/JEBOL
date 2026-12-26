package dev.jebol.adapter.android;

import android.content.Context;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import dev.jebol.domain.host.PressRule;
import dev.jebol.domain.host.PointerButton;
import dev.jebol.domain.host.PointerChange;
import dev.jebol.domain.host.PointerReport;

import java.util.ArrayList;
import java.util.List;

public final class AndroidPointers {

    private AndroidPointers() {
    }

    public static PressRule pressRule(Context context) {
        ViewConfiguration configuration = ViewConfiguration.get(context);
        Density density = new Density(context.getResources().getDisplayMetrics().density);
        return new PressRule(ViewConfiguration.getDoubleTapTimeout(),
                density.toExactDp(configuration.getScaledTouchSlop()),
                density.toExactDp(configuration.getScaledDoubleTapSlop()),
                ViewConfiguration.getLongPressTimeout());
    }

    public static List<PointerReport> reportsFor(MotionEvent event, Density density) {
        return switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                    List.of(reportAt(PointerChange.DOWN, event, event.getActionIndex(), density));
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                    List.of(reportAt(PointerChange.UP, event, event.getActionIndex(), density));
            case MotionEvent.ACTION_MOVE -> reportEach(PointerChange.MOVE, event, density);
            case MotionEvent.ACTION_CANCEL -> reportEach(PointerChange.CANCEL, event, density);
            default -> List.of();
        };
    }

    private static List<PointerReport> reportEach(PointerChange change, MotionEvent event, Density density) {
        List<PointerReport> reports = new ArrayList<>();
        for (int index = 0; index < event.getPointerCount(); index++) {
            reports.add(reportAt(change, event, index, density));
        }
        return reports;
    }

    private static PointerReport reportAt(PointerChange change, MotionEvent event, int index, Density density) {
        return new PointerReport(change, event.getPointerId(index), event.getEventTime(),
                density.toExactDp(event.getX(index)), density.toExactDp(event.getY(index)),
                readButton(event), isByTouch(event.getToolType(index)),
                isHeld(event, KeyEvent.META_CTRL_ON), isHeld(event, KeyEvent.META_SHIFT_ON));
    }

    private static boolean isHeld(MotionEvent event, int metaKey) {
        return (event.getMetaState() & metaKey) != 0;
    }

    private static PointerButton readButton(MotionEvent event) {
        int buttons = event.getButtonState();
        if ((buttons & MotionEvent.BUTTON_SECONDARY) != 0) {
            return PointerButton.SECONDARY;
        }
        if ((buttons & MotionEvent.BUTTON_TERTIARY) != 0) {
            return PointerButton.MIDDLE;
        }
        return PointerButton.MAIN;
    }

    private static boolean isByTouch(int toolType) {
        return toolType == MotionEvent.TOOL_TYPE_FINGER || toolType == MotionEvent.TOOL_TYPE_STYLUS;
    }
}
