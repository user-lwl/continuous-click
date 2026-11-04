package com.om.autoclick;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * 目标圆点：标出"要点击哪里"。
 * 点击开始后由服务切换成"不接收触摸"，让注入的点击穿过它落到游戏上。
 */
public class MarkerView extends View {

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private boolean active = false;
    private float pulse = 0f;

    public MarkerView(Context context) {
        super(context);
        float d = context.getResources().getDisplayMetrics().density;

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(2f * d);
        ringPaint.setColor(Color.parseColor("#FF4D6A"));

        innerPaint.setStyle(Paint.Style.FILL);
        innerPaint.setColor(0x33FF4D6A);

        crossPaint.setStyle(Paint.Style.STROKE);
        crossPaint.setStrokeWidth(1.5f * d);
        crossPaint.setColor(0xCCFFFFFF);
    }

    public void setActive(boolean active) {
        this.active = active;
        if (!active) pulse = 0f;
        invalidate();
    }

    /** 每次点击时调用，做一次视觉反馈 */
    public void flash() {
        pulse = 1f;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f - 3f * getResources().getDisplayMetrics().density;

        if (pulse > 0f) {
            ringPaint.setAlpha((int) (255 * pulse));
            innerPaint.setAlpha((int) (0x33 * pulse * 2));
        } else {
            ringPaint.setAlpha(active ? 235 : 170);
            innerPaint.setAlpha(active ? 0x55 : 0x33);
        }

        // 外圈
        oval.set(cx - r, cy - r, cx + r, cy + r);
        c.drawOval(oval, ringPaint);
        // 内部填充
        c.drawOval(oval, innerPaint);
        // 中心点
        c.drawCircle(cx, cy, 2.5f * getResources().getDisplayMetrics().density, ringPaint);
        // 十字准线
        float arm = 6f * getResources().getDisplayMetrics().density;
        c.drawLine(cx, cy - r - arm, cx, cy - r + arm * 0.4f, crossPaint);
        c.drawLine(cx, cy + r - arm * 0.4f, cx, cy + r + arm, crossPaint);
        c.drawLine(cx - r - arm, cy, cx - r + arm * 0.4f, cy, crossPaint);
        c.drawLine(cx + r - arm * 0.4f, cy, cx + r + arm, cy, crossPaint);
    }
}
