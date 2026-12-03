package app.reelio;

import android.app.TimePickerDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import android.app.Activity;

public final class MainActivity extends Activity {
    private static final int BG = Color.rgb(11, 17, 24);
    private static final int CARD = Color.rgb(22, 31, 41);
    private static final int CARD_SOFT = Color.rgb(27, 39, 48);
    private static final int TEXT = Color.rgb(238, 246, 243);
    private static final int MUTED = Color.rgb(151, 170, 166);
    private static final int ACCENT = Color.rgb(103, 230, 177);
    private static final int WARNING = Color.rgb(255, 198, 114);

    private final Handler handler = new Handler();
    private TextView countText;
    private TextView countLabel;
    private TextView limitText;
    private TextView streakText;
    private TextView serviceStatus;
    private TextView scheduleStatus;
    private TextView blockStatus;
    private ProgressBar progressBar;
    private Switch scheduleSwitch;
    private Button serviceButton;

    private final Runnable refreshRunnable = new Runnable() {
        @Override public void run() {
            refreshValues();
            handler.postDelayed(this, 1200);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        PreferenceStore.prepareDay(this);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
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
        scroll.setBackgroundColor(BG);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(22), dp(22), dp(34));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout brandRow = new LinearLayout(this);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark = text("✓", 18, Color.rgb(16, 37, 31), true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(round(ACCENT, dp(13)));
        brandRow.addView(mark, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout brandCopy = new LinearLayout(this);
        brandCopy.setOrientation(LinearLayout.VERTICAL);
        brandCopy.setPadding(dp(10), 0, 0, 0);
        brandCopy.addView(text("REELGUARD", 13, TEXT, true));
        brandCopy.addView(text("A calmer scroll starts here", 12, MUTED, false));
        brandRow.addView(brandCopy, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView freeTag = text("FREE", 11, ACCENT, true);
        freeTag.setPadding(dp(11), dp(7), dp(11), dp(7));
        freeTag.setBackground(round(Color.rgb(18, 55, 45), dp(30)));
        brandRow.addView(freeTag);
        page.addView(brandRow);

        TextView title = text("Make every\nreel count.", 34, TEXT, true);
        title.setLineSpacing(dp(1), 1f);
        LinearLayout.LayoutParams titleParams = params(-1, -2);
        titleParams.topMargin = dp(30);
        page.addView(title, titleParams);
        TextView subtitle = text("See your habits clearly. Set a limit. Keep your evenings for you.", 15, MUTED, false);
        subtitle.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams subtitleParams = params(-1, -2);
        subtitleParams.topMargin = dp(10);
        subtitleParams.bottomMargin = dp(22);
        page.addView(subtitle, subtitleParams);

        LinearLayout counterCard = card();
        LinearLayout countHeader = new LinearLayout(this);
        countHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView today = text("TODAY'S REELS", 12, MUTED, true);
        countHeader.addView(today, new LinearLayout.LayoutParams(0, -2, 1f));
        streakText = text("✦ 0 day streak", 12, WARNING, true);
        countHeader.addView(streakText);
        counterCard.addView(countHeader);

        LinearLayout countRow = new LinearLayout(this);
        countRow.setGravity(Gravity.BOTTOM | Gravity.CENTER_VERTICAL);
        countText = text("0", 62, ACCENT, true);
        countRow.addView(countText);
        countLabel = text(" reels watched", 14, MUTED, false);
        LinearLayout.LayoutParams countLabelParams = params(-2, -2);
        countLabelParams.leftMargin = dp(8);
        countLabelParams.bottomMargin = dp(12);
        countRow.addView(countLabel, countLabelParams);
        LinearLayout.LayoutParams countRowParams = params(-1, -2);
        countRowParams.topMargin = dp(9);
        counterCard.addView(countRow, countRowParams);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        progressBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(43, 58, 62)));
        LinearLayout.LayoutParams progressParams = params(-1, dp(7));
        progressParams.topMargin = dp(1);
        counterCard.addView(progressBar, progressParams);

        LinearLayout goalRow = new LinearLayout(this);
        goalRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView goalLabel = text("Daily limit", 13, MUTED, false);
        goalRow.addView(goalLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        limitText = text("35 reels", 13, TEXT, true);
        goalRow.addView(limitText);
        LinearLayout.LayoutParams goalParams = params(-1, -2);
        goalParams.topMargin = dp(11);
        counterCard.addView(goalRow, goalParams);
        page.addView(counterCard, bottomGap(-1, -2, 15));

        LinearLayout permissionCard = card();
        LinearLayout permissionRow = new LinearLayout(this);
        permissionRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView shield = text("◎", 19, ACCENT, true);
        shield.setGravity(Gravity.CENTER);
        shield.setBackground(round(Color.rgb(18, 55, 45), dp(13)));
        permissionRow.addView(shield, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout permissionCopy = new LinearLayout(this);
        permissionCopy.setOrientation(LinearLayout.VERTICAL);
        permissionCopy.setPadding(dp(12), 0, 0, 0);
        permissionCopy.addView(text("Protection", 15, TEXT, true));
        serviceStatus = text("Turn on access to count and block Reels", 12, MUTED, false);
        LinearLayout.LayoutParams serviceStatusParams = params(-1, -2);
        serviceStatusParams.topMargin = dp(3);
        permissionCopy.addView(serviceStatus, serviceStatusParams);
        permissionRow.addView(permissionCopy, new LinearLayout.LayoutParams(0, -2, 1f));
        permissionCard.addView(permissionRow);

        serviceButton = button("Enable protection", true);
        serviceButton.setOnClickListener(v -> openAccessibilitySettings());
        LinearLayout.LayoutParams serviceButtonParams = params(-1, dp(48));
        serviceButtonParams.topMargin = dp(15);
        permissionCard.addView(serviceButton, serviceButtonParams);
        TextView permissionNote = text("This permission lets Reelio recognize the Reels screen and place a block screen over Instagram. Screen content stays on this device.", 11, MUTED, false);
        permissionNote.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams permissionNoteParams = params(-1, -2);
        permissionNoteParams.topMargin = dp(11);
        permissionCard.addView(permissionNote, permissionNoteParams);
        page.addView(permissionCard, bottomGap(-1, -2, 15));

        LinearLayout limitCard = card();
        limitCard.addView(text("Daily limit", 18, TEXT, true));
        TextView limitHelp = text("Choose how many Reels fit into your day.", 13, MUTED, false);
        LinearLayout.LayoutParams limitHelpParams = params(-1, -2);
        limitHelpParams.topMargin = dp(5);
        limitCard.addView(limitHelp, limitHelpParams);

        LinearLayout stepper = new LinearLayout(this);
        stepper.setGravity(Gravity.CENTER_VERTICAL);
        stepper.setPadding(dp(8), dp(7), dp(8), dp(7));
        stepper.setBackground(round(CARD_SOFT, dp(14)));
        Button minus = smallButton("−");
        minus.setOnClickListener(v -> changeLimit(-5));
        stepper.addView(minus, new LinearLayout.LayoutParams(dp(44), dp(42)));
        TextView amount = text("35", 17, TEXT, true);
        amount.setGravity(Gravity.CENTER);
        amount.setTag("limitAmount");
        stepper.addView(amount, new LinearLayout.LayoutParams(0, -2, 1f));
        Button plus = smallButton("+");
        plus.setOnClickListener(v -> changeLimit(5));
        stepper.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(42)));
        LinearLayout.LayoutParams stepperParams = params(-1, -2);
        stepperParams.topMargin = dp(16);
        limitCard.addView(stepper, stepperParams);
        page.addView(limitCard, bottomGap(-1, -2, 15));

        LinearLayout scheduleCard = card();
        LinearLayout scheduleHeader = new LinearLayout(this);
        scheduleHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout scheduleCopy = new LinearLayout(this);
        scheduleCopy.setOrientation(LinearLayout.VERTICAL);
        scheduleCopy.addView(text("Quiet hours", 18, TEXT, true));
        scheduleStatus = text("Block Reels during your focus time", 13, MUTED, false);
        LinearLayout.LayoutParams scheduleStatusParams = params(-1, -2);
        scheduleStatusParams.topMargin = dp(4);
        scheduleCopy.addView(scheduleStatus, scheduleStatusParams);
        scheduleHeader.addView(scheduleCopy, new LinearLayout.LayoutParams(0, -2, 1f));
        scheduleSwitch = new Switch(this);
        scheduleSwitch.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        scheduleSwitch.setChecked(PreferenceStore.scheduleEnabled(this));
        scheduleSwitch.setOnCheckedChangeListener((button, checked) -> {
            PreferenceStore.setScheduleEnabled(this, checked);
            refreshValues();
        });
        scheduleHeader.addView(scheduleSwitch);
        scheduleCard.addView(scheduleHeader);

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout startColumn = timeColumn("START", true);
        LinearLayout endColumn = timeColumn("END", false);
        timeRow.addView(startColumn, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView arrow = text("→", 19, MUTED, true);
        arrow.setGravity(Gravity.CENTER);
        timeRow.addView(arrow, new LinearLayout.LayoutParams(dp(38), dp(54)));
        timeRow.addView(endColumn, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams timeRowParams = params(-1, -2);
        timeRowParams.topMargin = dp(16);
        scheduleCard.addView(timeRow, timeRowParams);
        TextView overnightNote = text("Repeats every day. An earlier end time runs overnight; matching times block none of the day.", 11, MUTED, false);
        overnightNote.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams overnightParams = params(-1, -2);
        overnightParams.topMargin = dp(12);
        scheduleCard.addView(overnightNote, overnightParams);
        page.addView(scheduleCard, bottomGap(-1, -2, 15));

        LinearLayout statusCard = card();
        statusCard.setOrientation(LinearLayout.HORIZONTAL);
        statusCard.setGravity(Gravity.CENTER_VERTICAL);
        TextView statusMark = text("✦", 17, ACCENT, true);
        statusCard.addView(statusMark);
        blockStatus = text("  No block is active right now.", 13, MUTED, false);
        statusCard.addView(blockStatus, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(statusCard, bottomGap(-1, -2, 16));

        TextView privacyFooter = text("No account. No subscriptions. No data leaves your phone.", 12, MUTED, false);
        privacyFooter.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams footerParams = params(-1, -2);
        footerParams.topMargin = dp(1);
        footerParams.bottomMargin = dp(10);
        page.addView(privacyFooter, footerParams);

        setContentView(scroll);
    }

    private LinearLayout timeColumn(String label, boolean start) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(13), dp(10), dp(13), dp(10));
        column.setBackground(round(CARD_SOFT, dp(12)));
        column.addView(text(label, 10, MUTED, true));
        TextView value = text("8:00 PM", 15, TEXT, true);
        value.setTag(start ? "startTime" : "endTime");
        LinearLayout.LayoutParams valueParams = params(-1, -2);
        valueParams.topMargin = dp(5);
        column.addView(value, valueParams);
        column.setContentDescription(start ? "Set quiet hours start time" : "Set quiet hours end time");
        column.setOnClickListener(v -> showTimePicker(start));
        return column;
    }

    private void showTimePicker(boolean start) {
        int minutes = start ? PreferenceStore.scheduleStart(this) : PreferenceStore.scheduleEnd(this);
        new TimePickerDialog(this, (picker, hour, minute) -> {
            PreferenceStore.setScheduleTime(this, start, hour, minute);
            refreshValues();
        }, minutes / 60, minutes % 60, android.text.format.DateFormat.is24HourFormat(this)).show();
    }

    private void changeLimit(int delta) {
        PreferenceStore.setDailyLimit(this, PreferenceStore.dailyLimit(this) + delta);
        refreshValues();
    }

    private void openAccessibilitySettings() {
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
        int percent = Math.min(100, Math.round(100f * count / Math.max(1, limit)));
        countText.setText(String.valueOf(count));
        countLabel.setText(count == 1 ? " reel watched" : " reels watched");
        progressBar.setProgress(percent);
        limitText.setText(limit + " reels");
        streakText.setText("✦ " + PreferenceStore.streak(this) + " day streak");

        TextView amount = findViewWithTag("limitAmount");
        if (amount != null) amount.setText(String.valueOf(limit));
        TextView start = findViewWithTag("startTime");
        TextView end = findViewWithTag("endTime");
        if (start != null) start.setText(PreferenceStore.formatTime(this, PreferenceStore.scheduleStart(this)));
        if (end != null) end.setText(PreferenceStore.formatTime(this, PreferenceStore.scheduleEnd(this)));

        boolean enabled = isServiceEnabled();
        serviceStatus.setText(enabled
                ? "Counting and enforcing blocks on this device"
                : "Turn on access to count and block Reels");
        serviceStatus.setTextColor(enabled ? ACCENT : MUTED);
        serviceButton.setText(enabled ? "Accessibility protection is on" : "Enable protection");
        serviceButton.setEnabled(!enabled);
        serviceButton.setAlpha(enabled ? 0.72f : 1f);

        if (scheduleSwitch.isChecked() != PreferenceStore.scheduleEnabled(this)) {
            scheduleSwitch.setOnCheckedChangeListener(null);
            scheduleSwitch.setChecked(PreferenceStore.scheduleEnabled(this));
            scheduleSwitch.setOnCheckedChangeListener((button, checked) -> {
                PreferenceStore.setScheduleEnabled(this, checked);
                refreshValues();
            });
        }
        boolean scheduleActive = PreferenceStore.isScheduledNow(this);
        scheduleStatus.setText(PreferenceStore.scheduleEnabled(this)
                ? (scheduleActive ? "Quiet hours are active" : "Scheduled every day")
                : "Block Reels during your focus time");
        boolean atLimit = count >= limit;
        if (scheduleActive) {
            blockStatus.setText("  Quiet hours are active.");
            blockStatus.setTextColor(ACCENT);
        } else if (atLimit) {
            blockStatus.setText("  Your daily limit has been reached.");
            blockStatus.setTextColor(WARNING);
        } else if (!enabled) {
            blockStatus.setText("  Turn on protection to enforce your settings.");
            blockStatus.setTextColor(MUTED);
        } else {
            blockStatus.setText("  No block is active right now.");
            blockStatus.setTextColor(MUTED);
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

    @SuppressWarnings("unchecked")
    private <T extends View> T findViewWithTag(String tag) {
        View root = findViewById(android.R.id.content);
        return root == null ? null : (T) root.findViewWithTag(tag);
    }

    private LinearLayout card() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(dp(18), dp(18), dp(18), dp(18));
        view.setBackground(round(CARD, dp(20)));
        return view;
    }

    private Button button(String label, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setAllCaps(false);
        button.setTextColor(primary ? Color.rgb(16, 37, 31) : TEXT);
        button.setBackground(round(primary ? ACCENT : CARD_SOFT, dp(14)));
        button.setMinHeight(dp(46));
        button.setPadding(dp(14), 0, dp(14), 0);
        return button;
    }

    private Button smallButton(String label) {
        Button button = button(label, false);
        button.setTextSize(22);
        button.setPadding(0, 0, 0, 0);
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
