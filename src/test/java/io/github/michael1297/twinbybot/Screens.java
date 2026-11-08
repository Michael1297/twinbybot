package io.github.michael1297.twinbybot;

import java.util.ArrayList;
import java.util.List;

import io.github.michael1297.twinbybot.device.ObserveRequest;
import io.github.michael1297.twinbybot.device.SwipeLimits;
import io.github.michael1297.twinbybot.device.UiNode;
import io.github.michael1297.twinbybot.screen.Screen;

/** Builds fake observations shaped like a 1080x2400 phone. */
public final class Screens {

    public static final int WIDTH = 1080;
    public static final int HEIGHT = 2400;

    private final List<UiNode> nodes = new ArrayList<>();
    private String packageName = "com.twinby";
    private boolean autoSwipe;
    private SwipeLimits limits;

    public static Screens twinby() {
        return new Screens();
    }

    public Screens pkg(String packageName) {
        this.packageName = packageName;
        return this;
    }

    /** The phone reports that it can swipe. */
    public Screens autoSwipe() {
        this.autoSwipe = true;
        return this;
    }

    /** Auto-swipe limits as set in the phone's app. */
    public Screens limits(SwipeLimits limits) {
        this.limits = limits;
        return this;
    }

    /** A full-width text node at the given vertical position. */
    public Screens text(String text, int top) {
        return node(text, 40, top, WIDTH - 40, top + 60, false);
    }

    public Screens incoming(String text, int top) {
        return node(text, 40, top, 700, top + 100, false);
    }

    public Screens outgoing(String text, int top) {
        return node(text, 380, top, WIDTH - 40, top + 100, false);
    }

    public Screens input(String hint) {
        return node(hint, 40, HEIGHT - 200, WIDTH - 200, HEIGHT - 100, true);
    }

    private Screens node(String text, int left, int top, int right, int bottom, boolean editable) {
        nodes.add(new UiNode(text, null, "android.view.View", new UiNode.Bounds(left, top, right, bottom),
                false, editable, false, 1, null));
        return this;
    }

    public ObserveRequest request() {
        return new ObserveRequest("test-phone", packageName, WIDTH, HEIGHT, List.copyOf(nodes), null, null,
                autoSwipe, false, null, limits);
    }

    public Screen screen() {
        return new Screen(request());
    }

    public static Screens feedCard(String name, int age, String bio) {
        return twinby()
                .text("Лента", 100)
                .text(name + ", " + age, 1500)
                .text("Совместимость", 1580)
                .text("87%", 1640)
                .text(bio, 1720)
                .text("Лайки", 2300)
                .text("Чаты", 2300);
    }
}
