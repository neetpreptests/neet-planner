package com.neet.planner;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.*;
import android.os.*;
import android.view.View;
import android.widget.RemoteViews;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class Widget extends AppWidgetProvider {
    public static class Countdown extends Widget {}
    public static class Next extends Widget {}
    public static class Progress extends Widget {}
    public static class Questions extends Widget {}
    public static class Streak extends Widget {}
    public static class Mess extends Widget {}
    public static class Timer extends Widget {}

    private static final Class<?>[] ALL = {Countdown.class, Next.class, Progress.class, Questions.class, Streak.class, Mess.class, Timer.class};
    private static final String TAP = "com.neet.planner.TAP";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("widget", Context.MODE_PRIVATE);
    }

    static synchronized void sync(Context c, String json, long ts, String next, String nextSub) {
        if (ts < prefs(c).getLong("ts", 0)) return; // a widget changed something newer
        prefs(c).edit().putString("j", json).putLong("ts", ts).putString("next", next).putString("nextSub", nextSub).apply();
        refresh(c);
    }

    static synchronized String pull(Context c) {
        String j = prefs(c).getString("j", null);
        if (j == null) return "";
        try {
            return new JSONObject().put("j", j).put("ts", prefs(c).getLong("ts", 0)).toString();
        } catch (JSONException e) {
            return "";
        }
    }

    private static long day(long ms) {
        return Math.floorDiv(ms + TimeZone.getDefault().getOffset(ms), 86400000L);
    }

    private static long midnight(long ms, int addDays) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(ms);
        k.set(Calendar.HOUR_OF_DAY, 0);
        k.set(Calendar.MINUTE, 0);
        k.set(Calendar.SECOND, 0);
        k.set(Calendar.MILLISECOND, 0);
        k.add(Calendar.DATE, addDays);
        return k.getTimeInMillis();
    }

    private static int questions(JSONObject s, long d) {
        JSONArray a = s.optJSONObject("Q") == null ? null : s.optJSONObject("Q").optJSONArray(String.valueOf(d));
        return a == null ? 0 : a.optInt(0) + a.optInt(1);
    }

    private static int marked(JSONObject s, long d) {
        JSONArray m = s.optJSONArray("M");
        for (int i = 0; m != null && i < m.length(); i++) if (m.optLong(i) == d) return i;
        return -1;
    }

    private static synchronized void toggle(Context c, boolean timer) {
        try {
            JSONObject s = new JSONObject(prefs(c).getString("j", ""));
            long now = System.currentTimeMillis();
            if (timer) {
                long on = s.optLong("on");
                if (on > 0) {
                    JSONObject secs = s.getJSONObject("S");
                    while (on < now) { // split at midnight, like the app does
                        long end = Math.min(now, midnight(on, 1));
                        String k = String.valueOf(day(on));
                        secs.put(k, secs.optDouble(k, 0) + (end - on) / 1000.0);
                        on = end;
                    }
                    s.put("on", 0);
                } else s.put("on", now);
            } else {
                int i = marked(s, day(now));
                if (i < 0) s.getJSONArray("M").put(day(now));
                else s.getJSONArray("M").remove(i);
            }
            prefs(c).edit().putString("j", s.toString()).putLong("ts", now).apply();
        } catch (JSONException e) {
            // no data yet: the app has to be opened once
        }
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (!TAP.equals(i.getAction())) {
            super.onReceive(c, i);
            return;
        }
        if (this instanceof Timer) toggle(c, true);
        else {
            long now = System.currentTimeMillis();
            if (now - prefs(c).getLong("armed", 0) < 3000) {
                prefs(c).edit().remove("armed").apply();
                toggle(c, false);
            } else {
                prefs(c).edit().putLong("armed", now).apply();
                Context app = c.getApplicationContext();
                new Handler(Looper.getMainLooper()).postDelayed(() -> refresh(app), 3100);
            }
        }
        refresh(c);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        refresh(c);
    }

    static void refresh(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (Class<?> k : ALL) {
            int[] ids = m.getAppWidgetIds(new ComponentName(c, k));
            if (ids.length > 0) m.updateAppWidget(ids, draw(c, k));
        }
    }

    private static RemoteViews draw(Context c, Class<?> k) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        String title = k == Countdown.class ? "NEET countdown" : k == Next.class ? "Next chapter" : k == Progress.class ? "Chapter progress"
                : k == Questions.class ? "Daily questions" : k == Streak.class ? "Study streak" : k == Mess.class ? "Mess attendance" : "Study timer";
        String value = "", sub = "", button = null;
        v.setTextViewText(R.id.title, title);
        try {
            JSONObject s = new JSONObject(prefs(c).getString("j", ""));
            long now = System.currentTimeMillis(), today = day(now);
            int done = 0, active = 0;
            JSONArray ch = s.getJSONArray("ch");
            for (int i = 0; i < ch.length(); i++) {
                JSONObject x = ch.getJSONObject(i);
                if (x.getJSONArray("h").length() > 0) done++;
                int st = x.optInt("st");
                if (st == 1 || st == 2) active++;
            }
            if (k == Countdown.class) {
                SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                in.setTimeZone(TimeZone.getTimeZone("UTC"));
                SimpleDateFormat out = new SimpleDateFormat("d MMM", Locale.UK);
                out.setTimeZone(TimeZone.getTimeZone("UTC"));
                Date exam = in.parse(s.getString("exam"));
                value = Math.max(0, exam.getTime() / 86400000L - today) + " days";
                sub = "Until " + out.format(exam);
            } else if (k == Next.class) {
                value = prefs(c).getString("next", "");
                sub = prefs(c).getString("nextSub", "");
            } else if (k == Progress.class) {
                value = done + " of 90";
                sub = active + " in progress";
            } else if (k == Questions.class) {
                JSONArray q = s.getJSONObject("Q").optJSONArray(String.valueOf(today));
                value = String.valueOf(questions(s, today));
                sub = "Set 1: " + (q == null ? 0 : q.optInt(0)) + ", Set 2: " + (q == null ? 0 : q.optInt(1));
            } else if (k == Streak.class) {
                long d = questions(s, today) > 0 ? today : today - 1;
                int n = 0;
                while (questions(s, d - n) > 0) n++;
                value = n + (n == 1 ? " day" : " days");
                sub = "Days with questions logged";
            } else if (k == Mess.class) {
                boolean yes = marked(s, today) >= 0;
                value = yes ? "Attended today" : "Not marked";
                button = now - prefs(c).getLong("armed", 0) < 3000 ? "Tap again to confirm" : yes ? "Unmark" : "Mark";
            } else {
                long on = s.optLong("on");
                long ms = (long) (s.getJSONObject("S").optDouble(String.valueOf(today), 0) * 1000);
                if (on > 0) ms += now - Math.max(on, midnight(now, 0));
                v.setViewVisibility(R.id.value, View.GONE);
                v.setViewVisibility(R.id.clock, View.VISIBLE);
                v.setChronometer(R.id.clock, SystemClock.elapsedRealtime() - ms, null, on > 0);
                button = on > 0 ? "Pause" : "Start";
            }
        } catch (Exception e) {
            value = "Open the app once";
        }
        v.setTextViewText(R.id.value, value);
        v.setTextViewText(R.id.sub, sub);
        if (button != null) {
            v.setTextViewText(R.id.button, button);
            v.setViewVisibility(R.id.button, View.VISIBLE);
            v.setOnClickPendingIntent(R.id.button, PendingIntent.getBroadcast(c, 0, new Intent(c, k).setAction(TAP), PendingIntent.FLAG_IMMUTABLE));
        }
        return v;
    }
}
