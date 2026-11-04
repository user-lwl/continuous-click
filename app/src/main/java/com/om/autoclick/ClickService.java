package com.om.autoclick;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * 连点核心：无障碍服务。
 * 通过 TYPE_ACCESSIBILITY_OVERLAY 悬浮窗显示"目标圆点 + 控制条"（无需悬浮窗权限），
 * 再用 dispatchGesture 在圆点位置注入点击。
 *
 * 停止机制（三重保险）：
 *  1. 手指一碰控制条立刻暂停注入 —— 否则注入的手势会取消你按下按钮的那次触摸，导致点不停；
 *  2. 按音量键立即停止（不依赖屏幕触摸，注入也抢不走）；
 *  3. 达到设定次数自动停止，防止失控。
 */
public class ClickService extends AccessibilityService {

    public static final String PREFS = "autoclick";
    static ClickService instance;

    private WindowManager wm;
    private MarkerView markerView;
    private PanelLayout panel;
    private LinearLayout settingsBox;
    private WindowManager.LayoutParams markerParams;
    private WindowManager.LayoutParams panelParams;
    private TextView labelInterval;
    private TextView labelCount;
    private TextView labelLimit;
    private TextView btnToggle;
    private TextView btnCollapse;
    private TextView handle;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean running = false;
    private boolean touchPaused = false;
    private boolean collapsed = false;
    private int intervalMs = 50;
    private int maxClicks = 1000;   // 0 = 不限
    private int targetX, targetY;
    private int screenW, screenH;
    private long count = 0;
    private long lastClickStart = 0;
    private long rateMarkTime = 0;
    private long rateMarkCount = 0;

    private float d;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        d = getResources().getDisplayMetrics().density;
        intervalMs = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("interval", 50);
        maxClicks = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("maxClicks", 1000);
        buildOverlay();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() {
        stop();
    }

