package app.reelio;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.Locale;

/** Counts likely Reels feed scrolls and applies the local schedule/limit. */
public final class ReelMonitorService extends AccessibilityService {
    private static final int ACCENT = Color.rgb(103, 230, 177);
    private static final int TEXT = Color.rgb(238, 246, 243);
    private static final int MUTED = Color.rgb(167, 185, 180);
    private static final int CARD = Color.rgb(22, 31, 41);
    private static final long COUNT_DEBOUNCE_MS = 650L;

    private WindowManager windowManager;
    private View blockOverlay;
    private TextView counterOverlay;
    private TextView blockTitle;
    private TextView blockMessage;
    private long lastCountAt;
    private boolean wasOnReelsScreen;
    private boolean scheduleCheckRunning;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable scheduleCheck = new Runnable() {
        @Override public void run() {
            if (!wasOnReelsScreen) {
                scheduleCheckRunning = false;
                return;
            }
            String reason = PreferenceStore.blockReason(ReelMonitorService.this);
            if (reason.isEmpty()) {
                hideBlockOverlay();
                showCounterOverlay(PreferenceStore.todayCount(ReelMonitorService.this));
            }
            else showBlockOverlay(reason);
            handler.postDelayed(this, 1200L);
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        CharSequence packageName = event.getPackageName();
        if (packageName == null) return;
        if (!PreferenceStore.INSTAGRAM_PACKAGE.contentEquals(packageName)) {
            if (getPackageName().contentEquals(packageName)) return;
            wasOnReelsScreen = false;
            stopScheduleCheck();
            hideBlockOverlay();
            hideCounterOverlay();
            return;
        }

        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_VIEW_SCROLLED
                && type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            if (wasOnReelsScreen && PreferenceStore.isBlockingNow(this)) {
                showBlockOverlay(PreferenceStore.blockReason(this));
            } else if (wasOnReelsScreen) {
                showCounterOverlay(PreferenceStore.todayCount(this));
            } else if (!wasOnReelsScreen) {
                hideBlockOverlay();
                hideCounterOverlay();
            }
            return;
        }

        boolean wasPreviouslyOnReels = wasOnReelsScreen;
        boolean reelsScreen = isLikelyReelsScreen(root);
        wasOnReelsScreen = reelsScreen;
        if (reelsScreen) startScheduleCheck();
        else stopScheduleCheck();

        if (reelsScreen && PreferenceStore.isBlockingNow(this)) {
            showBlockOverlay(PreferenceStore.blockReason(this));
            return;
        }
        hideBlockOverlay();
        if (reelsScreen) showCounterOverlay(PreferenceStore.todayCount(this));
        else hideCounterOverlay();

        long now = System.currentTimeMillis();
        boolean openedReels = reelsScreen && !wasPreviouslyOnReels;
        // First detected viewer entry counts once. Subsequent reels are counted on a vertical
        // scroll event, while the debounce suppresses duplicate callbacks.
        boolean advancedReel = reelsScreen && type == AccessibilityEvent.TYPE_VIEW_SCROLLED;
        boolean shouldCountEntry = openedReels && now - lastCountAt >= 250L;
        boolean shouldCountScroll = advancedReel && now - lastCountAt >= COUNT_DEBOUNCE_MS;
        if (shouldCountEntry || shouldCountScroll) {
            lastCountAt = now;
            int count = PreferenceStore.recordReel(this);
            showCounterOverlay(count);
            if (count >= PreferenceStore.dailyLimit(this)) {
                showBlockOverlay("daily_limit");
            }
        }
    }

    /**
     * Instagram's accessibility tree changes between releases. Use view IDs when they expose a
     * Reels/Clips container, then fall back to a combination of Reels copy and playback controls.
     */
    private boolean isLikelyReelsScreen(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(root);
        boolean reelId = false;
        boolean reelLabel = false;
        boolean like = false;
        boolean comment = false;
        boolean share = false;
        boolean video = false;
        int inspected = 0;

        while (!pending.isEmpty() && inspected < 700) {
            AccessibilityNodeInfo node = pending.removeFirst();
            inspected++;

            String id = safe(node.getViewIdResourceName());
            String text = safe(node.getText());
            String description = safe(node.getContentDescription());
            String combined = (id + " " + text + " " + description).toLowerCase(Locale.ROOT);

            if (id.contains("reel_viewer") || id.contains("reel_container")
                    || id.contains("reel_pager") || id.contains("reel_item")
                    || id.contains("clips_viewer") || id.contains("clips_container")) {
                reelId = true;
            }
            if (combined.contains("reel by") || combined.contains("reels viewer")
                    || combined.contains("reels feed") || combined.contains("reel, ")) {
                reelLabel = true;
            }
            if (combined.contains("like")) like = true;
            if (combined.contains("comment")) comment = true;
            if (combined.contains("share") || combined.contains("send")) share = true;
            if (combined.contains("video") || combined.contains("audio")
                    || combined.contains("original sound")) video = true;

            for (int i = 0; i < node.getChildCount() && inspected + pending.size() < 700; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) pending.addLast(child);
            }
            node.recycle();
        }

