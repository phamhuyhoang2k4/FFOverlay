package com.ff.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import java.util.Collections;
import java.util.List;

public class OverlayView extends View {
    public static volatile float offsetX = 0f;
    public static volatile float offsetY = 0f;
    public static volatile boolean showLines = true;
    public static volatile boolean showNames = true;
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

    private final Paint boxOutline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();

    public OverlayView(Context context) {
        super(context);
        activeInstance = this;

        boxOutline.setColor(0xCC000000);
        boxOutline.setStyle(Paint.Style.STROKE);
        boxOutline.setStrokeWidth(4.5f);
        boxOutline.setStrokeCap(Paint.Cap.ROUND);

        boxPaint.setStyle(Paint.Style.STROKE);
        boxPaint.setStrokeWidth(2.2f);
        boxPaint.setStrokeCap(Paint.Cap.ROUND);

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(1.5f);

        headPaint.setStyle(Paint.Style.FILL);

        labelBg.setColor(0x99000000);
        labelBg.setStyle(Paint.Style.FILL);

        textFill.setColor(Color.WHITE);
        textFill.setTextAlign(Paint.Align.CENTER);
        textFill.setFakeBoldText(true);

        hudBg.setColor(0x88000000);
        hudText.setColor(0xFF00FF66);
        hudText.setTextSize(19f);

        centerPaint.setColor(0x9900FFFF);
        centerPaint.setStyle(Paint.Style.STROKE);
        centerPaint.setStrokeWidth(1.8f);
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

    private int pickColor(Target t) {
        if (t.isAlly == 1) return 0xFF34C759; // Xanh la: dong doi
        if (t.isBot == 1)  return 0xFFFFE600; // Vang: bot
        if (t.dist < 35f)  return 0xFFFF3B30; // Do: nguy hiem gan (<35m)
        if (t.dist < 100f) return 0xFFFF9F0A; // Cam: tam trung (35-100m)
        return 0xFF00E5FF;                    // Xanh lo: tam xa (>100m)
    }

    private void drawCornerBox(Canvas canvas, float l, float t, float r, float b, Paint p) {
        float w = r - l;
        float h = b - t;
        float cl = Math.max(5f, Math.min(w, h) * 0.28f);

        // Tren-trai
        canvas.drawLine(l, t, l + cl, t, p);
        canvas.drawLine(l, t, l, t + cl, p);
        // Tren-phai
        canvas.drawLine(r, t, r - cl, t, p);
        canvas.drawLine(r, t, r, t + cl, p);
        // Duoi-trai
        canvas.drawLine(l, b, l + cl, b, p);
        canvas.drawLine(l, b, l, b - cl, p);
        // Duoi-phai
        canvas.drawLine(r, b, r - cl, b, p);
        canvas.drawLine(r, b, r, b - cl, p);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int vw = getWidth();
        int vh = getHeight();
        if (vw <= 0 || vh <= 0) return;

        List<Target> list = this.targets;
        boolean live = (lastPacketMs > 0) && ((System.currentTimeMillis() - lastPacketMs) <= 600);

        // Thanh trang thai gon o goc tren trai
        String status = live ? ("LIVE | Muc tieu: " + list.size()) : "CHO UDP:27015";
        float tw = hudText.measureText(status);
        pillRect.set(20f, 10f, 38f + tw, 38f);
        canvas.drawRoundRect(pillRect, 8f, 8f, hudBg);
        canvas.drawText(status, 29f, 31f, hudText);

        // Cham tam nho
        canvas.drawCircle(vw * 0.5f, vh * 0.5f, 4f, centerPaint);

        if (!live || list.isEmpty()) return;

        float sx = (srcW > 1f) ? (vw / srcW) : 1f;
        float sy = (srcH > 1f) ? (vh / srcH) : 1f;
        float topCenterX = vw * 0.5f;

        // Duyet nguoc (xa -> gan) de muc tieu gan luon ve de len tren, khong bi che chu
        for (int i = list.size() - 1; i >= 0; i--) {
            Target t = list.get(i);
            float hx = t.headX * sx + offsetX;
            float hy = t.headY * sy + offsetY;
            float fy = t.feetY * sy + offsetY;

            // Giu kich thuoc khung toi thieu 12x20px cho muc tieu o xa de de nhin
            float rawH = fy - hy;
            float bh = Math.max(20f, rawH);
            float bw = Math.max(12f, bh * 0.48f);
            float midY = (hy + fy) * 0.5f;

            float top = (rawH < 20f) ? (midY - bh * 0.5f) : hy;
            float bottom = (rawH < 20f) ? (midY + bh * 0.5f) : fy;
            float left = hx - bw * 0.5f;
            float right = hx + bw * 0.5f;

            int color = pickColor(t);

            // 1. Duong ke dan huong manh tu canh tren
            if (showLines && t.isAlly == 0) {
                linePaint.setColor((color & 0x00FFFFFF) | 0x78000000);
                canvas.drawLine(topCenterX, 0f, hx, top, linePaint);
            }

            // 2. Khung 4 goc co vien den noi bat
            drawCornerBox(canvas, left, top, right, bottom, boxOutline);
            boxPaint.setColor(color);
            drawCornerBox(canvas, left, top, right, bottom, boxPaint);

            // 3. Cham vi tri dau (chi ve ro khi o tam gan/trung)
            if (rawH >= 16f) {
                headPaint.setColor(color);
                canvas.drawCircle(hx, hy, 3.5f, headPaint);
            }

            // 4. Nhan nen toi bo tron (muc tieu >120m thu gon chi hien khoang cach)
            boolean isFar = t.dist > 120f;
            String label;
            if (!showNames || isFar) {
                label = Math.round(t.dist) + "m";
            } else {
                String cleanNick = (t.nick != null && !t.nick.isEmpty()) ? t.nick : "Player";
                if (cleanNick.length() > 10) cleanNick = cleanNick.substring(0, 10);
                label = cleanNick + " [" + Math.round(t.dist) + "m]";
            }

            textFill.setTextSize(isFar ? 16f : 19f);
            textFill.setColor(isFar ? color : Color.WHITE);
            float textW = textFill.measureText(label);
            float textH = isFar ? 18f : 22f;
            float padX = 7f;
            float labelBottom = top - 5f;
            float labelTop = labelBottom - textH - 4f;

            pillRect.set(hx - textW * 0.5f - padX, labelTop, hx + textW * 0.5f + padX, labelBottom);
            canvas.drawRoundRect(pillRect, 6f, 6f, labelBg);
            canvas.drawText(label, hx, labelBottom - 5f, textFill);
        }
    }
}
