package app.reelio;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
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
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/** Counts Reel page changes and applies the local schedule and limit. */
public final class ReelMonitorService extends AccessibilityService {
    private static final int BG = Color.rgb(246, 244, 239);
    private static final int SURFACE = Color.rgb(255, 255, 255);
    private static final int TEXT = Color.rgb(37, 47, 49);
    private static final int MUTED = Color.rgb(108, 119, 117);
    private static final int SAGE = Color.rgb(76, 125, 106);
    private static final long SCROLL_SETTLE_MS = 500L;
    private static final long REEL_EXIT_CONFIRM_MS = 700L;
    private static final float PAGE_ADVANCE_DISTANCE_RATIO = 0.20f;
    private static final float FULL_PAGE_DISTANCE_RATIO = 0.45f;
    private static final int MAX_REELS_PER_SCROLL = 5;
    private static final int MAX_SCAN_NODES = 700;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager windowManager;
    private View counterOverlay;
    private TextView counterValue;
    private TextView blockTitle;
    private TextView blockMessage;
    private View blockOverlay;
    private boolean wasOnReelsScreen;
    private boolean scheduleCheckRunning;
    private boolean pendingIdentityChange;
    private boolean commitScrollScheduled;
    private boolean pendingPageIndexValid;
    private int pendingPageIndex = -1;
    private int lastCommittedPageIndex = -1;
    private long pendingPagerTravel;
    private int lastPagerScrollY = -1;
    private String latestReelSignature = "";
    private String lastCountedReelSignature = "";

    private final Runnable commitScroll = new Runnable() {
        @Override public void run() {
            commitScrollScheduled = false;
            boolean hadIndex = pendingPageIndexValid;
            int destination = pendingPageIndex;
            pendingPageIndexValid = false;
            pendingPageIndex = -1;

            if (!wasOnReelsScreen || PreferenceStore.isBlockingNow(ReelMonitorService.this)) {
                updateOverlay();
                return;
            }

            ReelScreenInfo screen = currentReelScreenInfo();
            if (!screen.isReelsViewer) {
                if (screen.definitelyNotReels && wasOnReelsScreen) {
                    scheduleReelExitConfirmation();
                }
                return;
            }

            latestReelSignature = screen.identity;
            boolean pageChanged = hadIndex && lastCommittedPageIndex >= 0
                    && destination != lastCommittedPageIndex;
            int pageIndexAdvance = pageChanged ? Math.abs(destination - lastCommittedPageIndex) : 1;
            boolean identityChanged = pendingIdentityChange
                    || stableIdentityChanged(lastCountedReelSignature, screen.identity);
            long screenHeight = getResources().getDisplayMetrics().heightPixels;
            long travelled = Math.abs(pendingPagerTravel);
            // A changed Reel fingerprint is direct evidence that the pager settled on another
            // Reel. Use a smaller travel guard for indexes, which can move during a partial drag.
            boolean confirmedPageChange = identityChanged
                    || (travelled >= screenHeight * PAGE_ADVANCE_DISTANCE_RATIO && pageChanged);
            boolean fullPageAdvance = travelled >= screenHeight * FULL_PAGE_DISTANCE_RATIO;

            if (hadIndex) lastCommittedPageIndex = destination;
            // Do not let several short, separate gestures add up into one Reel.
            pendingPagerTravel = 0;
            lastPagerScrollY = -1;
            pendingIdentityChange = false;
            if (confirmedPageChange || fullPageAdvance) {
                if (!screen.identity.isEmpty()) lastCountedReelSignature = screen.identity;
                int distanceAdvance = travelled >= screenHeight * FULL_PAGE_DISTANCE_RATIO
                        ? Math.max(1, Math.round((float) travelled / screenHeight)) : 1;
                int reelsAdvanced = Math.min(MAX_REELS_PER_SCROLL,
                        Math.max(pageIndexAdvance, distanceAdvance));
                recordReels(reelsAdvanced);
            }
        }
    };

