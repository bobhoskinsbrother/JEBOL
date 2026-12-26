package dev.jebol.ios;

import org.teavm.interop.Address;
import org.teavm.runtime.reflect.ClassInfo;

public final class HeldArrays {

    private HeldArrays() {
    }

    public static Object allocateNested(ClassInfo type, Address lengths, int dimensions) {
        int length = lengths.getInt();
        Object array = type.itemType().newArrayInstance(length);
        if (dimensions > 1) {
            Object[] outer = (Object[]) array;
            for (int at = 0; at < length; at++) {
                outer[at] = allocateNested(type.itemType(), lengths.add(Integer.BYTES), dimensions - 1);
            }
        }
        return array;
    }
}
