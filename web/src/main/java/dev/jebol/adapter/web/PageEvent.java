package dev.jebol.adapter.web;

import dev.jebol.domain.host.ColourScheme;
import dev.jebol.domain.host.Fired;
import dev.jebol.domain.host.Firing;
import dev.jebol.domain.host.HeldKeys;
import dev.jebol.domain.host.Navigation;
import dev.jebol.domain.host.PointerButton;
import dev.jebol.domain.host.PointerChange;
import dev.jebol.domain.host.PointerFlag;
import dev.jebol.domain.host.PointerReport;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.value.EventCatalogue;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

final class PageEvent {

    private final String posted;
    private final EventFields eventFields;

    PageEvent(String posted) {
        this.posted = posted;
        this.eventFields = new EventFields(posted);
    }

    boolean isMeasurement() {
        return eventFields.text("type").filter("measure"::equals).isPresent();
    }

    boolean isKeyboardMeasurement() {
        return eventFields.text("type").filter("keyboard"::equals).isPresent()
                && eventFields.readWholeNumber("high").isPresent();
    }

    boolean isWholeMeasurement() {
        return eventFields.readWholeNumber("wide").isPresent() && eventFields.readWholeNumber("high").isPresent();
    }

    ColourScheme readColourScheme() {
        return ColourScheme.fromDarkness(isHeld("dark"));
    }

    boolean isAnswer() {
        return eventFields.text("type").filter("answer"::equals).isPresent();
    }

    boolean isMidiArrival() {
        return eventFields.text("type").filter("midi-arrived"::equals).isPresent();
    }

    Optional<Integer> readConnection() {
        return eventFields.readWholeNumber("connection");
    }

    boolean isLocationMove() {
        return eventFields.text("type").filter("location-moved"::equals).isPresent();
    }

    boolean isLocationLoss() {
        return eventFields.text("type").filter("location-lost"::equals).isPresent();
    }

    boolean isCameraFrame() {
        return eventFields.text("type").filter("camera-frame"::equals).isPresent();
    }

    boolean isCameraLoss() {
        return eventFields.text("type").filter("camera-lost"::equals).isPresent();
    }

    Optional<Integer> readStream() {
        return eventFields.readWholeNumber("stream");
    }

    Optional<Integer> readWholeNumber(String field) {
        return eventFields.readWholeNumber(field);
    }

    Optional<Integer> readWatch() {
        return eventFields.readWholeNumber("watch");
    }

    Optional<String> readText(String field) {
        return eventFields.text(field);
    }

    Optional<byte[]> readOctets() {
        return new PageAnswer(posted).octets("octets");
    }

    boolean isArrival() {
        return eventFields.text("type").filter("arrive"::equals).isPresent();
    }

    boolean isMove() {
        return eventFields.text("type").filter("moved"::equals).isPresent();
    }

    Optional<Integer> readHistoryIndex() {
        return eventFields.readWholeNumber("index").filter(index -> index >= 0);
    }

    Optional<String> readAddress() {
        return eventFields.text("address");
    }

    void reportHistory(Navigation navigation) {
        readHistoryIndex().ifPresent(index -> readAddress().ifPresent(address -> {
            if (isArrival()) {
                navigation.reportStart(index, address);
            } else if (isMove()) {
                navigation.reportArrival(index, address);
            }
        }));
    }

    boolean isNotificationAnswer() {
        return eventFields.text("type").filter("notification"::equals).isPresent()
                && eventFields.text("key").isPresent();
    }

    Optional<String> readNotificationKey() {
        return isNotificationAnswer() ? eventFields.text("key") : Optional.empty();
    }

    Optional<String> readNotificationAnswer() {
        return isNotificationAnswer() ? eventFields.text("answer") : Optional.empty();
    }

    boolean isFiring() {
        return eventFields.text("type").filter("fired"::equals).isPresent();
    }

    Optional<Fired> readFiring() {
        if (!isFiring()) {
            return Optional.empty();
        }
        return eventFields.text("kind").flatMap(PageEvent::firingKind)
                .flatMap(kind -> eventFields.text("name").map(name -> new Fired(kind, name)));
    }

    private static Optional<Firing.Kind> firingKind(String written) {
        return Arrays.stream(Firing.Kind.values())
                .filter(kind -> kind.name().equalsIgnoreCase(written))
                .findFirst();
    }

    int width() {
        return eventFields.readWholeNumber("wide").orElseThrow();
    }

    int height() {
        return eventFields.readWholeNumber("high").orElseThrow();
    }

