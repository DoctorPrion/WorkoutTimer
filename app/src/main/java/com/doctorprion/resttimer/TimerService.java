package com.doctorprion.resttimer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

public class TimerService extends Service {
    // ---- 타이머 상태 (앱 화면과 떠있는 창이 공유) ----
    static long endAt, leftMs, totalMs;
    static boolean running, ringing, overlayHidden;
    static String name = "";
    static volatile boolean appVisible = true;

    static synchronized long left() {
        return running ? Math.max(0, endAt - System.currentTimeMillis()) : leftMs;
    }

    static synchronized void start(Context c, String n, int sec) {
        ringing = false;
        overlayHidden = false;
        name = n;
        totalMs = sec * 1000L;
        leftMs = totalMs;
        endAt = System.currentTimeMillis() + leftMs;
        running = true;
        ensure(c);
    }

    static synchronized void toggle(Context c) {
        if (ringing) return;
        if (running) {
            leftMs = left();
            running = false;
        } else {
            if (leftMs <= 0) leftMs = totalMs;
            if (leftMs <= 0) return;
            endAt = System.currentTimeMillis() + leftMs;
            running = true;
            ensure(c);
        }
    }

    static synchronized void adjust(int sec) {
        long d = sec * 1000L;
        long now = System.currentTimeMillis();
        if (running) {
            endAt = Math.max(now, endAt + d);
            totalMs = Math.max(1000, totalMs + d);
        } else if (!ringing) {
            leftMs = Math.max(0, leftMs + d);
            totalMs = Math.max(totalMs, leftMs);
        }
    }

    // 확인: 알람만 끄고 같은 종목 휴식시간으로 다시 대기 → 떠있는 창 유지, ▶ 한 번이면 재시작
    static synchronized void ok() {
        ringing = false;
        leftMs = totalMs;
    }

    // ✕: 창 숨김. 멈춰 있는 상태면 타이머도 정리
    static synchronized void close() {
        overlayHidden = true;
        if (!running) { ringing = false; leftMs = 0; }
    }

    static synchronized boolean isActive() {
        return running || ringing || leftMs > 0;
    }

