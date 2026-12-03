package app.reelio;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Local-only settings and daily reel counters shared by the app and monitor service. */
final class PreferenceStore {
    static final String FILE = "reelio_local_data";
    static final String INSTAGRAM_PACKAGE = "com.instagram.android";

    private static final String KEY_DAY = "counter_day";
    private static final String KEY_TODAY = "counter_today";
    private static final String KEY_TOTAL = "counter_total";
    private static final String KEY_LIMIT = "daily_limit";
    private static final String KEY_STREAK = "within_limit_streak";
    private static final String KEY_SCHEDULE_ON = "schedule_enabled";
    private static final String KEY_START = "schedule_start_minute";
    private static final String KEY_END = "schedule_end_minute";
    private static final String DAY_PATTERN = "yyyy-MM-dd";

    private PreferenceStore() { }

    static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static synchronized void prepareDay(Context context) {
        SharedPreferences prefs = preferences(context);
        String today = dayKey(Calendar.getInstance());
        String previousDay = prefs.getString(KEY_DAY, "");
        if (today.equals(previousDay)) return;

        int streak = prefs.getInt(KEY_STREAK, 0);
        if (!previousDay.isEmpty()) {
            if (isYesterday(previousDay)) {
                int previousCount = prefs.getInt(KEY_TODAY, 0);
                int limit = prefs.getInt(KEY_LIMIT, 35);
                streak = previousCount <= limit ? streak + 1 : 0;
            } else {
                streak = 0;
            }
        }

        prefs.edit()
                .putString(KEY_DAY, today)
                .putInt(KEY_TODAY, 0)
                .putInt(KEY_STREAK, streak)
                .apply();
    }

    static synchronized int todayCount(Context context) {
        prepareDay(context);
        return preferences(context).getInt(KEY_TODAY, 0);
    }

    static synchronized int recordReel(Context context) {
        prepareDay(context);
        SharedPreferences prefs = preferences(context);
        int count = prefs.getInt(KEY_TODAY, 0) + 1;
        prefs.edit()
                .putInt(KEY_TODAY, count)
                .putInt(KEY_TOTAL, prefs.getInt(KEY_TOTAL, 0) + 1)
                .apply();
        return count;
    }

    static int dailyLimit(Context context) {
        return preferences(context).getInt(KEY_LIMIT, 35);
    }

    static void setDailyLimit(Context context, int limit) {
        preferences(context).edit().putInt(KEY_LIMIT, Math.max(1, Math.min(999, limit))).apply();
    }

    static int streak(Context context) {
        prepareDay(context);
        return preferences(context).getInt(KEY_STREAK, 0);
    }

    static boolean scheduleEnabled(Context context) {
        return preferences(context).getBoolean(KEY_SCHEDULE_ON, false);
    }

    static void setScheduleEnabled(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(KEY_SCHEDULE_ON, enabled).apply();
    }

    static int scheduleStart(Context context) {
        return preferences(context).getInt(KEY_START, 20 * 60);
    }

    static int scheduleEnd(Context context) {
        return preferences(context).getInt(KEY_END, 0);
    }

    static void setScheduleTime(Context context, boolean start, int hour, int minute) {
        int value = Math.max(0, Math.min(1439, hour * 60 + minute));
        preferences(context).edit().putInt(start ? KEY_START : KEY_END, value).apply();
    }

    static boolean isScheduledNow(Context context) {
        if (!scheduleEnabled(context)) return false;
        Calendar now = Calendar.getInstance();
        int currentMinute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int start = scheduleStart(context);
        int end = scheduleEnd(context);

        if (start == end) return false;
        if (start < end) return currentMinute >= start && currentMinute < end;
        return currentMinute >= start || currentMinute < end;
    }

    static boolean isAtDailyLimit(Context context) {
        return todayCount(context) >= dailyLimit(context);
    }

    static boolean isBlockingNow(Context context) {
        return isScheduledNow(context) || isAtDailyLimit(context);
    }

    static String blockReason(Context context) {
        if (isScheduledNow(context)) return "quiet_hours";
        if (isAtDailyLimit(context)) return "daily_limit";
        return "";
    }

    static String formatTime(Context context, int minutes) {
        Calendar time = Calendar.getInstance();
        time.set(Calendar.HOUR_OF_DAY, minutes / 60);
        time.set(Calendar.MINUTE, minutes % 60);
        time.set(Calendar.SECOND, 0);
        time.set(Calendar.MILLISECOND, 0);
        java.text.DateFormat format = android.text.format.DateFormat.getTimeFormat(context);
        return format.format(time.getTime());
    }

    private static String dayKey(Calendar calendar) {
        return new SimpleDateFormat(DAY_PATTERN, Locale.US).format(calendar.getTime());
    }

    private static boolean isYesterday(String value) {
        Calendar yesterday = Calendar.getInstance();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        String key = new SimpleDateFormat(DAY_PATTERN, Locale.US).format(new Date(yesterday.getTimeInMillis()));
        return key.equals(value);
    }
}
