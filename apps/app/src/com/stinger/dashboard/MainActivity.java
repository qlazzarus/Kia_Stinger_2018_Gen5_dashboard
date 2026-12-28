package com.stinger.dashboard;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

public final class MainActivity extends Activity {
    /** 대시보드가 화면에 있는 동안에는 DPF 창을 숨긴다. */
    static boolean front;
    private DashView view;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        startService(new Intent(this, DashService.class));
        view = new DashView(this, Core.get(this));
        setContentView(view);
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
