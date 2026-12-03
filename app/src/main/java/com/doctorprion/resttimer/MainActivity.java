package com.doctorprion.resttimer;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;

public class MainActivity extends Activity {
    private WebView wv;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        wv = new WebView(this);
        wv.setBackgroundColor(Color.parseColor("#16171a"));
        setContentView(wv);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        wv.addJavascriptInterface(new Bridge(), "Android");
        wv.loadUrl("file:///android_asset/index.html");
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        TimerService.appVisible = true;
        wv.evaluateJavascript("window.onPerm&&onPerm()", null);
    }

    @Override
    protected void onPause() {
        super.onPause();
        TimerService.appVisible = false;
    }

    class Bridge {
        @JavascriptInterface public void start(String name, int sec) { TimerService.start(MainActivity.this, name, sec); }
        @JavascriptInterface public void toggle() { TimerService.toggle(MainActivity.this); }
        @JavascriptInterface public void adjust(int sec) { TimerService.adjust(sec); }
        @JavascriptInterface public void ok() { TimerService.ok(); }
        @JavascriptInterface public String state() { return TimerService.state(); }
        @JavascriptInterface public boolean canOverlay() { return Settings.canDrawOverlays(MainActivity.this); }
        @JavascriptInterface public void askOverlay() {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        }
    }
}