        while (!pending.isEmpty()) pending.removeFirst().recycle();
        return reelId || (reelLabel && (like || comment || share || video));
    }

    private String safe(CharSequence value) {
        return value == null ? "" : value.toString().toLowerCase(Locale.ROOT);
    }

    private void showBlockOverlay(String reason) {
        hideCounterOverlay();
        if (windowManager == null) windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (windowManager == null) return;

        if (blockOverlay == null) createBlockOverlay();
        if (blockOverlay.getParent() == null) {
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.START;
            try {
                windowManager.addView(blockOverlay, params);
            } catch (WindowManager.BadTokenException | IllegalStateException ignored) {
                blockOverlay = null;
                blockTitle = null;
                blockMessage = null;
                return;
            }
        }

        if ("quiet_hours".equals(reason)) {
            blockTitle.setText("Quiet hours are on.");
            blockMessage.setText("Reels are paused until "
                    + PreferenceStore.formatTime(this, PreferenceStore.scheduleEnd(this))
                    + ". Take this time back for yourself.");
        } else {
            blockTitle.setText("That’s your limit for today.");
            blockMessage.setText("You watched " + PreferenceStore.todayCount(this)
                    + " Reels. Come back tomorrow with a fresh counter.");
        }
    }

    private void startScheduleCheck() {
        if (scheduleCheckRunning) return;
        scheduleCheckRunning = true;
        handler.postDelayed(scheduleCheck, 500L);
    }

    private void stopScheduleCheck() {
        scheduleCheckRunning = false;
        handler.removeCallbacks(scheduleCheck);
    }

    private void showCounterOverlay(int count) {
        if (windowManager == null) windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (windowManager == null || (blockOverlay != null && blockOverlay.getParent() != null)) return;

        if (counterOverlay == null) {
            counterOverlay = text("TODAY  ·  " + count + " REELS", 12, ACCENT, true);
            counterOverlay.setGravity(Gravity.CENTER);
            counterOverlay.setPadding(dp(15), dp(8), dp(15), dp(8));
            counterOverlay.setElevation(dp(6));
            counterOverlay.setBackground(round(Color.rgb(18, 31, 38), dp(24)));
            counterOverlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        } else {
            counterOverlay.setText("TODAY  ·  " + count + " REELS");
        }

        if (counterOverlay.getParent() != null) return;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                dp(38),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(58);
        try {
            windowManager.addView(counterOverlay, params);
        } catch (WindowManager.BadTokenException | IllegalStateException ignored) {
            counterOverlay = null;
        }
    }

    private void hideCounterOverlay() {
        if (counterOverlay == null || windowManager == null || counterOverlay.getParent() == null) return;
        try {
            windowManager.removeView(counterOverlay);
        } catch (IllegalArgumentException | IllegalStateException ignored) {
            // The system can detach an accessibility window while the service is being rebound.
        }
    }

    private void createBlockOverlay() {
        LinearLayout veil = new LinearLayout(this);
        veil.setGravity(Gravity.CENTER);
        veil.setPadding(dp(24), dp(24), dp(24), dp(24));
        veil.setBackgroundColor(Color.rgb(9, 15, 21));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(24), dp(28), dp(24), dp(24));
        card.setBackground(round(CARD, dp(24)));

        TextView icon = text("✓", 24, Color.rgb(16, 37, 31), true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(round(ACCENT, dp(18)));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(56), dp(56));
        iconParams.bottomMargin = dp(21);
        card.addView(icon, iconParams);

        blockTitle = text("Quiet hours are on.", 25, TEXT, true);
        blockTitle.setGravity(Gravity.CENTER);
        card.addView(blockTitle, matchWrap());

        blockMessage = text("Reels are paused. Take this time back for yourself.", 15, MUTED, false);
        blockMessage.setGravity(Gravity.CENTER);
        blockMessage.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams messageParams = matchWrap();
        messageParams.topMargin = dp(11);
        card.addView(blockMessage, messageParams);

        Button home = new Button(this);
        home.setText("Close Instagram");
        home.setTextSize(15);
        home.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        home.setAllCaps(false);
        home.setTextColor(Color.rgb(16, 37, 31));
        home.setBackground(round(ACCENT, dp(14)));
        home.setOnClickListener(v -> performGlobalAction(GLOBAL_ACTION_HOME));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        buttonParams.topMargin = dp(24);
        card.addView(home, buttonParams);

        TextView note = text("Your settings are free and stay on this device.", 12, MUTED, false);
        note.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams noteParams = matchWrap();
        noteParams.topMargin = dp(15);
        card.addView(note, noteParams);

        veil.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        blockOverlay = veil;
    }

    private void hideBlockOverlay() {
        if (blockOverlay == null || windowManager == null || blockOverlay.getParent() == null) return;
        try {
            windowManager.removeView(blockOverlay);
        } catch (IllegalArgumentException | IllegalStateException ignored) {
            // The system can detach an accessibility window while the service is being rebound.
        }
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return view;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onInterrupt() {
        wasOnReelsScreen = false;
        stopScheduleCheck();
        hideBlockOverlay();
        hideCounterOverlay();
    }

    @Override
    public void onDestroy() {
        stopScheduleCheck();
        hideBlockOverlay();
        hideCounterOverlay();
        super.onDestroy();
    }
}
