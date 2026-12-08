package com.ff.overlay;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private TextView tvStatus;
    private Button btnToggleLines;
    private Button btnToggleNames;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 64, 48, 48);

        tvStatus = new TextView(this);
        tvStatus.setTextSize(16f);
        tvStatus.setPadding(0, 0, 0, 24);
        root.addView(tvStatus);

        Button btnPerm = new Button(this);
        btnPerm.setText("1. Cap quyen hien thi tren ung dung khac");
        btnPerm.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        });
        root.addView(btnPerm);

        Button btnStart = new Button(this);
        btnStart.setText("2. Bat Overlay (UDP 27015)");
        btnStart.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Hay cap quyen Overlay truoc!", Toast.LENGTH_SHORT).show();
                return;
            }
            startForegroundService(new Intent(this, OverlayService.class));
            Toast.makeText(this, "Da bat FFOverlay", Toast.LENGTH_SHORT).show();
            updateStatus();
        });
        root.addView(btnStart);

        Button btnStop = new Button(this);
        btnStop.setText("3. Tat Overlay");
        btnStop.setOnClickListener(v -> {
            stopService(new Intent(this, OverlayService.class));
            Toast.makeText(this, "Da tat FFOverlay", Toast.LENGTH_SHORT).show();
            updateStatus();
        });
        root.addView(btnStop);

        // Hang nut bat/tat nhanh duong dan huong va ten
        LinearLayout rowToggle = new LinearLayout(this);
        rowToggle.setOrientation(LinearLayout.HORIZONTAL);
        rowToggle.setPadding(0, 24, 0, 8);

        btnToggleLines = new Button(this);
        btnToggleLines.setOnClickListener(v -> {
            OverlayView.showLines = !OverlayView.showLines;
            OverlayView.refreshActive();
            updateStatus();
        });
        rowToggle.addView(btnToggleLines);

        btnToggleNames = new Button(this);
        btnToggleNames.setOnClickListener(v -> {
            OverlayView.showNames = !OverlayView.showNames;
            OverlayView.refreshActive();
            updateStatus();
        });
        rowToggle.addView(btnToggleNames);
        root.addView(rowToggle);

        // Hang nut can chinh Offset X/Y
        LinearLayout rowX = new LinearLayout(this);
        rowX.setOrientation(LinearLayout.HORIZONTAL);
        rowX.setPadding(0, 16, 0, 8);
        rowX.addView(makeAdjustBtn("X -5", () -> OverlayView.offsetX -= 5f));
        rowX.addView(makeAdjustBtn("X +5", () -> OverlayView.offsetX += 5f));
        rowX.addView(makeAdjustBtn("Reset", () -> {
            OverlayView.offsetX = 0f;
            OverlayView.offsetY = 0f;
        }));
        root.addView(rowX);

        LinearLayout rowY = new LinearLayout(this);
        rowY.setOrientation(LinearLayout.HORIZONTAL);
        rowY.addView(makeAdjustBtn("Y -5", () -> OverlayView.offsetY -= 5f));
        rowY.addView(makeAdjustBtn("Y +5", () -> OverlayView.offsetY += 5f));
        root.addView(rowY);

        setContentView(root);
        updateStatus();
    }

    private Button makeAdjustBtn(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> {
            action.run();
            OverlayView.refreshActive();
            updateStatus();
        });
        return b;
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void updateStatus() {
        boolean ok = Settings.canDrawOverlays(this);
        tvStatus.setText("Quyen Overlay: " + (ok ? "DA CAP" : "CHUA CAP")
                + "\nOffset can chinh: X=" + (int) OverlayView.offsetX
                + ", Y=" + (int) OverlayView.offsetY
                + "\nMau sac: Do <35m | Cam 35-100m | Xanh lo >100m");
        btnToggleLines.setText("Duong ke: " + (OverlayView.showLines ? "BAT" : "TAT"));
        btnToggleNames.setText("Ten: " + (OverlayView.showNames ? "BAT" : "TAT"));
    }
}