    static synchronized String state() {
        try {
            JSONObject o = new JSONObject();
            o.put("left", left());
            o.put("total", totalMs);
            o.put("run", running);
            o.put("ring", ringing);
            o.put("name", name);
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    static void ensure(Context c) {
        Intent i = new Intent(c, TimerService.class);
        c.startForegroundService(i);
    }

    // ---- 서비스 ----
    private static final String CH = "rest";
    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private LinearLayout root, ctrl;
    private TextView tvTime, tvName, bPP, bOk;
    private GradientDrawable bg;
    private boolean expanded, tickOn;
    private AudioTrack track;
    private float vol;
    private PowerManager.WakeLock wake;
    private int lastStartId;
    private String widgetSig = "";

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "휴식 타이머", NotificationManager.IMPORTANCE_LOW));
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, CH)
                .setSmallIcon(R.drawable.ic)
                .setContentTitle("휴식 타이머 실행 중")
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
        wake = ((PowerManager) getSystemService(POWER_SERVICE))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "resttimer:tick");
        wake.acquire(3 * 60 * 60 * 1000L);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        lastStartId = startId;
        if (!tickOn) {
            tickOn = true;
            h.post(tick);
        }
        return START_NOT_STICKY;
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            boolean active;
            String sig;
            synchronized (TimerService.class) {
                if (running && endAt - System.currentTimeMillis() <= 0) {
                    running = false;
                    leftMs = 0;
                    ringing = true;
                    overlayHidden = false;
                }
                active = running || ringing || leftMs > 0;
                sig = running + "|" + ringing + "|" + (running ? endAt : leftMs) + "|" + totalMs + "|" + name;
            }
            // 상태가 바뀔 때만 홈 화면 위젯 갱신 (진행 중 숫자는 위젯 Chronometer가 스스로 셈)
            if (!sig.equals(widgetSig)) {
                widgetSig = sig;
                TimerWidget.refresh(TimerService.this);
            }
            if (ringing && track == null) playSound();
            if (!ringing && track != null) stopSound();

            boolean want = active && !appVisible && !overlayHidden && Settings.canDrawOverlays(TimerService.this);
            if (want) {
                showOverlay();
                updateOverlay();
            } else {
                hideOverlay();
            }
            if (!active) {
                tickOn = false;
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf(lastStartId);
                return;
            }
            h.postDelayed(this, ringing ? 100 : 200);
        }
    };

    // ---- 떠있는 창 ----
    private int px(float dp) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics());
    }

    private TextView btn(String t, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(t);
        b.setTextColor(0xFFF0EFEA);
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setMinWidth(px(44));
        b.setMinHeight(px(40));
        b.setPadding(px(8), 0, px(8), 0);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(px(20));
        d.setColor(0x00000000);
        d.setStroke(px(1), 0xFF6A6A70);
        b.setBackground(d);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMargins(px(3), 0, px(3), 0);
        b.setLayoutParams(p);
        return b;
    }

    private void showOverlay() {
        if (root != null) return;
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(px(14), px(8), px(14), px(8));
        bg = new GradientDrawable();
        bg.setCornerRadius(px(18));
        bg.setStroke(px(1), 0xFF6A6A70);
        root.setBackground(bg);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        tvTime = new TextView(this);
        tvTime.setTextColor(0xFFF0EFEA);
        tvTime.setTextSize(32);
        Typeface bebas;
        try { bebas = Typeface.createFromAsset(getAssets(), "fonts/bebas-neue.ttf"); }
        catch (Exception ex) { bebas = Typeface.create("sans-serif-condensed", Typeface.BOLD); }
        tvTime.setTypeface(bebas);
        tvName = new TextView(this);
        tvName.setTextColor(0xFF8B8A90);
        tvName.setTextSize(12);
        tvName.setSingleLine(true);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        tvName.setMaxWidth(px(110));
        tvName.setPadding(px(8), 0, 0, 0);
        row.addView(tvTime);
        row.addView(tvName);
        root.addView(row);

        ctrl = new LinearLayout(this);
        ctrl.setPadding(0, px(6), 0, px(2));
        ctrl.addView(btn("−15", v -> adjust(-15)));
        bPP = btn("❚❚", v -> toggle(this));
        ctrl.addView(bPP);
        ctrl.addView(btn("+15", v -> adjust(15)));
        ctrl.addView(btn("열기", v -> {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(i);
        }));
        ctrl.addView(btn("✕", v -> close()));
        root.addView(ctrl);

        bOk = new TextView(this);
        bOk.setText("확인");
        bOk.setTextColor(0xFF121214);
        bOk.setTextSize(18);
        bOk.setTypeface(Typeface.DEFAULT_BOLD);
        bOk.setGravity(Gravity.CENTER);
        bOk.setMinHeight(px(48));
        GradientDrawable od = new GradientDrawable();
        od.setCornerRadius(px(24));
        od.setColor(0xFFF0EFEA);
        bOk.setBackground(od);
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, -2);
        op.topMargin = px(6);
        bOk.setLayoutParams(op);
        bOk.setOnClickListener(v -> ok());
        root.addView(bOk);

        SharedPreferences sp = getSharedPreferences("ov", MODE_PRIVATE);
        lp = new WindowManager.LayoutParams(-2, -2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = sp.getInt("x", px(16));
        lp.y = sp.getInt("y", px(120));

        root.setOnTouchListener(new View.OnTouchListener() {
            int sx, sy;
            float tx, ty;
            boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = lp.x; sy = lp.y; tx = e.getRawX(); ty = e.getRawY(); moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - tx, dy = e.getRawY() - ty;
                        if (Math.abs(dx) > px(6) || Math.abs(dy) > px(6)) moved = true;
                        if (moved) {
                            lp.x = sx + (int) dx;
                            lp.y = sy + (int) dy;
                            wm.updateViewLayout(root, lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (moved) {
                            getSharedPreferences("ov", MODE_PRIVATE).edit()
                                    .putInt("x", lp.x).putInt("y", lp.y).apply();
                        } else {
                            expanded = !expanded;
                            updateOverlay();
                        }
                        return true;
                }
                return false;
            }
        });
        try {
            wm.addView(root, lp);
        } catch (Exception e) {
            root = null;
        }
    }

    private void updateOverlay() {
        if (root == null) return;
        long s = (left() + 999) / 1000;
        tvTime.setText((s / 60) + ":" + String.format("%02d", s % 60));
        tvName.setText(name);
        bPP.setText(running ? "❚❚" : "▶");
        ctrl.setVisibility((expanded || !running) && !ringing ? View.VISIBLE : View.GONE);
        bOk.setVisibility(ringing ? View.VISIBLE : View.GONE);
        if (ringing) {
            boolean red = (System.currentTimeMillis() / 600) % 2 == 0;
            bg.setColor(red ? 0xFFB3261B : 0xFF000000);
        } else {
            bg.setColor(0xF2121214);
        }
    }

    private void hideOverlay() {
        if (root == null) return;
        try { wm.removeView(root); } catch (Exception ignored) { }
        root = null;
    }

    // ---- 위잉위잉 소리: 음악과 섞여서 재생 (오디오 포커스 요청 안 함 → 음악 안 멈춤) ----
    private void playSound() {
        int sr = 44100;
        int n = (int) (sr * 2.5); // 1.2Hz 흔들림 3주기 → 끊김 없이 반복
        short[] buf = new short[n];
        double ph = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / sr;
            double f = 440 + 70 * Math.sin(2 * Math.PI * 1.2 * t);
            ph += 2 * Math.PI * f / sr;
            double am = 0.7 + 0.3 * Math.sin(2 * Math.PI * 1.2 * t);
            buf[i] = (short) (Math.sin(ph) * am * 0.5 * 32767);
        }
        try {
            AudioAttributes aa = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            AudioFormat af = new AudioFormat.Builder()
                    .setSampleRate(sr)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build();
            track = new AudioTrack(aa, af, n * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
            track.write(buf, 0, n);
            track.setLoopPoints(0, n, -1);
            vol = 0f;
            track.setVolume(vol);
            track.play();
            h.post(fade);
        } catch (Exception e) {
            track = null;
        }
    }

    private final Runnable fade = new Runnable() {
        @Override
        public void run() {
            if (track == null) return;
            vol = Math.min(0.6f, vol + 0.04f);
            track.setVolume(vol);
            if (vol < 0.6f) h.postDelayed(this, 100);
        }
    };

    private void stopSound() {
        h.removeCallbacks(fade);
        if (track == null) return;
        try { track.stop(); } catch (Exception ignored) { }
        track.release();
        track = null;
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        stopSound();
        hideOverlay();
        TimerWidget.refresh(this);
        if (wake != null && wake.isHeld()) wake.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
