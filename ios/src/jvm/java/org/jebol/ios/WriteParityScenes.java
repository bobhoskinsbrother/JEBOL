package org.jebol.ios;

import org.jebol.adapter.host.DrawingJson;
import org.jebol.domain.render.ParityScenes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class WriteParityScenes {

    private WriteParityScenes() {
    }

    public static void main(String[] arguments) throws IOException {
        Path folder = Path.of(arguments[0]);
        Files.createDirectories(folder);
        List<String> scenes = new ArrayList<>();
        for (ParityScenes.Shapes shapes : ParityScenes.shapes()) {
            scenes.add(asObject(shapes.name(), shapes.rebol(), shapes.fewestColours(), shapes.insideAShapeAllowance()));
            copyReference(shapes, folder.resolve(shapes.name() + ".rgba"));
        }
        Map<String, String> labels = Map.of(
                "a-centred-label", ParityScenes.A_CENTRED_LABEL,
                "a-centred-label-spaced-by-10", ParityScenes.A_CENTRED_LABEL_SPACED_BY_10,
                "narrow-letters-in-the-fixed-width-font", ParityScenes.NARROW_LETTERS_IN_THE_FIXED_WIDTH_FONT,
                "wide-letters-in-the-fixed-width-font", ParityScenes.WIDE_LETTERS_IN_THE_FIXED_WIDTH_FONT,
                "a-label-too-long-for-its-gob", ParityScenes.A_LABEL_TOO_LONG_FOR_ITS_GOB,
                "a-white-label-with-a-shadow", ParityScenes.A_WHITE_LABEL_WITH_A_SHADOW);
        labels.keySet().stream().sorted().forEach(name -> scenes.add(asObject(name, labels.get(name), 0, 0)));
        Files.writeString(folder.resolve("parity-scenes.json"), "{"
                + field("wide", ParityScenes.WIDE) + "," + field("high", ParityScenes.HIGH) + ","
                + DrawingJson.asString("scenes") + ":[" + String.join(",", scenes) + "]}\n");
    }

    private static void copyReference(ParityScenes.Shapes shapes, Path target) throws IOException {
        try (InputStream stored = ParityScenes.class.getResourceAsStream(shapes.referenceResource())) {
            if (stored == null) {
                throw new IllegalStateException("the test fixtures carry no " + shapes.referenceResource());
            }
            Files.write(target, stored.readAllBytes());
        }
    }

    private static String asObject(String name, String rebol, int fewestColours, int allowance) {
        return "{" + DrawingJson.asString("name") + ":" + DrawingJson.asString(name) + ","
                + DrawingJson.asString("rebol") + ":" + DrawingJson.asString(rebol) + ","
                + field("fewest-colours", fewestColours) + "," + field("inside-a-shape-allowance", allowance) + "}";
    }

    private static String field(String name, int value) {
        return DrawingJson.asString(name) + ":" + value;
    }
}
