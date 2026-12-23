package org.jebol.devtools;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

public enum Product {
    CORE,
    FULL;

    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Product> named(String word) {
        return Arrays.stream(values()).filter(product -> product.word().equals(word)).findFirst();
    }

    public static String listed() {
        return Arrays.stream(values()).map(Product::word).collect(Collectors.joining(", "));
    }
}