    private final Runnable finishReelExit = new Runnable() {
        @Override public void run() {
            if (!wasOnReelsScreen) return;
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;
            CharSequence rootPackage = root.getPackageName();
            if (rootPackage == null || getPackageName().contentEquals(rootPackage)) {
                root.recycle();
                return;
            }
            if (!PreferenceStore.INSTAGRAM_PACKAGE.contentEquals(rootPackage)) {
                root.recycle();
                clearReelState();
                return;
            }

            ReelScreenInfo screen = inspectReelScreen(root);
            if (screen.isReelsViewer) {
                latestReelSignature = screen.identity;
                handler.removeCallbacks(this);
                updateOverlay();
            } else if (screen.definitelyNotReels) {
                clearReelState();
            }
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
            String eventClass = safe(event.getClassName());
            if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    && eventClass.contains("mainactivity")) {
                clearReelState();
            }
            return;
        }
        if (!PreferenceStore.INSTAGRAM_PACKAGE.contentEquals(packageName)) {
            if (!isInstagramOrReelioActiveWindow() && wasOnReelsScreen) {
                scheduleReelExitConfirmation();
            }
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

        CharSequence activePackage = root.getPackageName();
        if (activePackage != null && getPackageName().contentEquals(activePackage)) {
            root.recycle();
            if (wasOnReelsScreen) updateOverlay();
            return;
        }
        if (activePackage == null || !PreferenceStore.INSTAGRAM_PACKAGE.contentEquals(activePackage)) {
            root.recycle();
            if (wasOnReelsScreen) scheduleReelExitConfirmation();
            return;
        }

        ReelScreenInfo screen = inspectReelScreen(root);
        boolean wasPreviouslyOnReels = wasOnReelsScreen;
        if (screen.isReelsViewer) {
            handler.removeCallbacks(finishReelExit);
            wasOnReelsScreen = true;
            boolean identityChanged = wasPreviouslyOnReels
                    && stableIdentityChanged(latestReelSignature, screen.identity);
            latestReelSignature = screen.identity;
            if (identityChanged && !PreferenceStore.isBlockingNow(this)) {
                pendingIdentityChange = true;
                if (!commitScrollScheduled) {
                    commitScrollScheduled = true;
                    handler.postDelayed(commitScroll, SCROLL_SETTLE_MS);
                }
            }
            if (!scheduleCheckRunning) {
                scheduleCheckRunning = true;
                handler.postDelayed(scheduleCheck, 500L);
            }
        } else if (wasOnReelsScreen && screen.definitelyNotReels) {
            scheduleReelExitConfirmation();
        } else if (wasOnReelsScreen) {
            // Incomplete trees during page transitions are not evidence that the viewer closed.
            handler.removeCallbacks(finishReelExit);
        }

        if (wasOnReelsScreen) updateOverlay();

        if (!wasPreviouslyOnReels && screen.isReelsViewer) {
            resetScrollTracking();
            lastCountedReelSignature = screen.identity;
            if (!PreferenceStore.isBlockingNow(this)) recordReels(1);
            return;
        }

        if (wasPreviouslyOnReels && wasOnReelsScreen
                && type == AccessibilityEvent.TYPE_VIEW_SCROLLED
                && !isCommentScrollSource(event)
                && !PreferenceStore.isBlockingNow(this)) {
            if (isReelPagerScroll(event)) {
                queueScrollAdvance(event);
            } else if (!commitScrollScheduled) {
                // Instagram sometimes reports a Reel change without exposing the pager as the
                // event source. Its stable creator/caption/audio labels are checked at settle.
                commitScrollScheduled = true;
                handler.postDelayed(commitScroll, SCROLL_SETTLE_MS);
            }
        }
    }

    private void queueScrollAdvance(AccessibilityEvent event) {
        int index = pageIndex(event);
        if (index >= 0) {
            pendingPageIndexValid = true;
            pendingPageIndex = index;
        }

        int deltaY = Build.VERSION.SDK_INT >= 28 ? event.getScrollDeltaY() : 0;
        int scrollY = event.getScrollY();
        if (deltaY == 0 && lastPagerScrollY >= 0) deltaY = scrollY - lastPagerScrollY;
        lastPagerScrollY = scrollY;
        pendingPagerTravel += deltaY;

        handler.removeCallbacks(commitScroll);
        commitScrollScheduled = false;
        handler.postDelayed(commitScroll, SCROLL_SETTLE_MS);
    }

