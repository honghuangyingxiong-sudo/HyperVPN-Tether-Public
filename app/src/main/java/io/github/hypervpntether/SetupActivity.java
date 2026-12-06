package io.github.hypervpntether;

import android.app.Activity;
import android.os.*;
import android.widget.*;
import android.view.ViewGroup;

public final class SetupActivity extends Activity {
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(24 * getResources().getDisplayMetrics().density); l.setPadding(pad,pad,pad,pad);
        TextView text = new TextView(this); text.setTextSize(17);
        text.setText("HyperVPN Tether v0.2\n\n需要已安装并修复的 VPN Hotspot r19。\n在 KernelSU 中为本应用授权 Root；不需要给系统设置授予 Root。\n\n点击下方按钮检测后端（不会修改转发规则）。");
        l.addView(text); Button check = new Button(this); check.setText("授权并检测 Root / 后端"); l.addView(check);
        TextView status = new TextView(this); status.setText(RootCtl.ready(this) ? "已记录授权检测成功；可重新检测。" : "尚未检测"); l.addView(status);
        setContentView(l, new ViewGroup.LayoutParams(-1,-1));
        check.setOnClickListener(v -> {
            check.setEnabled(false); status.setText("正在检测…");
            RootCtl.WORK.execute(() -> {
                Bundle result = RootCtl.execute(null); boolean ok = result.getBoolean("ok"); RootCtl.ready(this,ok);
                runOnUiThread(() -> { if (isDestroyed()) return; check.setEnabled(true);
                    status.setText(ok ? "后端连接成功。\n共享开关："+(result.getBoolean("enabled")?"开启":"关闭")+"\n状态："+result.getString("state")+"\n现在可以进入系统个人热点。" : "检测失败："+result.getString("error")); });
            });
        });
    }
}
