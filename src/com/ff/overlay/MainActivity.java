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
    private Button btnStyle;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 56, 48, 48);

        tvStatus = new TextView(this);
        tvStatus.setTextSize(15f);
        tvStatus.setPadding(0, 0, 0, 20);
        root.addView(tvStatus);

        Button btnPerm = new Button(this);
        btnPerm.setText("1. Cap quyen Overlay");
        btnPerm.setOnClickListener(v -> startActivity(
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()))));
        root.addView(btnPerm);

        Button btnStart = new Button(this);
        btnStart.setText("2. Bat Overlay (On dinh)");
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

        btnStyle = new Button(this);
        btnStyle.setOnClickListener(v -> {
            OverlayView.minimalMode = !OverlayView.minimalMode;
            OverlayView.refreshActive();
            updateStatus();
        });
        root.addView(btnStyle);

        Button btnBattery = new Button(this);
        btnBattery.setText("Mo cai dat Pin (Chon Khong han che cho FFOverlay)");
        btnBattery.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable ignored) {}
        });
        root.addView(btnBattery);

        LinearLayout rowX = new LinearLayout(this);
        rowX.setOrientation(LinearLayout.HORIZONTAL);
        rowX.setPadding(0, 20, 0, 8);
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
                + "\nOffset: X=" + (int) OverlayView.offsetX + ", Y=" + (int) OverlayView.offsetY
                + "\nDong doi: DA TAT | Toi da: 12 muc tieu");
        btnStyle.setText("Kieu ve: " + (OverlayView.minimalMode ? "SIEU NHE (Cham+Gach)" : "KHUNG MANH"));
    }
}
