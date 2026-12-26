package com.axuan.refreshrate;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.system.Os;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Short-lived client of the ROM's RMS SDK. No hooks, daemon or transaction IDs. */
public final class RefreshCtl {
    static final File DATA = new File("/data/adb/vivo-refresh-rate");
    static final Pattern ENTRY = Pattern.compile("mode=(\\S+) display=(-?\\d+) resolution=(\\S+) reqFps=(-?\\d+) touchMinFps=(-?\\d+),touchMaxFps=(-?\\d+),priority=(-?\\d+),configBits=0x([0-9a-fA-F]+),dfps=(true|false),brightness=(-?\\d+),gray=(-?\\d+),flags=0x([0-9a-fA-F]+)");
    static final String[] INTS = {"key_req_fps", "key_req_priority", "key_touch_min", "key_touch_max", "key_bringhtness", "key_req_config_bits", "key_extra_flags", "key_req_gray"};
    static final String CONFIG = "apps.json", STATE = "state.json";
    static final class PolicyNotReadyException extends PolicyReadiness.Pending {
        PolicyNotReadyException() { super("无法读取完整 RMS 策略"); }
    }
    static String read(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
    static void write(String name, Object value) throws Exception {
        DATA.mkdirs(); File tmp = new File(DATA, name + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(value.toString().getBytes(StandardCharsets.UTF_8)); out.getFD().sync(); }
        Files.move(tmp.toPath(), new File(DATA, name).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
    static String exec(String... args) throws Exception {
        Process p = new ProcessBuilder(args).redirectErrorStream(true).start();
        ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
        try (InputStream in = p.getInputStream()) { while ((n = in.read(buf)) != -1) out.write(buf, 0, n); }
        String text = out.toString("UTF-8"); if (p.waitFor() != 0) throw new IOException("Command failed: " + text); return text;
    }
    static JSONArray selection() throws Exception { File f = new File(DATA, CONFIG); return f.exists() ? new JSONArray(read(f)) : new JSONArray(); }
    static LinkedHashSet<String> validate(JSONArray values) throws Exception {
        if (values.length() > 500) throw new IllegalArgumentException("最多选择 500 个应用");
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (int i = 0; i < values.length(); i++) {
            String pkg = values.getString(i);
            if (!pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")) throw new IllegalArgumentException("无效包名");
            result.add(pkg);
        }
        return result;
    }
    static final class Policy {
        int version = -1; LinkedHashMap<String, JSONObject> titles = new LinkedHashMap<>();
        Policy(String text) throws Exception {
            String title = null;
            for (String line : text.split("\\r?\\n")) {
                String s = line.trim();
                if (s.equals("DisablePromotionSettings:")) throw new IllegalStateException("当前启用了另一套刷新率策略，保持系统原行为");
                if (s.startsWith("Version:")) { version = Integer.parseInt(s.substring(8).trim()); break; }
                if (s.startsWith("#") && s.endsWith(":")) { title = s.substring(1, s.length() - 1); titles.put(title, new JSONObject()); }
                else if (s.startsWith("mode=")) {
                    Matcher m = ENTRY.matcher(s);
                    if (title == null || !m.matches()) throw new IllegalStateException("不支持的 RMS 策略格式");
                    JSONObject item = new JSONObject();
                    item.put("key_req_fps", Integer.parseInt(m.group(4))); item.put("key_touch_min", Integer.parseInt(m.group(5)));
                    item.put("key_touch_max", Integer.parseInt(m.group(6))); item.put("key_req_priority", Integer.parseInt(m.group(7)));
                    item.put("key_req_config_bits", (int)Long.parseLong(m.group(8), 16)); item.put("key_dfps", Boolean.parseBoolean(m.group(9)));
                    item.put("key_bringhtness", Integer.parseInt(m.group(10))); item.put("key_req_gray", Integer.parseInt(m.group(11)));
                    item.put("key_extra_flags", (int)Long.parseLong(m.group(12), 16));
                    titles.get(title).put(m.group(1) + "_" + m.group(2) + "_" + m.group(3), item);
                }
            }
            if (version < 0 || !titles.containsKey("*") || titles.get("*").length() == 0) throw new PolicyNotReadyException();
        }
    }
    static JSONObject copy(JSONObject x) throws Exception { return new JSONObject(x.toString()); }
    static JSONObject section(JSONObject target, String title) throws Exception {
        if (!target.has(title)) target.put(title, new JSONObject()); return target.getJSONObject(title);
    }
    static void merge(Policy p, JSONObject changes) throws Exception {
        for (Iterator<String> t = changes.keys(); t.hasNext();) {
            String title = t.next(); JSONObject modes = changes.getJSONObject(title);
            if (!p.titles.containsKey(title)) p.titles.put(title, new JSONObject());
            for (Iterator<String> k = modes.keys(); k.hasNext();) { String key = k.next(); p.titles.get(title).put(key, copy(modes.getJSONObject(key))); }
        }
    }
    static boolean same(JSONObject a, JSONObject b) throws Exception {
        if (a == null || b == null) return false;
        for (String field : INTS) if (a.getInt(field) != b.getInt(field)) return false;
        return a.getBoolean("key_dfps") == b.getBoolean("key_dfps");
    }
    static JSONObject ownedRestore(Policy current, JSONObject state) throws Exception {
        JSONObject result = new JSONObject(), originals = state.getJSONObject("restore"), applied = state.optJSONObject("applied");
        for (Iterator<String> titles = originals.keys(); titles.hasNext();) {
            String title = titles.next(); JSONObject modes = originals.getJSONObject(title), actual = current.titles.get(title);
            if (actual == null) continue;
            for (Iterator<String> keys = modes.keys(); keys.hasNext();) {
                String key = keys.next(); JSONObject original = modes.getJSONObject(key), expected = null;
                if (applied != null && applied.has(title)) expected = applied.getJSONObject(title).optJSONObject(key);
                if (expected == null) {
                    // Upgrade recovery for 1.0.0. Only these two fields were changed.
                    expected = copy(original); expected.put("key_req_fps", 144);
                    expected.put("key_req_priority", Math.max(41, original.getInt("key_req_priority")));
                }
                // A cloud update can retain its version while replacing app rules.
                // Restore only entries that still equal our own last write.
                if (same(actual.optJSONObject(key), expected)) section(result, title).put(key, copy(original));
            }
        }
        return result;
    }
    static JSONObject fallback(JSONObject modes, JSONObject common, String mode) throws Exception {
        for (String key : new String[]{mode + "_-1_0x0", "*_-1_0x0"}) if (modes.has(key)) return copy(modes.getJSONObject(key));
        for (String key : new String[]{mode + "_-1_0x0", "*_-1_0x0"}) if (common.has(key)) return copy(common.getJSONObject(key));
        throw new IllegalStateException("没有可用于恢复的默认策略: " + mode);
    }
    static void override(String title, JSONObject modes, JSONObject common, JSONObject delta, JSONObject restore) throws Exception {
        JSONObject originals = section(restore, title), changes = section(delta, title);
        LinkedHashMap<String, JSONObject> entries = new LinkedHashMap<>();
        for (Iterator<String> keys = modes.keys(); keys.hasNext();) { String key = keys.next(); if (key.startsWith("120_") || key.startsWith("144_")) entries.put(key, copy(modes.getJSONObject(key))); }
        for (String mode : new String[]{"120", "144"}) { String key = mode + "_-1_0x0"; if (!entries.containsKey(key)) entries.put(key, fallback(modes, common, mode)); }
        for (Map.Entry<String, JSONObject> entry : entries.entrySet()) {
            JSONObject original = entry.getValue(); originals.put(entry.getKey(), copy(original));
            original.put("key_req_fps", 144); original.put("key_req_priority", Math.max(41, original.getInt("key_req_priority")));
            // The ROM's AppRequest path already includes FLAG_USE_PRIVATE_FPS.
            // Leave power/thermal/global settings and other item fields intact.
            changes.put(entry.getKey(), original);
        }
    }
    static Object[] client() throws Exception {
        IBinder binder = (IBinder)Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "rms");
        if (binder == null || !"com.vivo.rms.IRM".equals(binder.getInterfaceDescriptor())) throw new IllegalStateException("不支持的 RMS 服务");
        Object c = Class.forName("com.vivo.services.rms.sdk.RMNative").getMethod("asInterface", IBinder.class).invoke(null, binder);
        Method method = Class.forName("com.vivo.services.rms.sdk.IRM").getMethod("setBundle", String.class, Bundle.class);
        return new Object[]{c, method};
    }
    static Bundle bundle(JSONObject titles, int version) throws Exception {
        Bundle xml = new Bundle();
        for (Iterator<String> t = titles.keys(); t.hasNext();) {
            String title = t.next(); JSONObject modes = titles.getJSONObject(title); Bundle result = new Bundle();
            for (Iterator<String> k = modes.keys(); k.hasNext();) {
                String key = k.next(); JSONObject item = modes.getJSONObject(key); Bundle b = new Bundle();
                for (String field : INTS) b.putInt(field, item.getInt(field));
                b.putBoolean("key_dfps", item.getBoolean("key_dfps")); result.putBundle(key, b);
            }
            xml.putBundle(title, result);
        }
        Bundle b = new Bundle(); b.putBundle("key_xml_settings", xml); b.putBoolean("key_pending", true); b.putInt("key_version", version); return b;
    }
    static void send(String encoded) throws Exception {
        JSONObject payload = new JSONObject(new String(Base64.decode(encoded, Base64.DEFAULT), StandardCharsets.UTF_8));
        Bundle b = bundle(payload.getJSONObject("changes"), payload.getInt("version"));
        Os.setuid(1000); // RMS requires system UID. This child exits after one Binder call.
        Object[] c = client();
        if (!Boolean.TRUE.equals(((Method)c[1]).invoke(c[0], "key_app_fps_settings", b))) throw new IllegalStateException("RMS 拒绝了配置");
        System.out.println("OK");
    }
    static void apply(JSONArray values) throws Exception {
        LinkedHashSet<String> apps = validate(values);
        Set<String> installed = new HashSet<>(Arrays.asList(exec("/system/bin/pm", "list", "packages", "--user", "0").split("\\r?\\n")));
        for (String pkg : apps) if (!installed.contains("package:" + pkg)) throw new IllegalArgumentException("应用未安装: " + pkg);
        String display = exec("/system/bin/dumpsys", "rms", "--display");
        if (!Pattern.compile("fps=144(?:[,.}])").matcher(display).find()) throw new IllegalStateException("当前屏幕没有 144Hz 模式");
        Policy p = new Policy(exec("/system/bin/dumpsys", "rms", "--display", "--window-settings")); client();
        String boot = read(new File("/proc/sys/kernel/random/boot_id")).trim() + ":" + exec("/system/bin/pidof", "system_server").trim();
        JSONObject delta = new JSONObject(), restore = new JSONObject(); File oldFile = new File(DATA, STATE);
        if (oldFile.exists()) {
            JSONObject old = new JSONObject(read(oldFile));
            if (boot.equals(old.optString("boot"))) { delta = ownedRestore(p, old); merge(p, delta); }
        }
        JSONObject common = p.titles.get("*");
        for (String pkg : apps) {
            JSONObject modes = p.titles.get(pkg); override(pkg, modes == null ? new JSONObject() : modes, common, delta, restore);
            for (Map.Entry<String, JSONObject> e : p.titles.entrySet()) if (e.getKey().startsWith(pkg + "/")) override(e.getKey(), e.getValue(), common, delta, restore);
        }
        // Save recovery state before touching RMS; failed calls can be safely retried.
        JSONObject recovery = copy(delta);
        for (Iterator<String> t = restore.keys(); t.hasNext();) {
            String title = t.next(); JSONObject modes = restore.getJSONObject(title), dst = section(recovery, title);
            for (Iterator<String> k = modes.keys(); k.hasNext();) { String key = k.next(); dst.put(key, modes.getJSONObject(key)); }
        }
        write(STATE, new JSONObject().put("boot", boot).put("version", p.version).put("restore", recovery).put("applied", delta));
        if (delta.length() > 0) {
            JSONObject payload = new JSONObject().put("version", p.version).put("changes", delta);
            String encoded = Base64.encodeToString(payload.toString().getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
            Process child = new ProcessBuilder("/system/bin/app_process", "/system/bin", RefreshCtl.class.getName(), "send").redirectErrorStream(true).start();
            try (OutputStream out = child.getOutputStream()) { out.write(encoded.getBytes(StandardCharsets.UTF_8)); }
            ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
            while ((n = child.getInputStream().read(buf)) != -1) output.write(buf, 0, n);
            if (child.waitFor() != 0 || !output.toString("UTF-8").trim().equals("OK")) throw new IllegalStateException("应用失败: " + output.toString("UTF-8"));
            Policy verified = new Policy(exec("/system/bin/dumpsys", "rms", "--display", "--window-settings"));
            if (verified.version != p.version) throw new IllegalStateException("系统刚更新了云策略，请重新应用");
            for (Iterator<String> t = delta.keys(); t.hasNext();) {
                String title = t.next(); JSONObject expected = delta.getJSONObject(title), actual = verified.titles.get(title);
                for (Iterator<String> k = expected.keys(); k.hasNext();) {
                    String key = k.next(); JSONObject item = expected.getJSONObject(key);
                    if (actual == null || !actual.has(key)) throw new IllegalStateException("策略校验失败: " + title);
                    for (String field : INTS) if (item.getInt(field) != actual.getJSONObject(key).getInt(field)) throw new IllegalStateException("策略被系统覆盖: " + title);
                    if (item.getBoolean("key_dfps") != actual.getJSONObject(key).getBoolean("key_dfps")) throw new IllegalStateException("DFPS 校验失败");
                }
            }
        }
        write(STATE, new JSONObject().put("boot", boot).put("version", p.version).put("restore", restore).put("applied", delta)); write(CONFIG, new JSONArray(apps));
        System.out.println(new JSONObject().put("ok", true).put("selected", new JSONArray(apps)).put("policyVersion", p.version).put("message", "已应用。切出并重新进入目标应用后生效"));
    }
    static String fingerprint(Policy p) throws Exception {
        StringBuilder b = new StringBuilder().append(p.version);
        for (String title : new TreeSet<>(p.titles.keySet())) {
            b.append(title); JSONObject modes = p.titles.get(title); TreeSet<String> keys = new TreeSet<>();
            for (Iterator<String> i = modes.keys(); i.hasNext();) keys.add(i.next());
            for (String key : keys) b.append(key).append(modes.getJSONObject(key));
        }
        return b.toString();
    }
    static void bootApply() throws Exception {
        if (selection().length() == 0) return;
        // Wait for unlock and a settled policy. boot_completed alone is too early
        // for vivo's delayed app-policy load, even with the final version number.
        long deadline = System.nanoTime() + 120_000_000_000L;
        while (!exec("/system/bin/am", "get-started-user-state", "0").trim().equals("RUNNING_UNLOCKED")) {
            if (System.nanoTime() >= deadline) throw new IllegalStateException("等待用户解锁超时，解锁后可手动应用");
            Thread.sleep(4000);
        }
        Thread.sleep(15000);
        PolicyReadiness.await(new PolicyReadiness.Reader() {
            public String snapshot() throws Exception {
                return fingerprint(new Policy(exec("/system/bin/dumpsys", "rms", "--display", "--window-settings")));
            }
        }, new PolicyReadiness.Clock() {
            public long now() { return System.nanoTime(); }
            public void sleep(long millis) throws InterruptedException { Thread.sleep(millis); }
        }, deadline);
        apply(selection());
        // Two bounded follow-ups cover delayed startup/cloud batches, then exit.
        for (long delay : new long[]{15000, 30000}) { Thread.sleep(delay); apply(selection()); }
    }
    static void list() throws Exception {
        if (Looper.myLooper() == null) Looper.prepareMainLooper();
        Class<?> at = Class.forName("android.app.ActivityThread"); Object thread = at.getMethod("systemMain").invoke(null);
        Context context = (Context)at.getMethod("getSystemContext").invoke(thread); PackageManager pm = context.getPackageManager(); JSONArray apps = new JSONArray();
        HashSet<String> listed = new HashSet<>();
        for (ApplicationInfo info : pm.getInstalledApplications(0)) {
            if ((info.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
            String label; try { label = String.valueOf(info.loadLabel(pm)); } catch (Throwable e) { label = info.packageName; }
            apps.put(new JSONObject().put("packageName", info.packageName).put("label", label));
            listed.add(info.packageName);
        }
        JSONArray chosen = selection();
        for (String pkg : validate(chosen)) if (!listed.contains(pkg)) apps.put(new JSONObject().put("packageName", pkg).put("label", pkg + "（已卸载或系统应用）"));
        System.out.println(new JSONObject().put("apps", apps).put("selected", chosen));
    }
    static String input() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
        while ((n = System.in.read(buf)) != -1) { out.write(buf, 0, n); if (out.size() > 1024*1024) throw new IOException("Input too large"); }
        return out.toString("UTF-8").trim();
    }
    public static void main(String[] args) {
        try {
            String command = args.length == 0 ? "status" : args[0];
            switch (command) {
                case "send": send(input()); break;
                case "list": list(); break;
                case "apply": apply(args.length > 1 ? new JSONArray(new String(Base64.decode(args[1], Base64.DEFAULT), StandardCharsets.UTF_8)) : selection()); break;
                case "boot-apply": bootApply(); break;
                case "restore": apply(new JSONArray()); break;
                case "status": System.out.println(new JSONObject().put("selected", selection())); break;
                case "probe": Object[] c = client(); System.out.println(c[0].getClass().getName()); break;
                default: throw new IllegalArgumentException("未知命令");
            }
            System.exit(0);
        } catch (Throwable e) { while (e.getCause() != null) e = e.getCause(); System.err.println("RefreshCtl: " + e); System.exit(1); }
    }
}
