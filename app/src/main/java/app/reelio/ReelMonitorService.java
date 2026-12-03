package app.reelio;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.Locale;

/** Counts Reel page changes and applies the local schedule and limit. */
public final class ReelMonitorService extends AccessibilityService {
    private static final int BG = Color.rgb(246, 244, 239);
    private static final int SURFACE = Color.rgb(255, 255, 255);
    private static final int TEXT = Color.rgb(37, 47, 49);
    private static final int MUTED = Color.rgb(108, 119, 117);
    private static final int SAGE = Color.rgb(76, 125, 106);
    private static final long SCROLL_SETTLE_MS = 450L;
    private static final long UNKNOWN_SCROLL_COOLDOWN_MS = 1800L;
    private static final long REEL_EXIT_GRACE_MS = 1100L;
    private static final int MAX_INDEX_JUMP = 4;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager windowManager;
    private View counterOverlay;
    private TextView counterValue;
    private TextView blockTitle;
    private TextView blockMessage;
    private View blockOverlay;
    private boolean wasOnReelsScreen;
    private boolean scheduleCheckRunning;
    private boolean pendingPageIndexValid;
    private int pendingPageIndex = -1;
    private int lastCommittedPageIndex = -1;
    private long lastUnknownScrollCountAt = Long.MIN_VALUE;
    private String latestReelSignature = "";
    private String lastCountedReelSignature = "";

    private final Runnable commitScroll = new Runnable() {
        @Override public void run() {
            boolean hadIndex = pendingPageIndexValid;
            int destination = pendingPageIndex;
            pendingPageIndexValid = false;
            pendingPageIndex = -1;

            if (!wasOnReelsScreen || PreferenceStore.isBlockingNow(ReelMonitorService.this)) {
                updateOverlay();
                return;
            }

            if (hadIndex) {
                String signature = latestReelSignature;
                if (lastCommittedPageIndex < 0) {
                    lastCommittedPageIndex = destination;
                    if (!signature.isEmpty() && signature.equals(lastCountedReelSignature)) return;
                    lastCountedReelSignature = signature;
                    recordReels(1);
                    return;
                }
                int difference = Math.abs(destination - lastCommittedPageIndex);
                if (difference == 0) {
                    if (!signature.isEmpty() && !signature.equals(lastCountedReelSignature)) {
                        lastCountedReelSignature = signature;
                        recordReels(1);
                    }
                    return;
                }
                lastCommittedPageIndex = destination;
                lastCountedReelSignature = signature;
                recordReels(Math.min(MAX_INDEX_JUMP, difference));
                return;
            }

            String signature = latestReelSignature;
            if (!signature.isEmpty()) {
                if (signature.equals(lastCountedReelSignature)) return;
                lastCountedReelSignature = signature;
                lastUnknownScrollCountAt = SystemClock.uptimeMillis();
                recordReels(1);
                return;
            }

            long now = SystemClock.uptimeMillis();
            if (lastUnknownScrollCountAt == Long.MIN_VALUE
                    || now - lastUnknownScrollCountAt >= UNKNOWN_SCROLL_COOLDOWN_MS) {
                lastUnknownScrollCountAt = now;
                recordReels(1);
            }
        }
    };

