package com.ff.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import java.util.Collections;
import java.util.List;

public class OverlayView extends View {
    public static volatile float offsetX = 0f;
    public static volatile float offsetY = 0f;
    private static volatile OverlayView activeInstance = null;

    public static class Target {
        public float headX;
        public float headY;
        public float feetY;
        public float boxH;
        public float dist;
        public int isAlly;
        public int isBot;
        public String nick;
    }

    private volatile List<Target> targets = Collections.emptyList();
    private volatile float srcW = 1520f;
    private volatile float srcH = 720f;
    private volatile long frameCount = 0L;
    private volatile long lastPacketMs = 0L;

    private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudBg = new Paint();
    private final Paint hudText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public OverlayView(Context context) {
        super(context);
        activeInstance = this;

        boxPaint.setStyle(Paint.Style.STROKE);
        boxPaint.setStrokeWidth(2.5f);

        headPaint.setStyle(Paint.Style.FILL);

        textFill.setColor(Color.WHITE);
        textFill.setTextSize(22f);
        textFill.setTextAlign(Paint.Align.CENTER);

        textStroke.setColor(Color.BLACK);
        textStroke.setStyle(Paint.Style.STROKE);
        textStroke.setStrokeWidth(4f);
        textStroke.setTextSize(22f);
        textStroke.setTextAlign(Paint.Align.CENTER);

        hudBg.setColor(0x88000000);
        hudText.setColor(0xFF00FF66);
        hudText.setTextSize(22f);

        centerPaint.setColor(0xCC00FFFF);
        centerPaint.setStyle(Paint.Style.STROKE);
        centerPaint.setStrokeWidth(2f);
    }

    public static void refreshActive() {
        OverlayView v = activeInstance;
        if (v != null) v.postInvalidate();
    }

    public void detachInstance() {
        if (activeInstance == this) activeInstance = null;
    }

    public void updateFrame(float w, float h, long frameId, List<Target> list) {
        this.srcW = w;
        this.srcH = h;
        this.frameCount = frameId;
        this.targets = list;
        this.lastPacketMs = System.currentTimeMillis();
        postInvalidate();
    }

    public void clearIfStale() {
        if (lastPacketMs > 0 && (System.currentTimeMillis() - lastPacketMs) > 600) {
            if (!targets.isEmpty()) {
                targets = Collections.emptyList();
                postInvalidate();
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int vw = getWidth();
        int vh = getHeight();
        if (vw <= 0 || vh <= 0) return;

        List<Target> list = this.targets;
        boolean live = (lastPacketMs > 0) && ((System.currentTimeMillis() - lastPacketMs) <= 600);

        // Thanh trang thai nho o goc tren trai de xac nhan Overlay dang hoat dong
        String status = "FFOverlay " + vw + "x" + vh
                + (live ? (" | LIVE Tgt:" + list.size() + " F:" + frameCount) : " | CHO UDP:27015")
                + (offsetX != 0 || offsetY != 0 ? (" | Off:" + (int) offsetX + "," + (int) offsetY) : "");
        float tw = hudText.measureText(status);
        canvas.drawRect(24f, 12f, 44f + tw, 44f, hudBg);
        canvas.drawText(status, 34f, 35f, hudText);

        // Cham tron nho tai dung tam man hinh de kiem chung do khop tam ngam
        canvas.drawCircle(vw * 0.5f, vh * 0.5f, 5f, centerPaint);

        if (!live || list.isEmpty()) return;

        float sx = (srcW > 1f) ? (vw / srcW) : 1f;
        float sy = (srcH > 1f) ? (vh / srcH) : 1f;

        for (int i = 0; i < list.size(); i++) {
            Target t = list.get(i);
            float hx = t.headX * sx + offsetX;
            float hy = t.headY * sy + offsetY;
            float fy = t.feetY * sy + offsetY;
            float bh = Math.max(8f, fy - hy);
            float bw = bh * 0.48f;

            int color = (t.isAlly == 1) ? 0xFF34C759
                      : (t.isBot == 1 ? 0xFFFFCC00 : 0xFFFF3B30);
            boxPaint.setColor(color);
            headPaint.setColor(color);

            // Khung 2D om nhan vat + cham vi tri dau
            canvas.drawRect(hx - bw * 0.5f, hy, hx + bw * 0.5f, fy, boxPaint);
            canvas.drawCircle(hx, hy, 4f, headPaint);

            // Ten + khoang cach phia tren dau
            String label = (t.nick != null && !t.nick.isEmpty() ? t.nick : "Player")
                    + " [" + Math.round(t.dist) + "m]";
            float ty = hy - 8f;
            canvas.drawText(label, hx, ty, textStroke);
            canvas.drawText(label, hx, ty, textFill);
        }
    }
}
