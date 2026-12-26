package dev.jebol.domain.date.part;

import dev.jebol.domain.date.UnrolledDate;

interface WritableDateField extends DateField {

    UnrolledDate writeOn(UnrolledDate date, Assigned given);
}
