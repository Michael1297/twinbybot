package io.github.michael1297.twinbybot.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.json.JSONObject;
import org.junit.Test;

public class ProtocolTest {

    @Test
    public void parsesServerResponse() throws Exception {
        ObserveResponse response = ObserveResponse.parse("""
                {"screen":"CHAT","status":"copilot","actions":[
                  {"type":"NOTIFY","title":"Ответ: Анна","text":"Алтай!","delayMs":0,"ref":"draft:7"},
                  {"type":"COPY_TEXT","title":null,"text":"Алтай!","delayMs":0,"ref":"draft:7"},
                  {"type":"SOMETHING_NEW","title":null,"text":null,"delayMs":0,"ref":null}
                ]}""");

        assertEquals("CHAT", response.screen);
        assertEquals(DeviceAction.Type.NOTIFY, response.actions.get(0).type);
        assertEquals(DeviceAction.Type.COPY_TEXT, response.actions.get(1).type);
        assertEquals(DeviceAction.Type.UNKNOWN, response.actions.get(2).type);
        assertNull(response.actions.get(1).title);
        assertEquals("draft:7", response.actions.get(1).ref);
    }

    @Test
    public void snapshotJsonMatchesServerShape() throws Exception {
        Snapshot snapshot = new Snapshot("com.twinby", 1080, 2400, List.of(
                new UiNode("Анна, 27", null, "android.view.View", 40, 1500, 1040, 1560, false, false, false, 3)));

        JSONObject json = snapshot.toJson("phone-1", false);

        assertEquals("phone-1", json.getString("deviceId"));
        assertFalse(json.getBoolean("autoSwipe"));
        JSONObject node = json.getJSONArray("nodes").getJSONObject(0);
        assertEquals("Анна, 27", node.getString("text"));
        assertTrue(node.isNull("contentDescription"));
        assertEquals(1500, node.getJSONObject("bounds").getInt("top"));
    }

    @Test
    public void refTrackerRunsEachActionOnce() {
        RefTracker tracker = new RefTracker(2);
        DeviceAction notify = new DeviceAction(DeviceAction.Type.NOTIFY, "t", "x", 0, "draft:1");
        DeviceAction copy = new DeviceAction(DeviceAction.Type.COPY_TEXT, "t", "x", 0, "draft:1");

        assertTrue(tracker.firstTime(notify));
        assertFalse(tracker.firstTime(notify));
        assertTrue(tracker.firstTime(copy));
        assertTrue(tracker.firstTime(new DeviceAction(DeviceAction.Type.NOTIFY, "t", "x", 0, null)));
        // Capacity 2: the oldest entry is forgotten.
        assertTrue(tracker.firstTime(new DeviceAction(DeviceAction.Type.NOTIFY, "t", "x", 0, "draft:2")));
        assertTrue(tracker.firstTime(notify));
    }
}