    private int pageIndex(AccessibilityEvent event) {
        int count = event.getItemCount();
        int from = event.getFromIndex();
        int to = event.getToIndex();
        if (count <= 1 || from < 0 || to < 0 || from == to || to >= count) return -1;
        return to;
    }

    private boolean isReelPagerScroll(AccessibilityEvent event) {
        if (isCommentScrollSource(event)) return false;
        AccessibilityNodeInfo source = event.getSource();
        if (source == null) return false;

        try {
            String id = safe(source.getViewIdResourceName());
            String className = safe(source.getClassName());
            if (id.contains("comment") || id.contains("reply")) return false;

            Rect bounds = new Rect();
            source.getBoundsInScreen(bounds);
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            int screenWidth = getResources().getDisplayMetrics().widthPixels;
            boolean knownPager = isReelPagerId(id);
            boolean viewPager = className.contains("viewpager");
            boolean largeScrollable = source.isScrollable()
                    && bounds.height() >= screenHeight * 0.50f
                    && bounds.width() >= screenWidth * 0.65f;
            int dx = Build.VERSION.SDK_INT >= 28 ? event.getScrollDeltaX() : 0;
            int dy = Build.VERSION.SDK_INT >= 28 ? event.getScrollDeltaY() : 0;
            boolean changedIndices = event.getFromIndex() >= 0 && event.getToIndex() >= 0
                    && event.getFromIndex() != event.getToIndex();
            boolean verticalDelta = dy != 0 && Math.abs(dy) >= Math.abs(dx);
            boolean verticalPositionChanged = event.getScrollY() != lastPagerScrollY;

            // Instagram has used more than one pager implementation. Its view ID is the
            // strongest signal; otherwise accept only a large, scrollable source moving vertically.
            if (knownPager) return true;
            if (viewPager) return verticalDelta || changedIndices;
            return largeScrollable && (verticalDelta || changedIndices || verticalPositionChanged);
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

    private ReelScreenInfo inspectReelScreen(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(root);
        TreeSet<String> identityParts = new TreeSet<>();
        boolean topReelsHeader = false;
        boolean topInstagramHeader = false;
        boolean topOtherHeader = false;
        boolean explicitViewerId = false;
        boolean selectedReelsTab = false;
        boolean selectedOtherTab = false;
        boolean likeRail = false;
        boolean commentRail = false;
        boolean shareRail = false;
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int inspected = 0;

        while (!pending.isEmpty() && inspected < MAX_SCAN_NODES) {
            AccessibilityNodeInfo node = pending.removeFirst();
            inspected++;

            String id = safe(node.getViewIdResourceName());
            String text = safe(node.getText());
            String description = safe(node.getContentDescription());
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            boolean visible = node.isVisibleToUser() && bounds.width() > 0 && bounds.height() > 0
                    && bounds.bottom > 0 && bounds.top < screenHeight
                    && bounds.right > 0 && bounds.left < screenWidth;
            if (visible) {
                boolean top = bounds.top < screenHeight * 0.22f;
                String label = text.isEmpty() ? description : text;
                if (top) {
                    if (isHeaderLabel(label, "reels")) topReelsHeader = true;
                    if (isHeaderLabel(label, "instagram")) topInstagramHeader = true;
                    if (isNonReelHeader(label)) topOtherHeader = true;
                }

                if (isReelViewerId(id) && bounds.height() > screenHeight * 0.30f) {
                    explicitViewerId = true;
                }

                boolean rightRail = bounds.centerX() > screenWidth * 0.72f
                        && bounds.centerY() > screenHeight * 0.18f
                        && bounds.centerY() < screenHeight * 0.90f;
                if (rightRail) {
                    likeRail |= isAction(id, text, description, "like");
                    commentRail |= isAction(id, text, description, "comment");
                    shareRail |= isAction(id, text, description, "share")
                            || isAction(id, text, description, "send");
                }

                if (node.isSelected() && bounds.top > screenHeight * 0.82f) {
                    String navigation = id + " " + text + " " + description;
                    if (navigation.contains("reel")) selectedReelsTab = true;
                    else if (navigation.contains("home") || navigation.contains("search")
                            || navigation.contains("explore") || navigation.contains("profile")) {
                        selectedOtherTab = true;
                    }
                }

                String candidate = signatureText(id, text, description);
                if (candidate.isEmpty() && bounds.centerY() >= screenHeight * 0.80f
                        && bounds.centerY() < screenHeight * 0.96f
                        && bounds.centerX() < screenWidth * 0.82f) {
                    candidate = lowerOverlayIdentity(id, label, bounds, screenHeight);
                }
                if (!candidate.isEmpty() && identityParts.size() < 12) identityParts.add(candidate);
            }

            for (int i = 0; i < node.getChildCount()
                    && inspected + pending.size() < MAX_SCAN_NODES; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) pending.addLast(child);
            }
            node.recycle();
        }
        while (!pending.isEmpty()) pending.removeFirst().recycle();

        boolean actionRail = likeRail && commentRail && shareRail;
        boolean detected = actionRail && (topReelsHeader || explicitViewerId);
        boolean definitelyNotReels = !detected && !topReelsHeader
                && (topInstagramHeader || topOtherHeader || (selectedOtherTab && !selectedReelsTab));
        StringBuilder identity = new StringBuilder();
        for (String part : identityParts) {
            if (identity.length() > 0) identity.append('|');
            identity.append(part);
        }
        return new ReelScreenInfo(detected, definitelyNotReels, identity.toString());
    }

    private String signatureText(String id, String text, String description) {
        String value = text.isEmpty() ? description : text;
        value = value.trim().replaceAll("\\s+", " ").replace('|', ' ');
        if (value.length() < 2 || value.length() > 180) return "";

        if (id.contains("owner_name") || id.contains("creator_name")
                || ((id.contains("reel") || id.contains("clips")) && id.contains("username"))) {
            int space = value.indexOf(' ');
            if (space > 0) value = value.substring(0, space);
            return "user=" + value;
        }
        if (id.contains("caption") || id.contains("audio") || id.contains("music")
                || id.contains("song")) {
            String kind = id.contains("caption") ? "caption" : "audio";
            if (value.length() > 80) value = value.substring(0, 80);
            return kind + "=" + value;
        }
        return "";
    }

    private String lowerOverlayIdentity(String id, String label, Rect bounds, int screenHeight) {
        String value = label.trim().replaceAll("\\s+", " ").replace('|', ' ');
        if (value.length() < 3 || value.length() > 120
                || id.contains("comment") || id.contains("reply")) return "";
        if (value.equals("follow") || value.equals("reels") || value.equals("friends")
                || value.equals("see translation") || value.equals("add comment")
                || value.equals("comment") || value.equals("reply")) return "";
        if (value.matches("[0-9., kmb]+")) return "";
        if (value.length() > 80) value = value.substring(0, 80);
        String key = id.isEmpty()
                ? "lower_text_" + Math.round(10f * bounds.centerY() / screenHeight)
                : "node_" + id;
        return key + "=" + value;
    }

    private boolean stableIdentityChanged(String previous, String current) {
        if (previous == null || previous.isEmpty() || current == null || current.isEmpty()) return false;
        Map<String, String> before = new HashMap<>();
        Map<String, String> after = new HashMap<>();
        addIdentityParts(previous, before);
        addIdentityParts(current, after);
        for (Map.Entry<String, String> entry : after.entrySet()) {
            String oldValue = before.get(entry.getKey());
            if (oldValue != null && !oldValue.equals(entry.getValue())) return true;
        }
        return false;
    }

    private void addIdentityParts(String identity, Map<String, String> values) {
        for (String part : identity.split("\\|")) {
            int separator = part.indexOf('=');
            if (separator <= 0 || separator == part.length() - 1) continue;
            values.put(part.substring(0, separator), part.substring(separator + 1));
        }
    }

    private boolean isHeaderLabel(String value, String expected) {
        value = value.trim();
        return value.equals(expected) || value.startsWith(expected + " ");
    }

    private boolean isNonReelHeader(String value) {
        value = value.trim();
        return value.equals("home") || value.equals("explore") || value.equals("search")
                || value.equals("profile") || value.equals("following")
                || value.equals("messages") || value.equals("inbox");
    }

    private boolean isAction(String id, String text, String description, String action) {
        return id.contains(action) || text.equals(action) || text.startsWith(action + " ")
                || description.equals(action) || description.startsWith(action + " ")
                || description.startsWith(action + "s ");
    }

    private boolean isReelViewerId(String id) {
        return id.contains("reels_viewer") || id.contains("reel_viewer")
                || id.contains("clips_viewer") || id.contains("reels_container");
    }

    private boolean isReelPagerId(String id) {
        return id.contains("reel_pager") || id.contains("reels_pager")
                || id.contains("reels_recycler") || id.contains("reel_viewer_pager")
                || id.contains("reels_viewer_pager");
    }

    private void scheduleReelExitConfirmation() {
        handler.removeCallbacks(finishReelExit);
        handler.postDelayed(finishReelExit, REEL_EXIT_CONFIRM_MS);
    }

    private ReelScreenInfo currentReelScreenInfo() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return new ReelScreenInfo();
        CharSequence packageName = root.getPackageName();
        if (packageName == null || !PreferenceStore.INSTAGRAM_PACKAGE.contentEquals(packageName)) {
            root.recycle();
            return new ReelScreenInfo();
        }
        return inspectReelScreen(root);
    }

