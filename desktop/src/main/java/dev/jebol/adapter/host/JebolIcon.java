package dev.jebol.adapter.host;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

final class JebolIcon {

    static final String APPLICATION_NAME = "JEBOL";

    private static final Color TILE = Color.BLACK;
    private static final Color LOGO = Color.WHITE;

    private static final double MARGIN_PERCENTAGE = 0.06;
    private static final double CORNER_ROUNDING = 0.22;

    private static final double RING_RADIUS = 0.33;
    private static final double GAP_RADIUS = RING_RADIUS * 90 / 130;
    private static final double DOT_RADIUS = RING_RADIUS * 52 / 130;

    BufferedImage drawAt(int size) {
        if (size < 1) {
            throw new IllegalArgumentException("an icon needs at least one pixel");
        }
        BufferedImage drawn = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D onto = drawn.createGraphics();
        try {
            onto.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            onto.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            drawTile(onto, size);
            drawCircle(onto, size, RING_RADIUS, LOGO);
            drawCircle(onto, size, GAP_RADIUS, TILE);
            drawCircle(onto, size, DOT_RADIUS, LOGO);
        } finally {
            onto.dispose();
        }
        return drawn;
    }

    private void drawTile(Graphics2D onto, int size) {
        double margin = size * MARGIN_PERCENTAGE;
        double side = size - 2 * margin;
        double rounding = side * CORNER_ROUNDING * 2;
        onto.setPaint(TILE);
        onto.fill(new RoundRectangle2D.Double(margin, margin, side, side, rounding, rounding));
    }

    private void drawCircle(Graphics2D onto, int size, double radius, Color colour) {
        double corner = size * (0.5 - radius);
        double diameter = size * radius * 2;
        onto.setPaint(colour);
        onto.fill(new Ellipse2D.Double(corner, corner, diameter, diameter));
    }
}
