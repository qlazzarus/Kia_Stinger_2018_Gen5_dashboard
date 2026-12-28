package com.stinger.dashboard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 내비가 켜지거나 앱이 새 버전으로 바뀌면 서비스를 켠다. */
public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        Core core = Core.get(c);
        if (Intent.ACTION_BOOT_COMPLETED.equals(a)) core.rebooted();
        core.recheck();
        c.startService(new Intent(c, DashService.class));
    }
}
