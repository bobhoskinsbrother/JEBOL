package org.jebol.domain.date.part;

import org.jebol.domain.date.UnrolledDate;

interface WritableDateField extends DateField {

    UnrolledDate writeOn(UnrolledDate date, Assigned given);
}
