package com.ff.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

public class OverlayView extends View {
    public static final int MAX_TARGETS = 16;
    private static final long MIN_DRAW_MS = 33L;

    public static volatile float offsetX = 0f;
    public static volatile float offsetY = 0f;
    public static volatile boolean minimalMode = true;
    public static volatile boolean aimEnabled = false; // Mac dinh chi dung dinh vi
    public static volatile float aimFov = 160f;
    public static volatile float aimGain = 0.28f;
    public static volatile float aimY = 0.08f;
    public static volatile float fireX = 1251f;
    public static volatile float fireY = 506f;
    private static volatile OverlayView activeInstance = null;

    public static final class Target {
        public float headX;
        public float headY;
        public float feetY;
        public int dist;
        public int isBot;
    }

    private static final String[] DIST_LABELS = new String[501];
    static {
        for (int i = 0; i < DIST_LABELS.length; i++) {
            DIST_LABELS[i] = i + "m";
        }
    }

    private final Target[] buf0 = new Target[MAX_TARGETS];
    private final Target[] buf1 = new Target[MAX_TARGETS];
    private volatile int activeBuf = 0;
    private volatile int activeCount = 0;
    private volatile boolean aimLocking = false;
    private volatile float srcW = 1520f;
    private volatile float srcH = 720f;
    private volatile long lastPacketMs = 0L;
    private long lastInvalidateMs = 0L;

    private final Paint drawPaint = new Paint();
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPaint = new Paint();
    private final Paint fovPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public OverlayView(Context context) {
        super(context);
        activeInstance = this;

        for (int i = 0; i < MAX_TARGETS; i++) {
            buf0[i] = new Target();
            buf1[i] = new Target();
        }

        drawPaint.setStrokeWidth(2.2f);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(18f);
        textPaint.setFakeBoldText(true);

        centerPaint.setColor(0x9900FFFF);
        centerPaint.setStyle(Paint.Style.STROKE);
        centerPaint.setStrokeWidth(1.5f);

        fovPaint.setStyle(Paint.Style.STROKE);
        fovPaint.setStrokeWidth(1.3f);
        fovPaint.setColor(0x44FFFFFF);

        hudPaint.setColor(0xCC00FF66);
        hudPaint.setTextSize(17f);
    }

    public static void refreshActive() {
        OverlayView v = activeInstance;
        if (v != null) v.postInvalidate();
    }

    public void detachInstance() {
        if (activeInstance == this) activeInstance = null;
    }

    public Target[] getWriteBuffer() {
        return (activeBuf == 0) ? buf1 : buf0;
    }

    public void commitWriteBuffer(float w, float h, int count, boolean locking) {
        this.srcW = w;
        this.srcH = h;
        this.activeCount = (count > MAX_TARGETS) ? MAX_TARGETS : Math.max(0, count);
        this.aimLocking = aimEnabled && locking;
        this.activeBuf = (activeBuf == 0) ? 1 : 0;

        long now = System.currentTimeMillis();
        this.lastPacketMs = now;
        if (now - lastInvalidateMs >= MIN_DRAW_MS) {
            lastInvalidateMs = now;
            postInvalidate();
        }
    }

    public void clearIfStale() {
        if (lastPacketMs > 0 && (System.currentTimeMillis() - lastPacketMs) > 600) {
            if (activeCount != 0 || aimLocking) {
                activeCount = 0;
                aimLocking = false;
                postInvalidate();
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        try {
            int vw = getWidth();
            int vh = getHeight();
            if (vw <= 0 || vh <= 0) return;

            boolean live = (lastPacketMs > 0) && ((System.currentTimeMillis() - lastPacketMs) <= 600);
            int count = live ? activeCount : 0;

            String tag = !live ? "WAIT" : (aimEnabled ? (aimLocking ? "LIVE|LOCK" : "LIVE|AIM") : "LIVE|ESP");
            hudPaint.setColor(!live ? 0xCCFF9F0A : (aimLocking ? 0xFFFF3B30 : 0xCC00FF66));
            canvas.drawText(tag, 24f, 28f, hudPaint);

            float cx = vw * 0.5f;
            float cy = vh * 0.5f;
            canvas.drawCircle(cx, cy, 3.5f, centerPaint);

            if (aimEnabled) {
                float sx = (srcW > 1f) ? (vw / srcW) : 1f;
                fovPaint.setColor(aimLocking ? 0x99FF3B30 : 0x44FFFFFF);
                canvas.drawCircle(cx, cy, aimFov * sx, fovPaint);
            }

            if (count <= 0) return;

            Target[] list = (activeBuf == 0) ? buf0 : buf1;
            float sx = (srcW > 1f) ? (vw / srcW) : 1f;
            float sy = (srcH > 1f) ? (vh / srcH) : 1f;
            boolean minimal = minimalMode;

            for (int i = count - 1; i >= 0; i--) {
                Target t = list[i];
                float hx = t.headX * sx + offsetX;
                float hy = t.headY * sy + offsetY;
                float fy = t.feetY * sy + offsetY;
                float bh = fy - hy;
                if (bh < 4f) bh = 4f;

                int color = (t.isBot == 1) ? 0xFFFFE600
                          : (t.dist < 40 ? 0xFFFF3B30 : 0xFFFF9F0A);

                drawPaint.setColor(color);
                if (minimal) {
                    drawPaint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(hx, hy, 3.5f, drawPaint);
                    canvas.drawLine(hx, hy + 4f, hx, fy, drawPaint);
                } else {
                    float halfW = bh * 0.24f;
                    drawPaint.setStyle(Paint.Style.STROKE);
                    canvas.drawRect(hx - halfW, hy, hx + halfW, fy, drawPaint);
                }

                int d = t.dist;
                if (d < 0) d = 0;
                else if (d > 500) d = 500;
                textPaint.setColor(color);
                canvas.drawText(DIST_LABELS[d], hx, hy - 6f, textPaint);
            }
        } catch (Throwable ignored) {
        }
    }
}
