package org.jebol.adapter.host;

import org.jebol.domain.host.ScreenEventDetail;
import org.jebol.domain.host.ScreenEventType;
import org.jebol.domain.host.ScreenReport;

import javax.swing.JComponent;
import java.awt.Point;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

final class MacTrackpad {

    private static final String GESTURES = "com.apple.eawt.event";

    private MacTrackpad() {
    }

    static ScreenReport zoomed(double magnification, int across, int down) {
        return new ScreenReport(ScreenEventType.ZOOM,
                new ScreenEventDetail.Gestured(across, down, 1 + magnification, Set.of()));
    }

    static ScreenReport rotated(double anticlockwise, int across, int down) {
        return new ScreenReport(ScreenEventType.ROTATE,
                new ScreenEventDetail.Gestured(across, down, -anticlockwise, Set.of()));
    }

    static Optional<ScreenEventType> swiped(String direction) {
        return switch (direction) {
            case "swipedRight" -> Optional.of(ScreenEventType.BACK);
            case "swipedLeft" -> Optional.of(ScreenEventType.FORWARD);
            default -> Optional.empty();
        };
    }

    static boolean isAvailable() {
        return findGestureUtilities().isPresent();
    }

    static void listenTo(JComponent component, Consumer<ScreenReport> heard, UnaryOperator<Point> placeInWindow,
                         Consumer<ScreenEventType> navigated) {
        Optional<Class<?>> utilities = findGestureUtilities();
        if (utilities.isEmpty()) {
            return;
        }
        try {
            ClassLoader loader = utilities.get().getClassLoader();
            Class<?> listenerType = Class.forName(GESTURES + ".GestureListener", false, loader);
            Class<?> magnifying = Class.forName(GESTURES + ".MagnificationListener", false, loader);
            Class<?> rotating = Class.forName(GESTURES + ".RotationListener", false, loader);
            Class<?> swiping = Class.forName(GESTURES + ".SwipeListener", false, loader);
            Object listener = Proxy.newProxyInstance(MacTrackpad.class.getClassLoader(),
                    new Class<?>[] {magnifying, rotating, swiping},
                    (proxy, method, arguments) -> answer(proxy, method, arguments, component, heard, placeInWindow,
                            navigated));
            utilities.get().getMethod("addGestureListenerTo", JComponent.class, listenerType)
                    .invoke(null, component, listener);
        } catch (ReflectiveOperationException | RuntimeException withoutGestures) {
            return;
        }
    }

    private static Object answer(Object proxy, Method method, Object[] arguments, JComponent component,
                                 Consumer<ScreenReport> heard, UnaryOperator<Point> placeInWindow,
                                 Consumer<ScreenEventType> navigated)
            throws ReflectiveOperationException {
        switch (method.getName()) {
            case "swipedLeft", "swipedRight", "swipedUp", "swipedDown" -> {
                swiped(method.getName()).ifPresent(navigated);
                return null;
            }
            case "magnify" -> {
                Point at = placeInWindow.apply(pointerOver(component));
                heard.accept(zoomed(readDouble(arguments[0], "getMagnification"), at.x, at.y));
                return null;
            }
            case "rotate" -> {
                Point at = placeInWindow.apply(pointerOver(component));
                heard.accept(rotated(readDouble(arguments[0], "getRotation"), at.x, at.y));
                return null;
            }
            case "equals" -> {
                return proxy == arguments[0];
            }
            case "hashCode" -> {
                return System.identityHashCode(proxy);
            }
            default -> {
                return "MacTrackpad";
            }
        }
    }

    private static double readDouble(Object event, String getter) throws ReflectiveOperationException {
        return ((Number) event.getClass().getMethod(getter).invoke(event)).doubleValue();
    }

    private static Point pointerOver(JComponent component) {
        Point over = component.getMousePosition();
        return over != null ? over : new Point(component.getWidth() / 2, component.getHeight() / 2);
    }

    private static Optional<Class<?>> findGestureUtilities() {
        try {
            Class<?> utilities = Class.forName(GESTURES + ".GestureUtilities", false,
                    ClassLoader.getPlatformClassLoader());
            return utilities.getModule().isExported(GESTURES, MacTrackpad.class.getModule())
                    ? Optional.of(utilities)
                    : Optional.empty();
        } catch (ClassNotFoundException notAMac) {
            return Optional.empty();
        }
    }
}
