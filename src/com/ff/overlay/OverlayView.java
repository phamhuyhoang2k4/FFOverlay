package com.ff.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

public class OverlayView extends View {
    public static final int MAX_TARGETS = 16;
    private static final long MIN_DRAW_MS = 33L; // Gioi han toi da ~30 FPS

    public static volatile float offsetX = 0f;
    public static volatile float offsetY = 0f;
    // true = chi ve cham dau + gach doc manh + so met (sieu nhe); false = ve khung manh
    public static volatile boolean minimalMode = true;
    private static volatile OverlayView activeInstance = null;

    public static final class Target {
        public float headX;
        public float headY;
        public float feetY;
        public int dist;
        public int isBot;
    }

    // Bang chuoi khoang cach tao san 1 lan duy nhat -> 0 cap phat String trong onDraw
    private static final String[] DIST_LABELS = new String[501];
    static {
        for (int i = 0; i < DIST_LABELS.length; i++) {
            DIST_LABELS[i] = i + "m";
        }
    }

    // 2 bo dem xoay vong (double buffer) de khong bao gio tao mang moi khi nhan UDP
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
    private final Paint centerPaint = new Paint();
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

            boolean live = (lastPacketMs > 0) && ((System.currentTimeMillis() - lastPacketMs) <= 600);
            int count = live ? activeCount : 0;

            canvas.drawText(live ? "LIVE" : "WAIT", 24f, 28f, hudPaint);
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
                    // Sieu nhe: 1 cham dau + 1 gach doc ngan theo truc than
                    drawPaint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(hx, hy, 3.5f, drawPaint);
                    canvas.drawLine(hx, hy + 4f, hx, fy, drawPaint);
                } else {
                    // Khung manh 1 lenh drawRect duy nhat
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
