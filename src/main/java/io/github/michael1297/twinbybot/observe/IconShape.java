package io.github.michael1297.twinbybot.observe;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import javax.imageio.ImageIO;

import io.github.michael1297.twinbybot.device.UiNode;
import io.github.michael1297.twinbybot.screen.Screen;

/**
 * Tells a cross from the "⋮" of an ad's menu by the screenshot, for an icon the accessibility tree shows without a
 * label: both are then just a small clickable image in the ad's corner. Looks at the icon's middle, takes its most
 * common colour as the background and measures the box around everything else: three dots in a column make a tall
 * narrow box (a row "⋯" — a wide flat one), a cross a roughly square one.
 */
final class IconShape {

    enum Shape {
        CROSS,
        DOTS,
        /** No screenshot, a blank one, or nothing clear in it. */
        UNKNOWN
    }

    /** Sum of channel differences above which a pixel is part of the glyph, not the background. */
    private static final int INK_THRESHOLD = 90;
    /** Share of the icon's box looked at, around its centre: keeps a round button's corners out. */
    private static final double INNER = 0.6;

    private IconShape() {
    }

    static Shape of(Screen screen, UiNode.Bounds bounds) {
        String base64 = screen.request().screenshotBase64();
        if (base64 == null || base64.isBlank() || bounds == null || screen.width() <= 0) {
            return Shape.UNKNOWN;
        }
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(base64)));
        } catch (IOException | IllegalArgumentException e) {
            return Shape.UNKNOWN;
        }
        if (image == null) {
            return Shape.UNKNOWN;
        }
        // The phone scales the screenshot down (720 px wide): map screen pixels onto it.
        double scale = image.getWidth() / (double) screen.width();
        double cx = (bounds.left() + bounds.right()) / 2.0 * scale;
        double cy = (bounds.top() + bounds.bottom()) / 2.0 * scale;
        double halfW = (bounds.right() - bounds.left()) * scale * INNER / 2;
        double halfH = (bounds.bottom() - bounds.top()) * scale * INNER / 2;
        int left = clamp((int) Math.floor(cx - halfW), image.getWidth());
        int right = clamp((int) Math.ceil(cx + halfW), image.getWidth());
        int top = clamp((int) Math.floor(cy - halfH), image.getHeight());
        int bottom = clamp((int) Math.ceil(cy + halfH), image.getHeight());
        int w = right - left;
        int h = bottom - top;
        if (w < 6 || h < 6) {
            return Shape.UNKNOWN;
        }
        int background = mostCommonColour(image, left, top, right, bottom);
        int inkLeft = Integer.MAX_VALUE;
        int inkRight = -1;
        int inkTop = Integer.MAX_VALUE;
        int inkBottom = -1;
        int ink = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                if (distance(image.getRGB(x, y), background) > INK_THRESHOLD) {
                    ink++;
                    inkLeft = Math.min(inkLeft, x);
                    inkRight = Math.max(inkRight, x);
                    inkTop = Math.min(inkTop, y);
                    inkBottom = Math.max(inkBottom, y);
                }
            }
        }
        if (ink < w * h * 0.02) {
            return Shape.UNKNOWN;
        }
        double inkW = inkRight - inkLeft + 1;
        double inkH = inkBottom - inkTop + 1;
        double ratio = inkW / inkH;
        if ((ratio < 0.45 && inkH >= h * 0.3) || (ratio > 2.2 && inkW >= w * 0.3)) {
            return Shape.DOTS;
        }
        if (ratio >= 0.6 && ratio <= 1.6) {
            return Shape.CROSS;
        }
        return Shape.UNKNOWN;
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }

    /** The most frequent colour, with channels rounded to 16 levels against JPEG noise. */
    private static int mostCommonColour(BufferedImage image, int left, int top, int right, int bottom) {
        Map<Integer, Integer> counts = new HashMap<>();
        int best = 0;
        int bestCount = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int rgb = image.getRGB(x, y) & 0xF0F0F0;
                int count = counts.merge(rgb, 1, Integer::sum);
                if (count > bestCount) {
                    bestCount = count;
                    best = rgb | 0x080808;
                }
            }
        }
        return best;
    }

    private static int distance(int a, int b) {
        return Math.abs(((a >> 16) & 0xFF) - ((b >> 16) & 0xFF)) + Math.abs(((a >> 8) & 0xFF) - ((b >> 8) & 0xFF))
                + Math.abs((a & 0xFF) - (b & 0xFF));
    }
}
