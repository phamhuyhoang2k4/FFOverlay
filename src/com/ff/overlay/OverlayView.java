package com.ff.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

public class OverlayView extends View {
    public static final int MAX_TARGETS = 16;
    private static final long MIN_DRAW_MS = 30L;

    public static volatile float offsetX = 0f;
    public static volatile float offsetY = 0f;
    public static volatile boolean minimalMode = true;
    public static volatile boolean showHud = true;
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
    // count rieng cho tung buffer: het bi tinh trang count moi + buffer cu (tearing)
    private final int[] countByBuf = new int[2];

    private volatile int activeBuf = 0;
    private volatile float srcW = 1520f;
    private volatile float srcH = 720f;
    private volatile long lastPacketMs = 0L;
    private long lastInvalidateMs = 0L;

    private int frameCount = 0;
    private long fpsWindowStart = 0L;
    private int fps = 0;

    private final Paint drawPaint = new Paint();
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPaint = new Paint();
    private final Paint hudPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public OverlayView(Context context) {
        super(context);
        activeInstance = this;

        for (int i = 0; i < MAX_TARGETS; i++) {
            buf0[i] = new Target();
            buf1[i] = new Target();
        }

        drawPaint.setStrokeWidth(2.4f);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(17f);
        textPaint.setFakeBoldText(true);

        centerPaint.setColor(0x9900FFFF);
        centerPaint.setStyle(Paint.Style.STROKE);
        centerPaint.setStrokeWidth(1.5f);

        hudPaint.setColor(0xCC00FF66);
        hudPaint.setTextSize(15f);
        hudPaint.setFakeBoldText(true);
    }

    public static void refreshActive() {
        OverlayView v = activeInstance;
        if (v != null) v.postInvalidate();
    }

    public static long lastPacketAt() {
        OverlayView v = activeInstance;
        return (v != null) ? v.lastPacketMs : 0L;
    }

    public void detachInstance() {
        if (activeInstance == this) activeInstance = null;
    }

    public Target[] getWriteBuffer() {
        return (activeBuf == 0) ? buf1 : buf0;
    }

    /** Ghi xong buffer roi moi flip: 1 buffer luon "sach" cho onDraw doc. */
    public void commitWriteBuffer(float w, float h, int count) {
        int writeBuf = (activeBuf == 0) ? 1 : 0;
        countByBuf[writeBuf] = (count > MAX_TARGETS) ? MAX_TARGETS : Math.max(0, count);
        this.srcW = w;
        this.srcH = h;

        long now = System.currentTimeMillis();
        this.lastPacketMs = now;
        this.activeBuf = writeBuf;

        if (now - lastInvalidateMs >= MIN_DRAW_MS) {
            lastInvalidateMs = now;
            postInvalidate();
        }
    }

    public void clearIfStale() {
        if (lastPacketMs > 0 && (System.currentTimeMillis() - lastPacketMs) > 800) {
            if (countByBuf[activeBuf] != 0) {
                countByBuf[activeBuf] = 0;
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

            long now = System.currentTimeMillis();
            boolean live = (lastPacketMs > 0) && ((now - lastPacketMs) <= 800);
            int count = live ? countByBuf[activeBuf] : 0;

            if (now - fpsWindowStart >= 1000L) {
                fps = frameCount;
                frameCount = 0;
                fpsWindowStart = now;
            }
            frameCount++;

            if (showHud) {
                hudPaint.setColor(live ? 0xCC00FF66 : 0xCCFF3B30);
                canvas.drawText((live ? "LIVE " : "WAIT ") + fps + "fps  T:" + count,
                        20f, 30f, hudPaint);
            }
            canvas.drawCircle(vw * 0.5f, vh * 0.5f, 3.5f, centerPaint);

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
                    canvas.drawCircle(hx, hy, 3.6f, drawPaint);
                    canvas.drawLine(hx, hy + 4f, hx, fy, drawPaint);
                } else {
                    float halfW = bh * 0.24f;
                    drawPaint.setStyle(Paint.Style.STROKE);
                    canvas.drawRect(hx - halfW, hy, hx + halfW, fy, drawPaint);
                    canvas.drawLine(hx - halfW, hy, hx + halfW, hy, drawPaint);
                }

                int d = t.dist;
                if (d < 0) d = 0;
                else if (d > 500) d = 500;
                textPaint.setColor(color);
                canvas.drawText(DIST_LABELS[d], hx, hy - 6f, textPaint);
            }
        } catch (Throwable ignored) {}
    }
}
