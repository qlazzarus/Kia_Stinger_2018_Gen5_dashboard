package com.stinger.dashboard;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;

public final class MainActivity extends Activity {
    /** 대시보드가 화면에 있는 동안에는 DPF 창을 숨긴다. */
    static boolean front;
    private DashView view;
    private final BroadcastReceiver exit = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            finish();
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        registerReceiver(exit, new IntentFilter(Core.ACTION_EXIT));
        startService(new Intent(this, DashService.class));
        view = new DashView(this, Core.get(this));
        setContentView(view);
    }

    @Override protected void onDestroy() {
        try {
            unregisterReceiver(exit);
        } catch (RuntimeException e) {
            // 등록하지 못했거나 이미 풀린 경우
        }
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        front = true;
        Core.get(this).recheck();
        view.run(true);
    }

    @Override protected void onPause() {
        front = false;
        view.run(false);
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (!view.back()) moveTaskToBack(true);
    }
}
