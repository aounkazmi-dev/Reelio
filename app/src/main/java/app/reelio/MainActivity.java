package app.reelio;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** A small, local-first dashboard for Reelio. */
public final class MainActivity extends Activity {
    private static final int BG = Color.rgb(246, 244, 239);
    private static final int SURFACE = Color.rgb(255, 255, 255);
    private static final int TEXT = Color.rgb(37, 47, 49);
    private static final int MUTED = Color.rgb(108, 119, 117);
    private static final int SAGE = Color.rgb(76, 125, 106);
    private static final int SAGE_LIGHT = Color.rgb(225, 239, 232);
    private static final int AMBER = Color.rgb(176, 117, 69);
    private static final int LINE = Color.rgb(230, 229, 222);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView countText;
    private TextView countCaption;
    private TextView limitValue;
    private TextView protectionStatus;
    private TextView scheduleSummary;
    private TextView startTime;
    private TextView endTime;
    private TextView serviceDot;
    private ProgressBar progressBar;
    private Switch scheduleSwitch;
    private Button serviceButton;

    private final Runnable refreshRunnable = new Runnable() {
        @Override public void run() {
            refreshValues();
            handler.postDelayed(this, 1500L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        PreferenceStore.prepareDay(this);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        buildScreen();
        refreshValues();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshValues();
        handler.removeCallbacks(refreshRunnable);
        handler.post(refreshRunnable);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refreshRunnable);
        super.onPause();
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(BG);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(14), dp(20), dp(28));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));

        LinearLayout brandRow = row();
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        brandRow.addView(logo, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout brandCopy = column();
        brandCopy.setPadding(dp(11), 0, 0, 0);
        brandCopy.addView(text("Reelio", 21, TEXT, true));
        TextView tagline = text("A little more time for you", 13, MUTED, false);
        LinearLayout.LayoutParams taglineParams = params(-2, -2);
        taglineParams.topMargin = dp(2);
        brandCopy.addView(tagline, taglineParams);
        brandRow.addView(brandCopy, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(brandRow, bottomGap(-1, -2, 22));

        LinearLayout todayCard = card();
        LinearLayout todayHeader = row();
        todayHeader.setGravity(Gravity.CENTER_VERTICAL);
        todayHeader.addView(text("TODAY", 12, MUTED, true), new LinearLayout.LayoutParams(0, -2, 1f));
        todayHeader.addView(text("Resets at midnight", 12, MUTED, false));
        todayCard.addView(todayHeader);

        LinearLayout countRow = row();
        countRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout countColumn = column();
        countText = text("0", 60, TEXT, true);
        countText.setIncludeFontPadding(false);
        countColumn.addView(countText);
        countCaption = text("Reels watched", 14, MUTED, false);
        LinearLayout.LayoutParams captionParams = params(-2, -2);
        captionParams.topMargin = dp(3);
        countColumn.addView(countCaption, captionParams);
        countRow.addView(countColumn, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView pet = new ImageView(this);
        pet.setImageResource(R.drawable.reelio_pet);
        pet.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pet.setContentDescription("Reelio, your focus cat");
        countRow.addView(pet, new LinearLayout.LayoutParams(dp(104), dp(116)));
        LinearLayout.LayoutParams countRowParams = params(-1, -2);
        countRowParams.topMargin = dp(11);
        todayCard.addView(countRow, countRowParams);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(ColorStateList.valueOf(SAGE));
        progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(SAGE_LIGHT));
        LinearLayout.LayoutParams progressParams = params(-1, dp(6));
        progressParams.topMargin = dp(8);
        todayCard.addView(progressBar, progressParams);

        LinearLayout goalRow = row();
        goalRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView goalLabel = text("Daily limit", 14, TEXT, true);
        goalRow.addView(goalLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        Button minus = stepButton("−");
        minus.setContentDescription("Lower daily limit");
        minus.setOnClickListener(v -> changeLimit(-5));
        goalRow.addView(minus, new LinearLayout.LayoutParams(dp(40), dp(38)));
        limitValue = text("35", 15, TEXT, true);
        limitValue.setGravity(Gravity.CENTER);
        goalRow.addView(limitValue, new LinearLayout.LayoutParams(dp(44), -2));
        Button plus = stepButton("+");
        plus.setContentDescription("Raise daily limit");
        plus.setOnClickListener(v -> changeLimit(5));
        goalRow.addView(plus, new LinearLayout.LayoutParams(dp(40), dp(38)));
        LinearLayout.LayoutParams goalParams = params(-1, -2);
        goalParams.topMargin = dp(16);
        todayCard.addView(goalRow, goalParams);
        page.addView(todayCard, bottomGap(-1, -2, 16));

        LinearLayout quietCard = card();
        LinearLayout quietHeader = row();
        quietHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout quietCopy = column();
        quietCopy.addView(text("Quiet hours", 18, TEXT, true));
        scheduleSummary = text("Pause Reels during your focus time", 13, MUTED, false);
        LinearLayout.LayoutParams summaryParams = params(-1, -2);
        summaryParams.topMargin = dp(4);
        quietCopy.addView(scheduleSummary, summaryParams);
        quietHeader.addView(quietCopy, new LinearLayout.LayoutParams(0, -2, 1f));

        scheduleSwitch = new Switch(this);
        scheduleSwitch.setShowText(false);
        scheduleSwitch.setChecked(PreferenceStore.scheduleEnabled(this));
        scheduleSwitch.setThumbTintList(new ColorStateList(
                new int[][] { new int[] { android.R.attr.state_checked }, new int[] {} },
                new int[] { SAGE, Color.rgb(188, 193, 187) }));
        scheduleSwitch.setTrackTintList(new ColorStateList(
                new int[][] { new int[] { android.R.attr.state_checked }, new int[] {} },
                new int[] { SAGE_LIGHT, Color.rgb(224, 225, 220) }));
        quietHeader.addView(scheduleSwitch);
        quietCard.addView(quietHeader);

        LinearLayout timeRow = row();
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        timeRow.addView(timeChoice("FROM", true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView arrow = text("→", 18, MUTED, false);
        arrow.setGravity(Gravity.CENTER);
        timeRow.addView(arrow, new LinearLayout.LayoutParams(dp(34), dp(56)));
        timeRow.addView(timeChoice("UNTIL", false), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams timeParams = params(-1, -2);
        timeParams.topMargin = dp(15);
        quietCard.addView(timeRow, timeParams);

        TextView repeatNote = text("Repeats daily. An earlier end time runs overnight.", 12, MUTED, false);
        LinearLayout.LayoutParams repeatParams = params(-1, -2);
        repeatParams.topMargin = dp(11);
        quietCard.addView(repeatNote, repeatParams);
        scheduleSwitch.setOnCheckedChangeListener((button, checked) -> {
            PreferenceStore.setScheduleEnabled(this, checked);
            refreshValues();
        });
        page.addView(quietCard, bottomGap(-1, -2, 16));

        LinearLayout protectionCard = card();
        LinearLayout protectionRow = row();
        protectionRow.setGravity(Gravity.CENTER_VERTICAL);
        serviceDot = text("●", 12, MUTED, true);
        protectionRow.addView(serviceDot, new LinearLayout.LayoutParams(dp(18), -2));
        LinearLayout protectionCopy = column();
        protectionCopy.addView(text("Protection", 16, TEXT, true));
        protectionStatus = text("Enable access to count and block Reels", 13, MUTED, false);
        LinearLayout.LayoutParams statusParams = params(-1, -2);
        statusParams.topMargin = dp(3);
        protectionCopy.addView(protectionStatus, statusParams);
        protectionRow.addView(protectionCopy, new LinearLayout.LayoutParams(0, -2, 1f));
        protectionCard.addView(protectionRow);

        serviceButton = primaryButton("Enable access");
        serviceButton.setOnClickListener(v -> openAccessibilitySettings());
        LinearLayout.LayoutParams serviceButtonParams = params(-1, dp(46));
        serviceButtonParams.topMargin = dp(16);
        protectionCard.addView(serviceButton, serviceButtonParams);
        page.addView(protectionCard, bottomGap(-1, -2, 15));

        TextView footer = text("Your counter resets each day. Everything stays on this phone.", 12, MUTED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams footerParams = params(-1, -2);
        footerParams.topMargin = dp(2);
        page.addView(footer, footerParams);

        setContentView(scroll);
    }

    private LinearLayout timeChoice(String label, boolean isStart) {
        LinearLayout choice = column();
        choice.setPadding(dp(14), dp(10), dp(14), dp(10));
        choice.setBackground(round(BG, dp(14)));
        choice.setClickable(true);
        choice.setFocusable(true);
        choice.addView(text(label, 10, MUTED, true));
        TextView time = text("8:00 PM", 15, TEXT, true);
        LinearLayout.LayoutParams timeParams = params(-1, -2);
        timeParams.topMargin = dp(4);
        choice.addView(time, timeParams);
        if (isStart) startTime = time;
        else endTime = time;
        choice.setContentDescription(isStart ? "Set quiet hours start time" : "Set quiet hours end time");
        choice.setOnClickListener(v -> showTimePicker(isStart));
        return choice;
    }

    private void showTimePicker(boolean isStart) {
        int minutes = isStart ? PreferenceStore.scheduleStart(this) : PreferenceStore.scheduleEnd(this);
        new TimePickerDialog(this, (picker, hour, minute) -> {
            PreferenceStore.setScheduleTime(this, isStart, hour, minute);
            refreshValues();
        }, minutes / 60, minutes % 60,
                android.text.format.DateFormat.is24HourFormat(this)).show();
    }

    private void changeLimit(int delta) {
        PreferenceStore.setDailyLimit(this, PreferenceStore.dailyLimit(this) + delta);
        refreshValues();
    }

    private void openAccessibilitySettings() {
        if (!isServiceEnabled() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            new AlertDialog.Builder(this)
                    .setTitle("Android needs one extra step")
                    .setMessage("Because Reelio was installed from an APK, Android blocks Accessibility at first.\n\n"
                            + "1. Tap Open app info.\n"
                            + "2. Tap ⋮ > Allow restricted settings and confirm.\n"
                            + "3. Return to Reelio and tap Set up access again.\n"
                            + "4. Choose Reelio under Downloaded apps and switch it on.\n\n"
                            + "Reelio reads Instagram's screen on this phone to count and pause Reels. It does not collect screen content.")
                    .setPositiveButton("Open app info", (dialog, which) -> openAppInfo())
                    .setNegativeButton("Accessibility settings", (dialog, which) -> launchAccessibilitySettings())
                    .show();
            return;
        }
        launchAccessibilitySettings();
    }

    private void openAppInfo() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception ignored) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void launchAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Exception ignored) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void refreshValues() {
        if (countText == null) return;
        int count = PreferenceStore.todayCount(this);
        int limit = PreferenceStore.dailyLimit(this);
        countText.setText(String.valueOf(count));
        countCaption.setText(count == 1 ? "Reel watched" : "Reels watched");
        limitValue.setText(String.valueOf(limit));
        progressBar.setProgress(Math.min(100, Math.round(100f * count / Math.max(1, limit))));
        startTime.setText(PreferenceStore.formatTime(this, PreferenceStore.scheduleStart(this)));
        endTime.setText(PreferenceStore.formatTime(this, PreferenceStore.scheduleEnd(this)));

        boolean enabled = isServiceEnabled();
        protectionStatus.setText(enabled
                ? "Counting and blocking on this phone"
                : Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        ? "Allow Android's restricted settings to continue"
                        : "Enable access to count and block Reels");
        protectionStatus.setTextColor(enabled ? SAGE : MUTED);
        serviceDot.setTextColor(enabled ? SAGE : AMBER);
        serviceButton.setText(enabled ? "Manage accessibility access"
                : Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ? "Set up access" : "Enable access");

        boolean scheduleEnabled = PreferenceStore.scheduleEnabled(this);
        boolean scheduleActive = PreferenceStore.isScheduledNow(this);
        if (scheduleEnabled && scheduleActive) {
            scheduleSummary.setText("Reels are paused until "
                    + PreferenceStore.formatTime(this, PreferenceStore.scheduleEnd(this)));
        } else if (scheduleEnabled) {
            scheduleSummary.setText("Repeats daily during your focus hours");
        } else {
            scheduleSummary.setText("Pause Reels during your focus time");
        }
    }

    private boolean isServiceEnabled() {
        String enabledServices = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (TextUtils.isEmpty(enabledServices)) return false;
        TextUtils.SimpleStringSplitter splitter = new TextUtils.SimpleStringSplitter(':');
        splitter.setString(enabledServices);
        String expected = new ComponentName(this, ReelMonitorService.class).flattenToString();
        while (splitter.hasNext()) {
            if (expected.equalsIgnoreCase(splitter.next())) return true;
        }
        return false;
    }

    private LinearLayout card() {
        LinearLayout view = column();
        view.setPadding(dp(18), dp(17), dp(18), dp(17));
        view.setBackground(round(SURFACE, dp(22)));
        return view;
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.HORIZONTAL);
        return view;
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private Button stepButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(19);
        button.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
        button.setTextColor(TEXT);
        button.setAllCaps(false);
        button.setPadding(0, 0, 0, 0);
        button.setMinHeight(0);
        button.setMinWidth(0);
        button.setBackground(round(BG, dp(12)));
        return button;
    }

    private Button primaryButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackground(round(SAGE, dp(14)));
        return button;
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return view;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(radius);
        return shape;
    }

    private LinearLayout.LayoutParams params(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    private LinearLayout.LayoutParams bottomGap(int width, int height, int marginDp) {
        LinearLayout.LayoutParams result = params(width, height);
        result.bottomMargin = dp(marginDp);
        return result;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
