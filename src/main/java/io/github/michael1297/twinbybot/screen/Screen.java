package io.github.michael1297.twinbybot.screen;

import java.util.List;
import java.util.Locale;

import io.github.michael1297.twinbybot.device.ObserveRequest;
import io.github.michael1297.twinbybot.device.UiNode;

/** Read-only view over one observation with the text helpers the classifiers and parsers need. */
public final class Screen {

    public static final String TWINBY_PACKAGE = "com.twinby";

    private final ObserveRequest request;
    private final List<String> lines;
    private final String lowerText;

    public Screen(ObserveRequest request) {
        this.request = request;
        this.lines = request.nodes().stream()
                .map(UiNode::label)
                .flatMap(String::lines)
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .toList();
        this.lowerText = String.join("\n", lines).toLowerCase(Locale.ROOT);
    }

    public ObserveRequest request() {
        return request;
    }

    public List<UiNode> nodes() {
        return request.nodes();
    }

    /** Every non-empty text line on screen, in tree order. */
    public List<String> lines() {
        return lines;
    }

    public boolean contains(String fragment) {
        return lowerText.contains(fragment.toLowerCase(Locale.ROOT));
    }

    public boolean containsAny(String... fragments) {
        for (String fragment : fragments) {
            if (contains(fragment)) {
                return true;
            }
        }
        return false;
    }

    public long countOf(String... fragments) {
        long count = 0;
        for (String fragment : fragments) {
            if (contains(fragment)) {
                count++;
            }
        }
        return count;
    }

    public boolean hasEditableField() {
        return request.nodes().stream().anyMatch(UiNode::editable);
    }

    public boolean isTwinby() {
        return request.packageName() == null || TWINBY_PACKAGE.equals(request.packageName());
    }

    public int width() {
        return request.screenWidth();
    }

    public int height() {
        return request.screenHeight();
    }
}
