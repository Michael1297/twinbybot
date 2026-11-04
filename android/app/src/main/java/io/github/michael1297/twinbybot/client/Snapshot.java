package io.github.michael1297.twinbybot.client;

import java.util.List;
import java.util.Objects;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** What was on Twinby's screen at one moment. */
public final class Snapshot {

    final String packageName;
    final int screenWidth;
    final int screenHeight;
    final List<UiNode> nodes;

    public Snapshot(String packageName, int screenWidth, int screenHeight, List<UiNode> nodes) {
        this.packageName = packageName;
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
        this.nodes = nodes;
    }

    /** Cheap identity of what is on screen, to skip re-sending an unchanged screen. */
    int signature() {
        int hash = Objects.hashCode(packageName);
        for (UiNode node : nodes) {
            hash = 31 * hash + Objects.hash(node.text, node.contentDescription, node.top);
        }
        return hash;
    }

    /** @param autoSwipe the phone can actually swipe; the server sends gestures only then */
    JSONObject toJson(String deviceId, boolean autoSwipe) throws JSONException {
        JSONArray array = new JSONArray();
        for (UiNode node : nodes) {
            array.put(node.toJson());
        }
        return new JSONObject()
                .put("deviceId", deviceId)
                .put("packageName", packageName)
                .put("screenWidth", screenWidth)
                .put("screenHeight", screenHeight)
                .put("nodes", array)
                .put("autoSwipe", autoSwipe);
    }
}