    private final Runnable finishReelExit = new Runnable() {
        @Override public void run() {
            if (!wasOnReelsScreen) return;
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) {
                CharSequence rootPackage = root.getPackageName();
                if (rootPackage != null && getPackageName().contentEquals(rootPackage)) {
                    root.recycle();
                    handler.postDelayed(this, REEL_EXIT_GRACE_MS);
                    updateOverlay();
                    return;
                }
                if (isLikelyReelsScreen(root)) {
                    handler.postDelayed(this, REEL_EXIT_GRACE_MS);
                    updateOverlay();
                    return;
                }
            }
            clearReelState();
        }
    };

    private final Runnable scheduleCheck = new Runnable() {
        @Override public void run() {
            if (!wasOnReelsScreen) {
                scheduleCheckRunning = false;
                return;
            }
            updateOverlay();
            handler.postDelayed(this, 900L);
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

        if (getPackageName().contentEquals(packageName)) {
            if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                clearReelState();
            }
            return;
        }
        if (!PreferenceStore.INSTAGRAM_PACKAGE.contentEquals(packageName)) {
            clearReelState();
            return;
        }

        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_VIEW_SCROLLED
                && type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            if (wasOnReelsScreen) updateOverlay();
            return;
        }

        boolean wasPreviouslyOnReels = wasOnReelsScreen;
        boolean detectedReels = isLikelyReelsScreen(root);
        if (detectedReels) {
            handler.removeCallbacks(finishReelExit);
            wasOnReelsScreen = true;
            if (!scheduleCheckRunning) {
                scheduleCheckRunning = true;
                handler.postDelayed(scheduleCheck, 500L);
            }
        } else if (wasOnReelsScreen) {
            // Instagram briefly reports an incomplete tree while a Reel is moving. Keep the
            // current overlay in place until the non-Reels screen remains stable.
            handler.removeCallbacks(finishReelExit);
            handler.postDelayed(finishReelExit, REEL_EXIT_GRACE_MS);
        }

        if (wasOnReelsScreen) updateOverlay();

        if (!wasPreviouslyOnReels && detectedReels) {
            resetScrollTracking();
            lastCommittedPageIndex = pageIndex(event);
            lastCountedReelSignature = latestReelSignature;
            if (!PreferenceStore.isBlockingNow(this)) recordReels(1);
            return;
        }

        if (wasPreviouslyOnReels && wasOnReelsScreen
                && type == AccessibilityEvent.TYPE_VIEW_SCROLLED
                && isVerticalReelScroll(event)
                && !PreferenceStore.isBlockingNow(this)) {
            queueScrollAdvance(event);
        }
    }

    private void queueScrollAdvance(AccessibilityEvent event) {
        int index = pageIndex(event);
        if (index >= 0) {
            pendingPageIndexValid = true;
            pendingPageIndex = index;
        }
        handler.removeCallbacks(commitScroll);
        handler.postDelayed(commitScroll, SCROLL_SETTLE_MS);
    }

    private int pageIndex(AccessibilityEvent event) {
        int count = event.getItemCount();
        int to = event.getToIndex();
        if (count <= 0 || to < 0 || to >= count) return -1;
        return to;
    }

    private boolean isVerticalReelScroll(AccessibilityEvent event) {
        if (isCommentScrollSource(event)) return false;
        if (Build.VERSION.SDK_INT >= 28) {
            int dx = event.getScrollDeltaX();
            int dy = event.getScrollDeltaY();
            if (dx != 0 || dy != 0) return dy != 0 && Math.abs(dy) >= Math.abs(dx);
        }

        int from = event.getFromIndex();
        int to = event.getToIndex();
        if (from >= 0 && to >= 0) return from != to;

        String eventClass = safe(event.getClassName());
        if (eventClass.contains("viewpager")) return true;

        AccessibilityNodeInfo source = event.getSource();
        if (source == null) return false;
        try {
            String id = safe(source.getViewIdResourceName());
            String className = safe(source.getClassName());
            return isReelContainerId(id) || className.contains("viewpager");
        } finally {
            source.recycle();
        }
    }

    private boolean isCommentScrollSource(AccessibilityEvent event) {
        AccessibilityNodeInfo source = event.getSource();
        if (source == null) return false;
        try {
            String id = safe(source.getViewIdResourceName());
            String description = safe(source.getContentDescription());
            return id.contains("comment") || id.contains("reply")
                    || description.contains("comment list") || description.contains("replies");
        } finally {
            source.recycle();
        }
    }

    /**
     * Prefer Instagram's explicit viewer IDs. The label-based fallback requires several Reels
     * controls together so the ordinary home feed is less likely to be mistaken for the player.
     */
    private boolean isLikelyReelsScreen(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(root);
        boolean reelLabel = false;
        boolean like = false;
        boolean comment = false;
        boolean share = false;
        boolean audio = false;
        int inspected = 0;
        boolean reelId = false;
        StringBuilder signature = new StringBuilder();
        int signatureValues = 0;

        while (!pending.isEmpty() && inspected < 420) {
            AccessibilityNodeInfo node = pending.removeFirst();
            inspected++;

            String id = safe(node.getViewIdResourceName());
            String text = safe(node.getText());
            String description = safe(node.getContentDescription());
            String combined = id + " " + text + " " + description;
            if (isReelContainerId(id)) reelId = true;

            if (combined.contains("reel by") || combined.contains("reels viewer")
                    || combined.contains("reels feed") || combined.contains("original audio")
                    || combined.contains("original sound")) reelLabel = true;
            if (combined.contains("like")) like = true;
            if (combined.contains("comment")) comment = true;
            if (combined.contains("share") || combined.contains("send")) share = true;
            if (combined.contains("audio") || combined.contains("sound")) audio = true;
            String candidate = signatureText(id, text, description);
            if (!candidate.isEmpty() && signatureValues < 8
                    && signature.indexOf("|" + candidate + "|") < 0) {
                signature.append('|').append(candidate).append('|');
                signatureValues++;
            }

            for (int i = 0; i < node.getChildCount() && inspected + pending.size() < 420; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) pending.addLast(child);
            }
            node.recycle();
        }
        while (!pending.isEmpty()) pending.removeFirst().recycle();

        boolean detected = reelId || (reelLabel && like && comment && share)
                || (audio && like && comment && share && reelLabel);
        if (detected) latestReelSignature = signature.toString();
        return detected;
    }

    private String signatureText(String id, String text, String description) {
        String[] candidates = { text, description };
        for (String value : candidates) {
            if (value.length() < 4 || value.length() > 120) continue;
            if (value.matches("[0-9.,]+[km]?")) continue;
            if (value.contains("like") || value.contains("comment") || value.contains("share")
                    || value.contains("send") || value.contains("follow")
                    || value.contains("pause") || value.contains("play")
                    || value.equals("home") || value.equals("search") || value.equals("profile")) {
                continue;
            }
            if (id.contains("caption") || id.contains("username") || id.contains("audio")
                    || value.startsWith("@") || value.contains("reel by")
                    || value.contains("original audio") || value.contains("original sound")) {
                return id + ":" + value;
            }
        }
        return "";
    }

    private boolean isReelContainerId(String id) {
        return id.contains("reel_viewer") || id.contains("reels_viewer")
                || id.contains("reel_container") || id.contains("reels_container")
                || id.contains("reel_pager") || id.contains("reels_pager")
                || id.contains("reel_item") || id.contains("clips_viewer")
                || id.contains("clips_container") || id.contains("reels_recycler");
    }

    private String safe(CharSequence value) {
        return value == null ? "" : value.toString().toLowerCase(Locale.ROOT);
    }

    private void recordReels(int amount) {
        int latest = PreferenceStore.todayCount(this);
        for (int i = 0; i < amount; i++) {
            if (PreferenceStore.isBlockingNow(this)) break;
            latest = PreferenceStore.recordReel(this);
            if (latest >= PreferenceStore.dailyLimit(this)) {
                showBlockOverlay("daily_limit");
                return;
            }
        }
        showCounterOverlay(latest);
    }

    private void updateOverlay() {
        if (!wasOnReelsScreen) return;
        String reason = PreferenceStore.blockReason(this);
        if (reason.isEmpty()) {
            hideBlockOverlay();
            showCounterOverlay(PreferenceStore.todayCount(this));
        } else {
            showBlockOverlay(reason);
        }
    }

    private void stopScheduleCheck() {
        scheduleCheckRunning = false;
        handler.removeCallbacks(scheduleCheck);
    }

    private void showCounterOverlay(int count) {
        if (windowManager == null) windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (windowManager == null || isAttached(blockOverlay)) return;

        if (counterOverlay == null) createCounterOverlay();
        String badgeText = count == 1 ? "1 reel today" : count + " reels today";
        if (!TextUtils.equals(counterValue.getText(), badgeText)) counterValue.setText(badgeText);
        String badgeDescription = "Reelio. " + count + " Reels watched today.";
        if (!TextUtils.equals(counterOverlay.getContentDescription(), badgeDescription)) {
            counterOverlay.setContentDescription(badgeDescription);
        }
        if (isAttached(counterOverlay)) return;

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                dp(48),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.END;
        params.x = dp(14);
        params.y = dp(64);
        try {
            windowManager.addView(counterOverlay, params);
        } catch (WindowManager.BadTokenException | IllegalStateException ignored) {
            counterOverlay = null;
            counterValue = null;
        }
    }

    private void createCounterOverlay() {
        LinearLayout badge = new LinearLayout(this);
        badge.setOrientation(LinearLayout.HORIZONTAL);
        badge.setGravity(Gravity.CENTER_VERTICAL);
        badge.setPadding(dp(7), dp(5), dp(14), dp(5));
        badge.setBackground(round(Color.rgb(255, 255, 255), dp(26)));
        badge.setElevation(dp(4));
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        ImageView pet = new ImageView(this);
        pet.setImageResource(R.drawable.reelio_pet);
        pet.setScaleType(ImageView.ScaleType.FIT_CENTER);
        badge.addView(pet, new LinearLayout.LayoutParams(dp(38), dp(38)));

        counterValue = text("0 reels today", 13, TEXT, true);
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(-2, -2);
        valueParams.leftMargin = dp(6);
        badge.addView(counterValue, valueParams);
        counterOverlay = badge;
    }

    private void hideCounterOverlay() {
        removeOverlay(counterOverlay);
    }

    private void showBlockOverlay(String reason) {
        hideCounterOverlay();
        if (windowManager == null) windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (windowManager == null) return;

        if (blockOverlay == null) createBlockOverlay();
        if (!isAttached(blockOverlay)) {
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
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
            setTextIfChanged(blockTitle, "Quiet hours");
            setTextIfChanged(blockMessage, "Reels are paused until "
                    + PreferenceStore.formatTime(this, PreferenceStore.scheduleEnd(this))
                    + ". Your count will be ready when you return.");
        } else {
            setTextIfChanged(blockTitle, "Daily limit reached");
            setTextIfChanged(blockMessage, "That’s " + PreferenceStore.todayCount(this)
                    + " Reels for today. Your counter resets at midnight.");
        }
    }

    private void createBlockOverlay() {
        FrameLayout veil = new FrameLayout(this);
        veil.setBackgroundColor(BG);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(22), dp(24), dp(22), dp(22));
        card.setBackground(round(SURFACE, dp(24)));
        card.setElevation(dp(3));

        ImageView pet = new ImageView(this);
        pet.setImageResource(R.drawable.reelio_pet);
        pet.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pet.setContentDescription("Reelio is holding back the Reels");
        LinearLayout.LayoutParams petParams = new LinearLayout.LayoutParams(dp(100), dp(110));
        petParams.bottomMargin = dp(7);
        card.addView(pet, petParams);

        blockTitle = text("Quiet hours", 24, TEXT, true);
        blockTitle.setGravity(Gravity.CENTER);
        card.addView(blockTitle, matchWrap());

        blockMessage = text("Reels are paused for now.", 15, MUTED, false);
        blockMessage.setGravity(Gravity.CENTER);
        blockMessage.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams messageParams = matchWrap();
        messageParams.topMargin = dp(9);
        card.addView(blockMessage, messageParams);

        Button leave = new Button(this);
        leave.setText("Leave Instagram");
        leave.setTextSize(14);
        leave.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        leave.setAllCaps(false);
        leave.setTextColor(Color.WHITE);
        leave.setBackground(round(SAGE, dp(14)));
        leave.setOnClickListener(v -> performGlobalAction(GLOBAL_ACTION_HOME));
        LinearLayout.LayoutParams leaveParams = new LinearLayout.LayoutParams(-1, dp(48));
        leaveParams.topMargin = dp(20);
        card.addView(leave, leaveParams);

        TextView note = text("Change your focus settings in Reelio.", 12, MUTED, false);
        note.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams noteParams = matchWrap();
        noteParams.topMargin = dp(13);
        card.addView(note, noteParams);

        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        cardParams.setMargins(dp(24), dp(24), dp(24), dp(24));
        veil.addView(card, cardParams);
        blockOverlay = veil;
    }

    private void clearReelState() {
        wasOnReelsScreen = false;
        handler.removeCallbacks(finishReelExit);
        handler.removeCallbacks(commitScroll);
        pendingPageIndexValid = false;
        pendingPageIndex = -1;
        lastCommittedPageIndex = -1;
        lastUnknownScrollCountAt = Long.MIN_VALUE;
        latestReelSignature = "";
        lastCountedReelSignature = "";
        stopScheduleCheck();
        hideBlockOverlay();
        hideCounterOverlay();
    }

    private void resetScrollTracking() {
        handler.removeCallbacks(commitScroll);
        pendingPageIndexValid = false;
        pendingPageIndex = -1;
        lastCommittedPageIndex = -1;
        lastUnknownScrollCountAt = SystemClock.uptimeMillis();
        lastCountedReelSignature = latestReelSignature;
    }

    private boolean isAttached(View view) {
        return view != null && view.getParent() != null;
    }

    private void removeOverlay(View view) {
        if (view == null || windowManager == null || !isAttached(view)) return;
        try {
            windowManager.removeView(view);
        } catch (IllegalArgumentException | IllegalStateException ignored) {
            // The system may detach an accessibility overlay while rebinding the service.
        }
    }

    private void hideBlockOverlay() {
        removeOverlay(blockOverlay);
    }

    private void setTextIfChanged(TextView view, String value) {
        if (!TextUtils.equals(view.getText(), value)) view.setText(value);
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
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(radius);
        return shape;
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
        clearReelState();
    }

    @Override
    public void onDestroy() {
        clearReelState();
        super.onDestroy();
    }
}
