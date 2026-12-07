package org.jebol.adapter.dbus;

import java.util.ArrayList;
import java.util.List;

final class DBusSignature {

    private DBusSignature() {
    }

    static List<String> splitCompleteTypes(String signature) {
        List<String> types = new ArrayList<>();
        int at = 0;
        while (at < signature.length()) {
            int end = endOfCompleteType(signature, at);
            types.add(signature.substring(at, end));
            at = end;
        }
        return types;
    }

    private static int endOfCompleteType(String signature, int start) {
        char first = signature.charAt(start);
        if (first == 'a') {
            return endOfCompleteType(signature, start + 1);
        }
        if (first == '(' || first == '{') {
            char closing = first == '(' ? ')' : '}';
            int depth = 0;
            for (int at = start; at < signature.length(); at++) {
                char here = signature.charAt(at);
                if (here == '(' || here == '{') {
                    depth++;
                } else if (here == ')' || here == '}') {
                    depth--;
                    if (depth == 0) {
                        if (here != closing) {
                            break;
                        }
                        return at + 1;
                    }
                }
            }
            throw new IllegalArgumentException("an unbalanced D-Bus signature: " + signature);
        }
        return start + 1;
    }

    static String insideBrackets(String type) {
        return type.substring(1, type.length() - 1);
    }

    static int alignmentOf(String type) {
        return switch (type.charAt(0)) {
            case 'y', 'g', 'v' -> 1;
            case 'n', 'q' -> 2;
            case 'x', 't', 'd', '(', '{' -> 8;
            default -> 4;
        };
    }
}
