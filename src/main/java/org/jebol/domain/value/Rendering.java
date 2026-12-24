package org.jebol.domain.value;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Supplier;

final class Rendering {

    static final int NO_LIMIT = -1;

    private static final int ORDINARY_BASE = 16;

    private static final ThreadLocal<Rendering> ON_THIS_THREAD = ThreadLocal.withInitial(Rendering::new);

    private final Set<Object> valuesOpen = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Context> objectsOpen = Collections.newSetFromMap(new IdentityHashMap<>());
    private boolean underWay;
    private boolean onOneLine;
    private boolean everythingOut;
    private int limit = NO_LIMIT;
    private int binaryBase = ORDINARY_BASE;
    private int linedDepth;

    private Rendering() {
    }

    static Rendering current() {
        return ON_THIS_THREAD.get();
    }

    String write(Supplier<String> written) {
        if (underWay) {
            return written.get();
        }
        forgetUnfinished();
        underWay = true;
        try {
            return written.get();
        } finally {
            underWay = false;
        }
    }

    private void forgetUnfinished() {
        linedDepth = 0;
        if (!valuesOpen.isEmpty()) {
            valuesOpen.clear();
        }
        if (!objectsOpen.isEmpty()) {
            objectsOpen.clear();
        }
    }

    String writeOnOneLine(Supplier<String> written) {
        boolean was = onOneLine;
        onOneLine = true;
        try {
            return written.get();
        } finally {
            onOneLine = was;
        }
    }

    String writeEverythingOut(Supplier<String> written) {
        boolean was = everythingOut;
        everythingOut = true;
        try {
            return written.get();
        } finally {
            everythingOut = was;
        }
    }

    String writeWithin(int characters, Supplier<String> written) {
        int was = limit;
        limit = characters;
        try {
            return written.get();
        } finally {
            limit = was;
        }
    }

    String writeBinariesInBase(int base, Supplier<String> written) {
        int was = binaryBase;
        binaryBase = base;
        try {
            return written.get();
        } finally {
            binaryBase = was;
        }
    }

    String writeOneLevelIn(Supplier<String> written) {
        int was = linedDepth;
        linedDepth = was + 1;
        String oneLevelIn = written.get();
        linedDepth = was;
        return oneLevelIn;
    }

    boolean isUnderWay() {
        return underWay;
    }

    boolean isOnOneLine() {
        return onOneLine;
    }

    boolean isEverythingOut() {
        return everythingOut;
    }

    int limit() {
        return limit;
    }

    int binaryBase() {
        return binaryBase;
    }

    int linedDepth() {
        return linedDepth;
    }

    void changeLinedDepth(int depth) {
        linedDepth = depth;
    }

    boolean openValue(Object value) {
        return valuesOpen.add(value);
    }

    void closeValue(Object value) {
        valuesOpen.remove(value);
    }

    boolean openObject(Context object) {
        return objectsOpen.add(object);
    }

    void closeObject(Context object) {
        objectsOpen.remove(object);
    }
}
