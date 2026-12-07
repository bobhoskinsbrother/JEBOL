package org.jebol.adapter.host;

import org.jebol.domain.host.Notification;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class ToastXml {

    private static final int LONGEST_TAG = 64;
    private static final String SHORTENED = "h";

    private ToastXml() {
    }

    public static String of(Notification notification) {
        StringBuilder toast = new StringBuilder("<toast launch=\"").append(escape(notification.key()))
                .append("\"><visual><binding template=\"ToastGeneric\">");
        toast.append(text(notification.title()));
        notification.body().ifPresent(body -> toast.append(text(body)));
        return toast.append("</binding></visual></toast>").toString();
    }

    public static String tagFor(String key) {
        if (key.length() <= LONGEST_TAG) {
            return key;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return (SHORTENED + HexFormat.of().formatHex(digest)).substring(0, LONGEST_TAG);
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }

    private static String text(String written) {
        return "<text>" + escape(written) + "</text>";
    }

    private static String escape(String written) {
        return written.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
