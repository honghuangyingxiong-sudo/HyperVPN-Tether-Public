package io.github.hypervpntether;

import android.content.Context;
import android.os.Bundle;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

final class RootCtl {
    static final int READ = 1, SET = 2, RESULT = 3;
    static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final String DIR = "/data/adb/modules/vpn-hotspot";
    private static final String CMD = "test -f " + DIR + "/ctl.sh && test ! -e " + DIR + "/disable && test ! -e " + DIR + "/remove && /system/bin/timeout 12 /system/bin/sh " + DIR + "/ctl.sh ";
    static boolean ready(Context c) { return c.getSharedPreferences("bridge", 0).getBoolean("authorized", false); }
    static void ready(Context c, boolean value) { c.getSharedPreferences("bridge", 0).edit().putBoolean("authorized", value).apply(); }
    private static String run(String fixed) throws Exception {
        Process p = new ProcessBuilder("su", "-c", CMD + fixed).redirectErrorStream(true).start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Thread drain = new Thread(() -> {
            try (InputStream in = p.getInputStream()) {
                byte[] buf = new byte[4096]; int n;
                while ((n = in.read(buf)) != -1) if (out.size() < 65536) out.write(buf, 0, n);
            } catch (IOException ignored) {}
        });
        drain.setDaemon(true); drain.start();
        try {
            p.getOutputStream().close();
            if (!p.waitFor(20, TimeUnit.SECONDS)) throw new IOException("Root command timed out");
            drain.join(1000);
            if (drain.isAlive() || p.exitValue() != 0) throw new IOException("Root command failed: check grant and r19 installation");
            String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
            if (!"1".equals(value(text,"ok"))) throw new IOException("Backend rejected request");
            return text;
        } finally { p.destroy(); if (p.isAlive()) p.destroyForcibly(); }
    }
    private static String value(String text, String key) {
        String found = "";
        for (String line : text.split("\\r?\\n")) if (line.startsWith(key + "=")) found = line.substring(key.length()+1).trim();
        return found;
    }
    static Bundle execute(Boolean enabled) {
        Bundle b = new Bundle();
        try {
            if (enabled != null) {
                String set = run(enabled ? "set ENABLED 1" : "set ENABLED 0");
                if (!(enabled ? "1" : "0").equals(value(set,"ENABLED"))) throw new IOException("Backend did not acknowledge setting");
            }
            String text = run("poll");
            String v = value(text,"set_ENABLED");
            if (!"0".equals(v) && !"1".equals(v)) throw new IOException("No valid backend setting");
            if (enabled != null && enabled != "1".equals(v)) throw new IOException("Backend setting changed before confirmation");
            b.putBoolean("ok", true); b.putBoolean("enabled", "1".equals(v));
            b.putString("state", value(text,"state")); b.putString("watchdog", value(text,"watchdog"));
            b.putString("vpn", value(text,"vpn")); b.putString("rules", value(text,"rules"));
            b.putString("route", value(text,"chk_route")); b.putString("nat", value(text,"chk_nat"));
            b.putString("dns", value(text,"chk_dns"));
        } catch (Exception e) { b.putBoolean("ok", false); b.putString("error", e.getMessage()); }
        return b;
    }
}