    Optional<ScreenEventType> asEvent() {
        return eventFields.text("type").flatMap(this::findTypeNamed);
    }

    Optional<ScreenEventDetail> readDetails(ScreenEventType eventType) {
        return switch (eventType) {
            case DOWN, UP, MOVE, ALT_DOWN, ALT_UP, AUX_DOWN, AUX_UP -> Optional.empty();
            case KEY, KEY_UP -> eventFields.readWholeNumber("code")
                    .filter(this::isCharacter)
                    .map(codepoint -> new ScreenEventDetail.Typed(codepoint, keysHeld()));
            case CONTROL, CONTROL_UP -> eventFields.text("named")
                    .filter(named -> EventCatalogue.findKeyIndexOf(named).isPresent())
                    .map(named -> new ScreenEventDetail.NamedKey(named, keysHeld()));
            case CLOSE, RESIZE, OFFSET -> Optional.of(new ScreenEventDetail.NothingMore());
            case SCROLL_LINE, SCROLL_PAGE -> wheelTurn();
            case BACK, FORWARD, MINIMIZE, MAXIMIZE, RESTORE -> Optional.empty();
            case ZOOM, ROTATE -> gesture();
        };
    }

    private Optional<ScreenEventDetail> gesture() {
        Optional<Integer> across = eventFields.readWholeNumber("across");
        Optional<Integer> down = eventFields.readWholeNumber("down");
        Optional<Double> amount = eventFields.readNumber("amount");
        return across.isPresent() && down.isPresent() && amount.isPresent()
                ? Optional.of(new ScreenEventDetail.Gestured(across.get(), down.get(), amount.get(),
                        isHeld("control") ? Set.of(PointerFlag.CONTROL) : Set.of()))
                : Optional.empty();
    }

    private Optional<ScreenEventDetail> wheelTurn() {
        Optional<Integer> across = eventFields.readWholeNumber("across");
        Optional<Integer> down = eventFields.readWholeNumber("down");
        Optional<Integer> amount = eventFields.readWholeNumber("amount");
        return across.isPresent() && down.isPresent() && amount.isPresent()
                ? Optional.of(new ScreenEventDetail.Scrolled(across.get(), down.get(), amount.get()))
                : Optional.empty();
    }

    private Optional<ScreenEventType> findTypeNamed(String word) {
        for (ScreenEventType eventType : ScreenEventType.values()) {
            if (eventType.spelling().equals(word.toLowerCase(Locale.ROOT))) {
                return Optional.of(eventType);
            }
        }
        return Optional.empty();
    }

    private boolean isCharacter(int code) {
        return Character.isValidCodePoint(code)
                && (code < Character.MIN_SURROGATE || code > Character.MAX_SURROGATE);
    }

    boolean isPointer() {
        return eventFields.text("type").filter("pointer"::equals).isPresent();
    }

    Optional<PointerReport> readPointer() {
        if (!isPointer()) {
            return Optional.empty();
        }
        Optional<PointerChange> change = eventFields.text("change").flatMap(PageEvent::findChangeNamed);
        Optional<Integer> pointer = eventFields.readWholeNumber("id");
        Optional<Integer> at = eventFields.readWholeNumber("at");
        Optional<Integer> across = eventFields.readWholeNumber("across");
        Optional<Integer> down = eventFields.readWholeNumber("down");
        if (change.isEmpty() || pointer.isEmpty() || at.isEmpty() || across.isEmpty() || down.isEmpty()) {
            return Optional.empty();
        }
        PointerButton button = eventFields.text("button").flatMap(PageEvent::findButtonNamed).orElse(PointerButton.MAIN);
        return Optional.of(new PointerReport(change.get(), pointer.get(), at.get(), across.get(), down.get(), button,
                eventFields.text("pointer").filter("touch"::equals).isPresent(),
                isHeld("control"), isHeld("shift")));
    }

    private HeldKeys keysHeld() {
        return new HeldKeys(isHeld("control"), isHeld("shift"));
    }

    private boolean isHeld(String key) {
        return eventFields.readWholeNumber(key).filter(held -> held != 0).isPresent();
    }

    private static Optional<PointerChange> findChangeNamed(String word) {
        return Arrays.stream(PointerChange.values())
                .filter(change -> change.name().toLowerCase(Locale.ROOT).equals(word))
                .findFirst();
    }

    private static Optional<PointerButton> findButtonNamed(String word) {
        return Arrays.stream(PointerButton.values())
                .filter(button -> button.name().toLowerCase(Locale.ROOT).equals(word))
                .findFirst();
    }
}
