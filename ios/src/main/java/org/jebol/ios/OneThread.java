package org.jebol.ios;

import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;

public final class OneThread {

    private static final int MOST_MICROSECONDS_ONE_SLEEP_TAKES = 999_999;
    private static final int MICROSECONDS_IN_MILLISECOND = 1000;

    private OneThread() {
    }

    public static void waitOn(Object monitor, long milliseconds) {
        sleep(milliseconds);
    }

    public static Reference<?> removeAfterCollection(ReferenceQueue<?> queue, long milliseconds) {
        return queue.poll();
    }

    static void sleep(long milliseconds) {
        long microseconds = milliseconds * MICROSECONDS_IN_MILLISECOND;
        while (microseconds > 0) {
            int slice = (int) Math.min(microseconds, MOST_MICROSECONDS_ONE_SLEEP_TAKES);
            usleep(slice);
            microseconds -= slice;
        }
    }

    @Import(name = "usleep")
    @Include(value = "unistd.h", isSystem = true)
    private static native int usleep(int microseconds);
}
