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
    private Button btnAimToggle;
    private Button btnAimSpot;
    private Button btnStyle;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 52, 48, 48);

        tvStatus = new TextView(this);
        tvStatus.setTextSize(15f);
        tvStatus.setPadding(0, 0, 0, 18);
        root.addView(tvStatus);

        Button btnPerm = new Button(this);
        btnPerm.setText("1. Cap quyen Overlay");
        btnPerm.setOnClickListener(v -> startActivity(
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()))));
        root.addView(btnPerm);

        Button btnStart = new Button(this);
        btnStart.setText("2. Bat Overlay + Vuot dau");
        btnStart.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Hay cap quyen Overlay truoc!", Toast.LENGTH_SHORT).show();
                return;
            }
            startForegroundService(new Intent(this, OverlayService.class));
            OverlayService.sendConfigToReader();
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

        // Hang dieu khien vuot dau
        LinearLayout rowAim = new LinearLayout(this);
        rowAim.setOrientation(LinearLayout.HORIZONTAL);
        rowAim.setPadding(0, 18, 0, 8);

        btnAimToggle = new Button(this);
        btnAimToggle.setOnClickListener(v -> {
            OverlayView.aimEnabled = !OverlayView.aimEnabled;
            OverlayService.sendConfigToReader();
            OverlayView.refreshActive();
            updateStatus();
        });
        rowAim.addView(btnAimToggle);

        btnAimSpot = new Button(this);
        btnAimSpot.setOnClickListener(v -> {
            OverlayView.aimY = (OverlayView.aimY < 0.12f) ? 0.18f : 0.06f;
            OverlayService.sendConfigToReader();
            updateStatus();
        });
        rowAim.addView(btnAimSpot);
        root.addView(rowAim);

        // Hang chinh bien dem quanh than (Pad) & luc vuot (Gain)
        LinearLayout rowTune = new LinearLayout(this);
        rowTune.setOrientation(LinearLayout.HORIZONTAL);
        rowTune.addView(makeAdjustBtn("Bien -4", () -> {
            OverlayView.bodyPad = Math.max(0f, OverlayView.bodyPad - 4f);
            OverlayService.sendConfigToReader();
        }));
        rowTune.addView(makeAdjustBtn("Bien +4", () -> {
            OverlayView.bodyPad = Math.min(48f, OverlayView.bodyPad + 4f);
            OverlayService.sendConfigToReader();
        }));
        rowTune.addView(makeAdjustBtn("Luc -0.04", () -> {
            OverlayView.aimGain = Math.max(0.10f, OverlayView.aimGain - 0.04f);
            OverlayService.sendConfigToReader();
        }));
        rowTune.addView(makeAdjustBtn("Luc +0.04", () -> {
            OverlayView.aimGain = Math.min(0.65f, OverlayView.aimGain + 0.04f);
            OverlayService.sendConfigToReader();
        }));
        root.addView(rowTune);

        btnStyle = new Button(this);
        btnStyle.setOnClickListener(v -> {
            OverlayView.minimalMode = !OverlayView.minimalMode;
            OverlayView.refreshActive();
            updateStatus();
        });
        root.addView(btnStyle);

        LinearLayout rowX = new LinearLayout(this);
        rowX.setOrientation(LinearLayout.HORIZONTAL);
        rowX.setPadding(0, 14, 0, 6);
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
        tvStatus.setText("Overlay: " + (ok ? "DA CAP" : "CHUA CAP")
                + " | Nut ban: (" + (int) OverlayView.fireX + "," + (int) OverlayView.fireY + ")"
                + "\nBien than: " + (int) OverlayView.bodyPad + "px | Luc vuot: " + String.format("%.2f", OverlayView.aimGain)
                + "\nOffset MH: X=" + (int) OverlayView.offsetX + ", Y=" + (int) OverlayView.offsetY);
        btnAimToggle.setText("Vuot dau: " + (OverlayView.aimEnabled ? "BAT" : "TAT"));
        btnAimSpot.setText("Diem: " + (OverlayView.aimY < 0.12f ? "DAU" : "CO-NGUC"));
        btnStyle.setText("Ve: " + (OverlayView.minimalMode ? "SIEU NHE" : "KHUNG MANH"));
    }
}
