package org.jebol.ios;

import org.teavm.interop.Import;
import org.teavm.interop.Unmanaged;
import org.teavm.interop.c.Include;

final class NativeHeap {

    private NativeHeap() {
    }

    @Unmanaged
    @Import(name = "jebol_mark_gaps")
    @Include("jebol_gc.h")
    static native void markGaps(int count);
}
