package io.github.michael1297.twinbybot.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The server's answer to one observation. */
public final class ObserveResponse {

    final String screen;
    final String status;
    final List<DeviceAction> actions;

    ObserveResponse(String screen, String status, List<DeviceAction> actions) {
        this.screen = screen;
        this.status = status;
        this.actions = actions;
    }

    static ObserveResponse parse(String body) throws JSONException {
        JSONObject json = new JSONObject(body);
        JSONArray array = json.optJSONArray("actions");
        List<DeviceAction> actions = new ArrayList<>();
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                JSONObject a = array.getJSONObject(i);
                actions.add(new DeviceAction(
                        typeOf(a.optString("type")),
                        stringOrNull(a, "title"),
                        stringOrNull(a, "text"),
                        a.optLong("delayMs", 0),
                        stringOrNull(a, "ref"),
                        a.isNull("x") ? -1 : a.optInt("x", -1),
                        a.isNull("y") ? -1 : a.optInt("y", -1)));
            }
        }
        return new ObserveResponse(json.optString("screen"), json.optString("status"),
                Collections.unmodifiableList(actions));
    }

    private static DeviceAction.Type typeOf(String name) {
        try {
            return DeviceAction.Type.valueOf(name);
        } catch (IllegalArgumentException e) {
            return DeviceAction.Type.UNKNOWN;
        }
    }

    private static String stringOrNull(JSONObject json, String key) {
        return json.isNull(key) ? null : json.optString(key);
    }
}
