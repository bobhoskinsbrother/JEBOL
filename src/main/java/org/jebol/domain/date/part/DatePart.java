package org.jebol.domain.date.part;

import org.jebol.domain.date.UnrolledDate;
import org.jebol.domain.value.Int32;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.WordValue;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public enum DatePart implements DateField {

    YEAR(new Year()),
    MONTH(new Month()),
    DAY(new Day()),
    TIME(new Clock()),
    DATE(new CalendarDay()),
    ZONE(new Zone()),
    HOUR(new Hour()),
    MINUTE(new Minute()),
    SECOND(new Second()),
    WEEKDAY(new Weekday()),
    YEARDAY(new Yearday()),
    TIMEZONE(new Timezone()),
    UTC(new UniversalTime()),
    JULIAN(new Julian());

    private final DateField field;

    DatePart(DateField field) {
        this.field = field;
    }

    @Override
    public boolean needsClock() {
        return field.needsClock();
    }

    @Override
    public Value readFrom(DateValue date) {
        return needsClock() && date.timeOfDay().isEmpty()
                ? NoneValue.none()
                : field.readFrom(date);
    }

    private DateValue writeOn(DateValue date, Value selector, Value given) {
        Assigned assigned = Assigned.to(field, given, selector);
        if (field instanceof WritableDateField writable) {
            return writable.writeOn(UnrolledDate.copyFrom(date), assigned).roll();
        }
        throw Raised.cannotSet(selector);
    }

    public static Value readFrom(DateValue date, Value selector) {
        return findPartNamed(selector)
                .map(part -> part.readFrom(date))
                .orElseGet(NoneValue::none);
    }

    public static DateValue writeThrough(DateValue date, Value selector, Value given) {
        return findPartNamed(selector)
                .orElseThrow(() -> refuseUnknownPart(selector))
                .writeOn(date, selector, given);
    }

    public static List<String> partNames() {
        return Arrays.stream(values()).map(DatePart::spelling).collect(Lists.snapshot());
    }

    private static Optional<DatePart> findPartNamed(Value selector) {
        if (selector instanceof WordValue || selector instanceof SetWordValue) {
            String asked = ((AnyWordValue) selector).canonical();
            return Arrays.stream(values())
                    .filter(part -> part.spelling().equals(asked))
                    .findFirst();
        }
        if (!(selector instanceof IntegerValue)) {
            return Optional.empty();
        }
        int counted = Int32.read(selector);
        return counted >= 1 && counted <= values().length
                ? Optional.of(values()[counted - 1])
                : Optional.empty();
    }

    private String spelling() {
        return name().toLowerCase(Locale.ROOT);
    }

    private static Raised refuseUnknownPart(Value selector) {
        return Raised.cannotSelect(selector);
    }
}
