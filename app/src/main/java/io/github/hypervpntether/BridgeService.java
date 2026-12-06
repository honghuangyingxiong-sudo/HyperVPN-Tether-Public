package io.github.hypervpntether;

import android.app.Service;
import android.content.Intent;
import android.os.*;

/** Fixed operations only; no arbitrary shell commands accepted over IPC. */
public final class BridgeService extends Service {
    private final Messenger endpoint = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message m) {
            if (m.what != RootCtl.READ && m.what != RootCtl.SET || m.replyTo == null) return;
            try {
                int uid = getPackageManager().getPackageUid("com.android.settings", 0);
                if (m.sendingUid != uid) return;
            } catch (Exception e) { return; }
            if (m.what == RootCtl.SET && m.arg1 != 0 && m.arg1 != 1) return;
            final Messenger reply = m.replyTo;
            final int token = m.arg2;
            final Boolean value = m.what == RootCtl.SET ? m.arg1 == 1 : null;
            RootCtl.WORK.execute(() -> {
                Bundle b;
                if (!RootCtl.ready(BridgeService.this)) {
                    b = new Bundle(); b.putString("error", "请先打开 HyperVPN Tether 应用，授权并检测 Root");
                } else b = RootCtl.execute(value);
                Message result = Message.obtain(null, RootCtl.RESULT); result.arg2 = token; result.setData(b);
                try { reply.send(result); } catch (RemoteException ignored) {}
            });
        }
    });
    @Override public IBinder onBind(Intent intent) { return endpoint.getBinder(); }
}