    private boolean isInstagramOrReelioActiveWindow() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return wasOnReelsScreen;
        CharSequence packageName = root.getPackageName();
        boolean active = packageName != null
                && (PreferenceStore.INSTAGRAM_PACKAGE.contentEquals(packageName)
                || getPackageName().contentEquals(packageName));
        root.recycle();
        return active;
    }

    private static final class ReelScreenInfo {
        final boolean isReelsViewer;
        final boolean definitelyNotReels;
        final String identity;

        ReelScreenInfo() {
            this(false, false, "");
        }

        ReelScreenInfo(boolean isReelsViewer, boolean definitelyNotReels, String identity) {
            this.isReelsViewer = isReelsViewer;
            this.definitelyNotReels = definitelyNotReels;
            this.identity = identity;
        }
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
        String badgeText = Integer.toString(count);
        if (!TextUtils.equals(counterValue.getText(), badgeText)) counterValue.setText(badgeText);
        String badgeDescription = "Reelio. " + count + " Reels watched today.";
        if (!TextUtils.equals(counterOverlay.getContentDescription(), badgeDescription)) {
            counterOverlay.setContentDescription(badgeDescription);
        }
        if (isAttached(counterOverlay)) return;

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                dp(34),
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
        badge.setPadding(dp(4), dp(3), dp(8), dp(3));
        badge.setBackground(round(Color.argb(178, 18, 24, 25), dp(18)));
        badge.setElevation(dp(2));
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        ImageView pet = new ImageView(this);
        pet.setImageResource(R.drawable.reelio_pet);
        pet.setScaleType(ImageView.ScaleType.FIT_CENTER);
        badge.addView(pet, new LinearLayout.LayoutParams(dp(26), dp(26)));

        counterValue = text("0", 12, Color.WHITE, true);
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(-2, -2);
        valueParams.leftMargin = dp(3);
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
        pendingIdentityChange = false;
        handler.removeCallbacks(finishReelExit);
        handler.removeCallbacks(commitScroll);
        commitScrollScheduled = false;
        pendingPageIndexValid = false;
        pendingPageIndex = -1;
        lastCommittedPageIndex = -1;
        pendingPagerTravel = 0;
        lastPagerScrollY = -1;
        latestReelSignature = "";
        lastCountedReelSignature = "";
        stopScheduleCheck();
        hideBlockOverlay();
        hideCounterOverlay();
    }

    private void resetScrollTracking() {
        handler.removeCallbacks(commitScroll);
        commitScrollScheduled = false;
        pendingIdentityChange = false;
        pendingPageIndexValid = false;
        pendingPageIndex = -1;
        lastCommittedPageIndex = -1;
        pendingPagerTravel = 0;
        lastPagerScrollY = -1;
        lastCountedReelSignature = "";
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
