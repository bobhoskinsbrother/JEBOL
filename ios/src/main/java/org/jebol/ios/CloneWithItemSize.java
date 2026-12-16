package org.jebol.ios;

import org.teavm.interop.Address;
import org.teavm.interop.Structure;
import org.teavm.runtime.Allocator;
import org.teavm.runtime.RuntimeClass;
import org.teavm.runtime.RuntimeObject;

import java.lang.reflect.Array;

public final class CloneWithItemSize {

    private CloneWithItemSize() {
    }

    public static Object cloneObject(Object original) {
        Class<?> type = original.getClass();
        if (!type.isArray()) {
            return cloneFields(Address.ofObject(original).toStructure());
        }
        int length = Array.getLength(original);
        Object copy = Array.newInstance(type.getComponentType(), length);
        System.arraycopy(original, 0, copy, 0, length);
        return copy;
    }

    private static RuntimeObject cloneFields(RuntimeObject self) {
        RuntimeClass cls = RuntimeClass.getClass(self);
        RuntimeObject copy = Allocator.allocate(cls).toStructure();
        int skip = Structure.sizeOf(RuntimeObject.class);
        if (cls.size > skip) {
            Address.moveMemoryBlock(self.toAddress().add(skip), copy.toAddress().add(skip), cls.size - skip);
        }
        return copy;
    }
}
