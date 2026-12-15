package com.ff.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

public class OverlayView extends View {
    public static final int MAX_TARGETS = 16;
    private static final long MIN_DRAW_MS = 16L;
    private static final float LOCK_FOV_SQ = 160f * 160f;

    public static volatile float offsetX = 0f;
    public static volatile float offsetY = 0f;
    public static volatile boolean minimalMode = true;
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
    private volatile float srcW = 1520f;
    private volatile float srcH = 720f;
    private volatile long lastPacketMs = 0L;
    private long lastInvalidateMs = 0L;

    private final Paint drawPaint = new Paint();
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lockPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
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

        centerPaint.setStyle(Paint.Style.STROKE);

        lockPaint.setStyle(Paint.Style.STROKE);
        lockPaint.setStrokeWidth(2.5f);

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

    public void commitWriteBuffer(float w, float h, int count) {
        this.srcW = w;
        this.srcH = h;
        this.activeCount = (count > MAX_TARGETS) ? MAX_TARGETS : Math.max(0, count);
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
            if (activeCount != 0) {
                activeCount = 0;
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

            float cx = vw * 0.5f;
            float cy = vh * 0.5f;

            boolean live = (lastPacketMs > 0) && ((System.currentTimeMillis() - lastPacketMs) <= 600);
            int count = live ? activeCount : 0;

            canvas.drawText(live ? "LIVE" : "WAIT", 24f, 28f, hudPaint);

            boolean hasLock = false;
            float bestDistSq = LOCK_FOV_SQ;
            float bestHx = 0f;
            float bestHy = 0f;
            float bestHeadR = 8f;

            if (count > 0) {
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

                    float dx = hx - cx;
                    float dy = hy - cy;
                    float d2 = dx * dx + dy * dy;
                    if (d2 < bestDistSq) {
                        bestDistSq = d2;
                        bestHx = hx;
                        bestHy = hy;
                        float r = bh * 0.14f;
                        if (r < 6f) r = 6f;
                        else if (r > 18f) r = 18f;
                        bestHeadR = r;
                        hasLock = true;
                    }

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
            }

            boolean onHead = false;
            if (hasLock) {
                float triggerR = bestHeadR + 6f;
                onHead = (bestDistSq <= triggerR * triggerR);
                lockPaint.setColor(onHead ? 0xFF00FF66 : 0xE600FFFF);
                canvas.drawCircle(bestHx, bestHy, bestHeadR, lockPaint);
            }

            if (onHead) {
                centerPaint.setColor(0xFF00FF66);
                centerPaint.setStrokeWidth(2.6f);
                canvas.drawCircle(cx, cy, 5.0f, centerPaint);
            } else {
                centerPaint.setColor(0x9900FFFF);
                centerPaint.setStrokeWidth(1.5f);
                canvas.drawCircle(cx, cy, 3.5f, centerPaint);
            }
        } catch (Throwable ignored) {
        }
    }
}
