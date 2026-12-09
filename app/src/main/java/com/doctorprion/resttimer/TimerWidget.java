package com.doctorprion.resttimer;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

// 홈 화면 위젯: 남은 시간·종목명 + −15 / ▶·❚❚ / +15, 알람 중엔 확인 버튼
public class TimerWidget extends AppWidgetProvider {
    private static final String A_MINUS = "com.doctorprion.resttimer.W_MINUS";
    private static final String A_PLUS = "com.doctorprion.resttimer.W_PLUS";
    private static final String A_TOGGLE = "com.doctorprion.resttimer.W_TOGGLE";
    private static final String A_OK = "com.doctorprion.resttimer.W_OK";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        refresh(c);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction();
        if (a == null) return;
        switch (a) {
            case A_MINUS: TimerService.adjust(-15); break;
            case A_PLUS: TimerService.adjust(15); break;
            case A_TOGGLE: TimerService.toggle(c); break;
            case A_OK: TimerService.ok(); break;
            default: return;
        }
        // 멈춘 상태에서 ±15 등으로 남은 시간이 생기면 서비스가 돌아야 위젯·떠있는 창이 갱신됨
        if (TimerService.isActive()) TimerService.ensure(c);
        refresh(c);
    }

    private static PendingIntent act(Context c, String action, int req) {
        Intent i = new Intent(c, TimerWidget.class).setAction(action);
        return PendingIntent.getBroadcast(c, req, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void refresh(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, TimerWidget.class));
        if (ids == null || ids.length == 0) return;

        long left, total;
        boolean run, ring;
        String name;
        synchronized (TimerService.class) {
            left = TimerService.left();
            total = TimerService.totalMs;
            run = TimerService.running;
            ring = TimerService.ringing;
            name = TimerService.name;
        }

        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_timer);
        long base = SystemClock.elapsedRealtime() + (ring ? 0 : left);
        v.setChronometer(R.id.w_time, base, null, run);
        v.setChronometerCountDown(R.id.w_time, true);

        boolean idle = total <= 0 && !run && !ring;
        v.setTextViewText(R.id.w_name, idle ? "종목은 앱에서 선택" : (ring ? "휴식 끝 · " + name : name));
        v.setTextViewText(R.id.w_pp, run ? "❚❚" : "▶");
        v.setViewVisibility(R.id.w_ctrl, ring ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.w_ok, ring ? View.VISIBLE : View.GONE);
        v.setInt(R.id.w_root, "setBackgroundResource", ring ? R.drawable.widget_bg_ring : R.drawable.widget_bg);

        Intent open = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        PendingIntent piOpen = PendingIntent.getActivity(c, 10, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        v.setOnClickPendingIntent(R.id.w_head, piOpen);
        v.setOnClickPendingIntent(R.id.w_minus, act(c, A_MINUS, 1));
        v.setOnClickPendingIntent(R.id.w_plus, act(c, A_PLUS, 2));
        // 한 번도 시작 안 했으면 ▶는 앱 열기
        v.setOnClickPendingIntent(R.id.w_pp, idle ? piOpen : act(c, A_TOGGLE, 3));
        v.setOnClickPendingIntent(R.id.w_ok, act(c, A_OK, 4));

        m.updateAppWidget(ids, v);
    }
}
