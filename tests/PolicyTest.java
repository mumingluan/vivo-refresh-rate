package com.axuan.refreshrate;

import org.json.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

/** Offline contract tests; never contacts RMS or writes device configuration. */
public final class PolicyTest {
    static int checks;
    static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); checks++; }
    public static void main(String[] args) throws Exception {
        String text = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        RefreshCtl.Policy p = new RefreshCtl.Policy(text);
        check(p.version > 0 && p.titles.size() > 100, "real policy parsed");
        JSONObject original = RefreshCtl.copy(p.titles.get("com.papegames.lysk.cn"));
        JSONObject common = p.titles.get("*"), changes = new JSONObject(), restore = new JSONObject();
        RefreshCtl.override("com.papegames.lysk.cn", p.titles.get("com.papegames.lysk.cn"), common, changes, restore);
        JSONObject changed = changes.getJSONObject("com.papegames.lysk.cn");
        check(changed.getJSONObject("120_-1_0x0").getInt("key_req_fps") == 144, "120 mode override");
        check(changed.getJSONObject("144_-1_0x0").getInt("key_req_fps") == 144, "144 mode override");
        check(!changed.has("90_-1_0x0"), "90 mode untouched");
        check(original.toString().equals(p.titles.get("com.papegames.lysk.cn").toString()), "original unmodified");
        check(changes.length() == 1 && restore.length() == 1, "other packages untouched");
        for (String key : new String[]{"120_-1_0x0", "144_-1_0x0"}) {
            check(restore.getJSONObject("com.papegames.lysk.cn").getJSONObject(key).getInt("key_req_fps") == 120, "restoration stores 120");
            check(changed.getJSONObject(key).getInt("key_extra_flags") == original.getJSONObject(key).getInt("key_extra_flags"), "flags retained");
        }
        RefreshCtl.merge(p, changes); RefreshCtl.merge(p, restore);
        check(original.toString().equals(p.titles.get("com.papegames.lysk.cn").toString()), "round trip restores original");
        JSONObject owned = new JSONObject().put("restore", restore).put("applied", changes);
        check(RefreshCtl.ownedRestore(p, owned).length() == 0, "cloud-replaced items are not restored from stale state");
        RefreshCtl.merge(p, changes);
        check(RefreshCtl.ownedRestore(p, owned).getJSONObject("com.papegames.lysk.cn").length() == 2, "unchanged owned items can be restored");
        p.titles.get("com.papegames.lysk.cn").getJSONObject("120_-1_0x0").put("key_req_fps", 90);
        check(changes.getJSONObject("com.papegames.lysk.cn").getJSONObject("120_-1_0x0").getInt("key_req_fps") == 144, "live policy cannot mutate ownership snapshot");
        check(RefreshCtl.ownedRestore(p, owned).getJSONObject("com.papegames.lysk.cn").length() == 1, "mixed cloud and owned changes handled independently");
        JSONObject legacy = new JSONObject().put("restore", restore);
        check(RefreshCtl.ownedRestore(p, legacy).getJSONObject("com.papegames.lysk.cn").length() == 1, "1.0.0 ownership migration");
        changes = new JSONObject(); restore = new JSONObject();
        RefreshCtl.override("example.unknown", new JSONObject(), common, changes, restore);
        check(changes.getJSONObject("example.unknown").length() == 2, "unknown package adds only high modes");
        check(restore.getJSONObject("example.unknown").getJSONObject("120_-1_0x0").getInt("key_req_fps") == RefreshCtl.fallback(new JSONObject(), common, "120").getInt("key_req_fps"), "unknown package restores common semantics");
        try { new RefreshCtl.Policy(text.replace("touchMinFps=", "futureFormat=")); throw new AssertionError("bad format accepted"); } catch (IllegalStateException expected) { checks++; }
        try { new RefreshCtl.Policy(text.replace("Settings:", "DisablePromotionSettings:")); throw new AssertionError("alternate policy accepted"); } catch (IllegalStateException expected) { checks++; }
        try { RefreshCtl.validate(new JSONArray("[\"com.example;touch /oops\"]")); throw new AssertionError("invalid package accepted"); } catch (IllegalArgumentException expected) { checks++; }
        check(RefreshCtl.validate(new JSONArray("[\"com.example.app\",\"com.example.app\"]")).size() == 1, "duplicates removed");
        for (String pending : new String[]{"Version:1", "Settings:\n#*:\nVersion:1"}) {
            try { new RefreshCtl.Policy(pending); throw new AssertionError("partial boot policy accepted"); }
            catch (RefreshCtl.PolicyNotReadyException expected) { checks++; }
        }
        System.out.println("PASS " + checks + " policy checks");
    }
}
