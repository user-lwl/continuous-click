package com.om.autoclick;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.LinearLayout;

/**
 * 控制条根容器：在事件分发前先"偷看"一眼触摸，
 * 让服务能在手指碰到控制条时立刻暂停注入点击。
 * 否则注入的手势会把用户按在按钮上的那次触摸取消掉，按钮永远点不中。
 */
public class PanelLayout extends LinearLayout {

    public interface TouchWatcher {
        void onTouch(int action);
    }

    private TouchWatcher watcher;

    public PanelLayout(Context context) {
        super(context);
    }

    public void setTouchWatcher(TouchWatcher w) {
        this.watcher = w;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (watcher != null) {
            try {
                watcher.onTouch(ev.getActionMasked());
            } catch (Throwable ignored) { }
        }
        return super.dispatchTouchEvent(ev);
    }
}
