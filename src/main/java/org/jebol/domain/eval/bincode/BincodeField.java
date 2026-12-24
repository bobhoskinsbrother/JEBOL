package org.jebol.domain.eval.bincode;

import org.jebol.domain.value.Value;

interface BincodeField {

    boolean takes(Value argument);

    long measure(Value argument, long position);

    byte[] write(Value argument, int position);
}
