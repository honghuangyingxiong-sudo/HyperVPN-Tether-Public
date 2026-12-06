package io.github.hypervpntether;

import android.content.*;
import android.os.*;
import java.util.WeakHashMap;
import java.lang.reflect.Proxy;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** Native settings UI, connected to the app-owned root bridge. */
public final class Entry implements IXposedHookLoadPackage {
    private static final String TAG = "HyperVPN-Tether";
    private static final String SETTINGS = "com.android.settings";
    private static final String FRAGMENT = "com.android.settings.MiuiTetherSettings";
    private static final String NATIVE_SWITCH = "com.android.settingslib.miuisettings.preference.CheckBoxPreference";
    private static final String PREF_KEY = "hypervpn_tether_ui_test";
    private static final String GROUP_KEY = "miui_tether_common_category";
    private static final WeakHashMap<Object, Controller> CONTROLLERS = new WeakHashMap<>();
    private static void log(String message) { XposedBridge.log(TAG + ": " + message); }
    private static void error(String where, Throwable t) { log(where + ": " + t); XposedBridge.log(t); }

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (!SETTINGS.equals(lp.packageName)) return;
        final ClassLoader loader = lp.classLoader;
        try {
            XposedHelpers.findAndHookMethod(FRAGMENT, loader, "onCreate", Bundle.class, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (!p.hasThrowable()) inject(p.thisObject, loader, "onCreate");
                }
            });
            log("onCreate hook installed in " + lp.processName);
        } catch (Throwable t) { error("install onCreate", t); }
        try {
            XposedHelpers.findAndHookMethod(FRAGMENT, loader, "onResume", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (!p.hasThrowable()) inject(p.thisObject, loader, "onResume");
                }
            });
            log("onResume fallback installed");
        } catch (Throwable t) { error("install onResume", t); }
        for (String method : new String[]{"onPause", "onDestroy"}) {
            try {
                Class<?> target = XposedHelpers.findClass(FRAGMENT, loader);
                Class<?> owner = target;
                java.lang.reflect.Method lifecycle = null;
                while (owner != null) {
                    try { lifecycle = owner.getDeclaredMethod(method); break; }
                    catch (NoSuchMethodException ignored) { owner = owner.getSuperclass(); }
                }
                if (lifecycle == null) throw new NoSuchMethodException(method);
                XposedBridge.hookMethod(lifecycle, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam p) {
                        if (!target.isInstance(p.thisObject)) return;
                        Controller c = CONTROLLERS.get(p.thisObject); if (c != null) c.stop();
                        if ("onDestroy".equals(method)) CONTROLLERS.remove(p.thisObject);
                    }
                });
            } catch (Throwable t) { error("install " + method, t); }
        }
    }

    private static void inject(Object fragment, ClassLoader loader, String origin) {
        try {
            Object screen = XposedHelpers.callMethod(fragment, "getPreferenceScreen");
            if (screen == null) { log(origin + ": no preference screen yet"); return; }
            Object existing = XposedHelpers.callMethod(screen, "findPreference", PREF_KEY);
            if (existing != null) {
                Controller c = CONTROLLERS.get(fragment); if (c != null) c.start();
                return;
            }
            Object group = XposedHelpers.callMethod(screen, "findPreference", GROUP_KEY);
            if (group == null) { log(origin + ": expected group absent; not injecting"); return; }
            Context context = (Context) XposedHelpers.callMethod(fragment, "getContext");
            if (context == null) { log(origin + ": no context yet"); return; }
            Object reference = XposedHelpers.callMethod(screen, "findPreference", "tether_auto_disable");
            if (reference == null) reference = XposedHelpers.callMethod(screen, "findPreference", "enable_wifi_ap");
            if (reference == null) { log(origin + ": reference preference missing"); return; }
            Context themed = (Context) XposedHelpers.callMethod(reference, "getContext");

            Class<?> switchClass = XposedHelpers.findClass(NATIVE_SWITCH, loader);
            Object pref = XposedHelpers.newInstance(switchClass, themed);
            XposedHelpers.callMethod(pref, "setKey", PREF_KEY);
            XposedHelpers.callMethod(pref, "setTitle", "共享 VPN 连接");
            XposedHelpers.callMethod(pref, "setSummary", "正在读取 VPN 热点后端状态…");
            XposedHelpers.callMethod(pref, "setPersistent", false);
            XposedHelpers.callMethod(pref, "setEnabled", false);
            Controller c = new Controller(context.getApplicationContext(), pref);
            // Append to the verified common category; do not reorder OEM preferences.
            int count = (Integer) XposedHelpers.callMethod(group, "getPreferenceCount");
            int max = -1;
            for (int i = 0; i < count; i++) {
                Object item = XposedHelpers.callMethod(group, "getPreference", i);
                int order = (Integer) XposedHelpers.callMethod(item, "getOrder");
                if (order != Integer.MAX_VALUE) max = Math.max(max, order);
            }
            XposedHelpers.callMethod(pref, "setOrder", max < Integer.MAX_VALUE - 1 ? max + 1 : Integer.MAX_VALUE);
            Class<?> listener = XposedHelpers.findClass("androidx.preference.Preference$OnPreferenceChangeListener", loader);
            Object callback = Proxy.newProxyInstance(loader, new Class<?>[]{listener}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "onPreferenceChange":
                        if (args == null || args.length != 2 || !(args[1] instanceof Boolean)) return false;
                        boolean enabled = (Boolean) args[1];
                        c.send(true, enabled);
                        return false; // update only from actual backend acknowledgement
                    case "equals": return args != null && args.length == 1 && proxy == args[0];
                    case "hashCode": return System.identityHashCode(proxy);
                    case "toString": return TAG + " preference listener";
                    default: return null;
                }
            });
            XposedHelpers.callMethod(pref, "setOnPreferenceChangeListener", callback);
            Object added = XposedHelpers.callMethod(group, "addPreference", pref);
            CONTROLLERS.put(fragment, c); c.start();
            log(origin + ": injected=" + added);
        } catch (Throwable t) { error(origin + " injection", t); }
    }
    private static final class Controller {
        final Context context; final Object pref;
        final Handler handler = new Handler(Looper.getMainLooper());
        Messenger remote; boolean bound, active, busy, changing; int serial;
        final Runnable refresh = () -> send(false, false);
        final Runnable timeout = () -> { if (active && busy) fail("后端响应超时；请检查 Root 授权"); };
        final Messenger replies = new Messenger(new Handler(Looper.getMainLooper()) {
            @Override public void handleMessage(Message m) {
                if (!active || m.what != 3 || m.arg2 != serial) return;
                handler.removeCallbacks(timeout); busy = false; changing = false;
                Bundle b = m.getData();
                if (!b.getBoolean("ok")) { fail(b.getString("error", "后端不可用")); return; }
                boolean enabled = b.getBoolean("enabled");
                XposedHelpers.callMethod(pref,"setChecked",enabled);
                XposedHelpers.callMethod(pref,"setEnabled",true);
                String state = b.getString("state", ""), wd = b.getString("watchdog", "");
                String summary;
                if (!"running".equals(wd)) summary = "后端守护进程未运行，请检查 r19";
                else if (!enabled && "disabled".equals(state)) summary = "已关闭：使用普通个人热点";
                else if (!enabled) summary = "正在恢复普通个人热点…";
                else if ("vpn".equals(state) && "ok".equals(b.getString("route")) && "ok".equals(b.getString("nat")) && "ok".equals(b.getString("dns")) && "ok".equals(b.getString("rules"))) summary = "已开启：VPN 隧道 " + b.getString("vpn", "") + "（规则已就绪）";
                else if ("idle".equals(state)) summary = "已开启：等待个人热点启动";
                else if ("blocked".equals(state)) summary = "已开启：VPN 未连接，断网保护中";
                else if ("passthrough".equals(state)) summary = "已开启：当前后端处于直连模式";
                else summary = "已开启：等待后端应用转发规则";
                XposedHelpers.callMethod(pref,"setSummary",summary);
                schedule();
            }
        });
        final ServiceConnection connection = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder binder) { if (!active) return; remote = new Messenger(binder); handler.removeCallbacks(timeout); busy=false; send(false,false); }
            @Override public void onServiceDisconnected(ComponentName name) { remote=null; fail("后端连接断开"); }
            @Override public void onBindingDied(ComponentName name) { stop(); fail("后端连接失效，请重新进入个人热点"); }
            @Override public void onNullBinding(ComponentName name) { stop(); fail("后端无法连接"); }
        };
        Controller(Context context, Object pref) { this.context=context; this.pref=pref; }
        void start() {
            if (active) return; active=true;
            XposedHelpers.callMethod(pref,"setEnabled",false);
            XposedHelpers.callMethod(pref,"setSummary","正在读取 VPN 热点后端状态…");
            try {
                Intent i = new Intent().setComponent(new ComponentName("io.github.hypervpntether", "io.github.hypervpntether.BridgeService"));
                bound=context.bindService(i,connection,Context.BIND_AUTO_CREATE);
                if (!bound) { fail("无法连接后端，请打开 HyperVPN Tether 应用"); return; }
                busy=true; handler.postDelayed(timeout,25000);
            } catch (Throwable t) { fail("后端绑定失败，请检查模块权限"); error("bind",t); }
        }
        void stop() {
            active=false; busy=false; changing=false; serial++; remote=null;
            handler.removeCallbacks(refresh); handler.removeCallbacks(timeout);
            if (bound) { try { context.unbindService(connection); } catch (Exception ignored) {} bound=false; }
        }
        void send(boolean set, boolean enabled) {
            if (!active || remote==null || busy) return;
            handler.removeCallbacks(refresh); busy=true; changing=set;
            if (set) { XposedHelpers.callMethod(pref,"setEnabled",false); XposedHelpers.callMethod(pref,"setSummary","正在应用 VPN 共享设置…"); }
            try { Message m=Message.obtain(null,set?2:1); m.arg1=enabled?1:0; m.arg2=++serial; m.replyTo=replies; remote.send(m); handler.postDelayed(timeout,45000); }
            catch (RemoteException e) { fail("后端通信失败"); }
        }
        void fail(String why) {
            busy=false; changing=false; serial++; handler.removeCallbacks(timeout);
            XposedHelpers.callMethod(pref,"setEnabled",false); XposedHelpers.callMethod(pref,"setSummary",why);
            log("bridge: " + why); schedule();
        }
        void schedule() { handler.removeCallbacks(refresh); if (active && remote!=null) handler.postDelayed(refresh, 3000); }
    }
}
