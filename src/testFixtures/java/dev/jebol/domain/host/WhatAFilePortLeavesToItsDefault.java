package dev.jebol.domain.host;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public final class WhatAFilePortLeavesToItsDefault {

    private WhatAFilePortLeavesToItsDefault() {
    }

    public static List<String> in(Class<? extends FilePort> port) throws NoSuchMethodException {
        List<String> left = new ArrayList<>();
        for (Method offered : FilePort.class.getMethods()) {
            if (offered.isDefault()
                    && port.getMethod(offered.getName(), offered.getParameterTypes()).getDeclaringClass() == FilePort.class) {
                left.add(offered.getName());
            }
        }
        return left;
    }
}