    /** 音量键 = 紧急停止：不用摸屏幕，注入的手势也抢不走 */
    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if ((code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP)
                && event.getAction() == KeyEvent.ACTION_DOWN) {
            if (running) {
                stop();
                toast("已停止连点（音量键）");
                return true;
            }
        }
        return super.onKeyEvent(event);
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        teardown();
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        teardown();
        instance = null;
        super.onDestroy();
    }

    // ---------------- 悬浮层 ----------------

    private WindowManager.LayoutParams overlayParams(int w, int h) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        return p;
    }

    private void buildOverlay() {
        if (panel != null) return;

        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;

        // 目标圆点
        int size = (int) (76 * d);
        markerView = new MarkerView(this);
        markerParams = overlayParams(size, size);
        markerParams.x = screenW / 2 - size / 2;
        markerParams.y = screenH / 2 - size / 2;
        targetX = markerParams.x + size / 2;
        targetY = markerParams.y + size / 2;
        try {
            wm.addView(markerView, markerParams);
        } catch (Throwable t) {
            toast("圆点创建失败：" + t.getClass().getSimpleName());
        }
        dragMarker(size);

        // 控制条
        panel = buildPanel();
        panelParams = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT);
        panelParams.x = (int) (14 * d);
        panelParams.y = (int) (120 * d);
        try {
            wm.addView(panel, panelParams);
        } catch (Throwable t) {
            toast("控制条创建失败：" + t.getClass().getSimpleName());
        }
    }

    private void toast(String msg) {
        try {
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) { }
    }

    private PanelLayout buildPanel() {
        final PanelLayout root = new PanelLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (12 * d), (int) (8 * d), (int) (12 * d), (int) (10 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(16 * d);
        bg.setColor(0xF21B2432);
        bg.setStroke(Math.max(1, (int) d), 0x40FFFFFF);
        root.setBackground(bg);
        root.setMinimumWidth((int) (196 * d));

        // 手指碰到控制条 -> 立刻暂停注入，让这次触摸能被正常处理
        root.setTouchWatcher(new PanelLayout.TouchWatcher() {
            @Override
            public void onTouch(int action) {
                if (action == MotionEvent.ACTION_DOWN) {
                    pauseForTouch();
                } else if (action == MotionEvent.ACTION_UP
                        || action == MotionEvent.ACTION_CANCEL) {
                    resumeAfterTouch();
                }
            }
        });

        // 顶栏（拖动条）
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        handle = new TextView(this);
        handle.setText("⠿  连点助手");
        handle.setTextSize(13);
        handle.setTextColor(0xFF8FA3B8);
        handle.setPadding(0, (int) (6 * d), 0, (int) (8 * d));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(handle, hLp);

        btnCollapse = new TextView(this);
        btnCollapse.setText("—");
        btnCollapse.setTextSize(15);
        btnCollapse.setTextColor(0xFFB8C7D9);
        btnCollapse.setPadding((int) (12 * d), (int) (4 * d), (int) (6 * d), (int) (6 * d));
        btnCollapse.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setCollapsed(!collapsed); }
        });
        header.addView(btnCollapse);
        root.addView(header);

        // 可折叠区
        settingsBox = new LinearLayout(this);
        settingsBox.setOrientation(LinearLayout.VERTICAL);

        LinearLayout rowInterval = new LinearLayout(this);
        rowInterval.setOrientation(LinearLayout.HORIZONTAL);
        rowInterval.setGravity(Gravity.CENTER_VERTICAL);
        rowInterval.setPadding(0, (int) (6 * d), 0, (int) (2 * d));

        TextView minus = chip("−", 0x33FFFFFF, 0xFFEAF1F8, 14);
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { changeInterval(-1); }
        });
        rowInterval.addView(minus, new LinearLayout.LayoutParams((int) (40 * d), (int) (34 * d)));

        labelInterval = new TextView(this);
        labelInterval.setTextSize(12.5f);
        labelInterval.setTextColor(0xFFEAF1F8);
        labelInterval.setGravity(Gravity.CENTER);
        rowInterval.addView(labelInterval, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView plus = chip("+", 0x33FFFFFF, 0xFFEAF1F8, 14);
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { changeInterval(1); }
        });
        rowInterval.addView(plus, new LinearLayout.LayoutParams((int) (40 * d), (int) (34 * d)));

        settingsBox.addView(rowInterval);

        // 次数上限（点一下切换档位，最后回到不限）
        labelLimit = chip("停止上限：1000 次", 0x22FFFFFF, 0xFFB8C7D9, 12);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (32 * d));
        llp.topMargin = (int) (4 * d);
        settingsBox.addView(labelLimit, llp);
        labelLimit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { cycleLimit(); }
        });

        root.addView(settingsBox);

        // 开始 / 停止（折叠后依然保留，绝不能把停止按钮藏掉）
        btnToggle = chip("▶  开始连点", 0xFF2FBF71, 0xFF08130C, 15);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (46 * d));
        tLp.topMargin = (int) (8 * d);
        root.addView(btnToggle, tLp);
        btnToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (running) stop(); else start();
            }
        });

        labelCount = new TextView(this);
        labelCount.setTextSize(11);
        labelCount.setTextColor(0xFF8FA3B8);
        labelCount.setGravity(Gravity.CENTER);
        labelCount.setText("已点击 0 次");
        labelCount.setPadding(0, (int) (8 * d), 0, 0);
        root.addView(labelCount);

        // 整条都能拖（按钮自己消费点击）
        panelDragHandle(root);
        refreshIntervalLabel();
        refreshLimitLabel();
        return root;
    }

    private TextView chip(String text, int bgColor, int textColor, float sizeSp) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sizeSp);
        tv.setTextColor(textColor);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(rounded(bgColor, 10 * d));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    private GradientDrawable rounded(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(radius);
        g.setColor(color);
        return g;
    }

    private void panelDragHandle(final View root) {
        root.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            int startX, startY;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        startX = panelParams.x;
                        startY = panelParams.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        panelParams.x = startX + (int) (e.getRawX() - downRawX);
                        panelParams.y = startY + (int) (e.getRawY() - downRawY);
                        clampPanel();
                        safeUpdate(panel, panelParams);
                        return true;
                }
                return false;
            }
        });
    }

    private void dragMarker(final int size) {
        markerView.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            int startX, startY;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        startX = markerParams.x;
                        startY = markerParams.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        markerParams.x = startX + (int) (e.getRawX() - downRawX);
                        markerParams.y = startY + (int) (e.getRawY() - downRawY);
                        markerParams.x = Math.max(0, Math.min(screenW - size, markerParams.x));
                        markerParams.y = Math.max(0, Math.min(screenH - size, markerParams.y));
                        targetX = markerParams.x + size / 2;
                        targetY = markerParams.y + size / 2;
                        safeUpdate(markerView, markerParams);
                        return true;
                }
                return false;
            }
        });
    }

    private void clampPanel() {
        int w = panel == null ? 0 : panel.getWidth();
        int h = panel == null ? 0 : panel.getHeight();
        panelParams.x = Math.max(-w / 3, Math.min(screenW - w / 3, panelParams.x));
        panelParams.y = Math.max(0, Math.min(screenH - h / 2, panelParams.y));
    }

    private void safeUpdate(View v, WindowManager.LayoutParams p) {
        try {
            wm.updateViewLayout(v, p);
        } catch (Throwable ignored) { }
    }

    private void setCollapsed(boolean value) {
        collapsed = value;
        // 只藏设置区，停止按钮永远可见
        settingsBox.setVisibility(value ? View.GONE : View.VISIBLE);
        labelCount.setVisibility(value ? View.GONE : View.VISIBLE);
        btnCollapse.setText(value ? "＋" : "—");
        handle.setText(value ? "⠿  " + intervalMs + "ms" : "⠿  连点助手");
        safeUpdate(panel, panelParams);
    }

    private void setMarkerTouchable(boolean touchable) {
        if (markerView == null || markerParams == null) return;
        if (touchable) {
            markerParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        } else {
            markerParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        safeUpdate(markerView, markerParams);
    }

    // ---------------- 点击逻辑 ----------------

    private void changeInterval(int dir) {
        int step;
        if (intervalMs < 50) step = 5;
        else if (intervalMs < 200) step = 10;
        else if (intervalMs < 600) step = 50;
        else step = 100;
        intervalMs += dir * step;
        if (intervalMs < 1) intervalMs = 1;
        if (intervalMs > 2000) intervalMs = 2000;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("interval", intervalMs).apply();
        refreshIntervalLabel();
    }

    private void refreshIntervalLabel() {
        if (labelInterval != null) {
            labelInterval.setText(String.format(Locale.US, "间隔 %d ms (%d 次/秒)",
                    intervalMs, Math.max(1, 1000 / intervalMs)));
        }
        if (handle != null) {
            handle.setText(collapsed ? "⠿  " + intervalMs + "ms" : "⠿  连点助手");
        }
    }

    private void cycleLimit() {
        if (maxClicks == 0) maxClicks = 300;
        else if (maxClicks == 300) maxClicks = 1000;
        else if (maxClicks == 1000) maxClicks = 3000;
        else if (maxClicks == 3000) maxClicks = 10000;
        else maxClicks = 0;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("maxClicks", maxClicks).apply();
        refreshLimitLabel();
    }

    private void refreshLimitLabel() {
        if (labelLimit == null) return;
        labelLimit.setText(maxClicks > 0
                ? "停止上限：" + maxClicks + " 次（点击切换）"
                : "停止上限：不限（点击切换）");
    }

    private void pauseForTouch() {
        if (!running || touchPaused) return;
        touchPaused = true;
        handler.removeCallbacks(clickRunnable);
        // 万一抬起事件丢了，8 秒后强制恢复，绝不永久卡死
        handler.postDelayed(touchFailsafe, 8000);
        if (labelCount != null) {
            labelCount.setText("已暂停（松手继续）· 已点击 " + count + " 次");
        }
    }

    private void resumeAfterTouch() {
        handler.removeCallbacks(touchFailsafe);
        if (!running || !touchPaused) return;
        touchPaused = false;
        handler.postDelayed(clickRunnable, 150);
    }

    private final Runnable touchFailsafe = new Runnable() {
        @Override
        public void run() {
            if (running && touchPaused) {
                touchPaused = false;
                handler.post(clickRunnable);
            }
        }
    };

    private void start() {
        if (running) return;
        // 屏幕可能已旋转，重新取尺寸并保证目标点在屏内
        DisplayMetrics dm = new DisplayMetrics();
        try {
            wm.getDefaultDisplay().getRealMetrics(dm);
            screenW = dm.widthPixels;
            screenH = dm.heightPixels;
            if (markerView != null && markerParams != null) {
                int w = markerView.getWidth();
                int h = markerView.getHeight();
                if (w > 0 && h > 0) {
                    if (markerParams.x + w > screenW) markerParams.x = Math.max(0, screenW - w);
                    if (markerParams.y + h > screenH) markerParams.y = Math.max(0, screenH - h);
                    targetX = markerParams.x + w / 2;
                    targetY = markerParams.y + h / 2;
                    safeUpdate(markerView, markerParams);
                }
            }
        } catch (Throwable ignored) { }

        running = true;
        touchPaused = false;
        count = 0;
        rateMarkTime = 0;
        rateMarkCount = 0;
        // 圆点变成"触摸穿透"，否则注入的点击会被自己挡住
        setMarkerTouchable(false);
        if (markerView != null) markerView.setActive(true);
        btnToggle.setText("■  停止");
        btnToggle.setBackground(rounded(0xFFE5484D, 10 * d));
        labelCount.setText("已点击 0 次");
        handler.post(clickRunnable);
        handler.post(ticker);
    }

    private void stop() {
        if (!running) return;
        running = false;
        touchPaused = false;
        handler.removeCallbacks(clickRunnable);
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(touchFailsafe);
        setMarkerTouchable(true);
        if (markerView != null) markerView.setActive(false);
        if (btnToggle != null) {
            btnToggle.setText("▶  开始连点");
            btnToggle.setBackground(rounded(0xFF2FBF71, 10 * d));
        }
        if (labelCount != null) {
            labelCount.setText("已点击 " + count + " 次");
        }
    }

    private final Runnable clickRunnable = new Runnable() {
        @Override
        public void run() {
            doClick();
        }
    };

    private void doClick() {
        if (!running || touchPaused) return;
        Path path = new Path();
        path.moveTo(targetX, targetY);
        int duration = Math.max(5, Math.min(40, intervalMs / 2));
        GestureDescription gesture;
        try {
            gesture = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, duration))
                    .build();
        } catch (Throwable t) {
            return;
        }
        lastClickStart = SystemClock.uptimeMillis();
        boolean ok = false;
        try {
            ok = dispatchGesture(gesture, gestureCallback, handler);
        } catch (Throwable ignored) { }
        if (!ok) {
            handler.postDelayed(clickRunnable, 20);
        }
    }

    private final GestureResultCallback gestureCallback = new GestureResultCallback() {
        @Override
        public void onCompleted(GestureDescription gestureDescription) {
            afterGesture();
        }

        @Override
        public void onCancelled(GestureDescription gestureDescription) {
            afterGesture();
        }
    };

    private void afterGesture() {
        if (!running || touchPaused) return;
        count++;
        if (maxClicks > 0 && count >= maxClicks) {
            stop();
            toast("已完成 " + maxClicks + " 次，自动停止");
            return;
        }
        if (intervalMs >= 120 && markerView != null) markerView.flash();
        long now = SystemClock.uptimeMillis();
        long wait = intervalMs - (now - lastClickStart);
        if (wait < 1) wait = 1;
        handler.postDelayed(clickRunnable, wait);
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            long now = SystemClock.uptimeMillis();
            double cps = 0;
            if (rateMarkTime > 0) {
                long dt = now - rateMarkTime;
                if (dt > 0) cps = (count - rateMarkCount) * 1000.0 / dt;
            }
            rateMarkTime = now;
            rateMarkCount = count;
            if (labelCount != null && !touchPaused) {
                labelCount.setText(String.format(Locale.US, "已点击 %d 次 · %.0f 次/秒", count, cps));
            }
            handler.postDelayed(this, 500);
        }
    };

    // ---------------- 对外入口 ----------------

    void teardown() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (wm != null) {
            if (panel != null) {
                try { wm.removeView(panel); } catch (Throwable ignored) { }
                panel = null;
            }
            if (markerView != null) {
                try { wm.removeView(markerView); } catch (Throwable ignored) { }
                markerView = null;
            }
        }
    }

    void toggleRunning() {
        if (running) stop(); else start();
    }

    boolean isRunning() {
        return running;
    }

    void showOverlay() {
        if (panel == null) buildOverlay();
    }
}
