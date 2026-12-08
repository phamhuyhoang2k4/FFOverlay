package com.ff.overlay;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private TextView tvStatus;
    private Button btnStyle;
    private Button btnAimSpot;
    private String currentModeText = "DA TAT";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(44, 48, 44, 48);
        scroll.addView(root);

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

        // Nut chinh: CHI DINH VI (khong khoi tao /dev/uinput, khong keo tam)
        Button btnEspOnly = new Button(this);
        btnEspOnly.setText("2. Bat CHI DINH VI (Khong keo tam)");
        btnEspOnly.setOnClickListener(v -> startMode(true));
        root.addView(btnEspOnly);

        // Nut phu: Neu muon thu nghiem lai ghim tam
        Button btnEspAim = new Button(this);
        btnEspAim.setText("3. Bat Dinh vi + Ghim tam (Thu nghiem)");
        btnEspAim.setOnClickListener(v -> startMode(false));
        root.addView(btnEspAim);

        Button btnStop = new Button(this);
        btnStop.setText("4. Tat tat ca");
        btnStop.setOnClickListener(v -> {
            stopService(new Intent(this, OverlayService.class));
            OverlayView.aimEnabled = false;
            currentModeText = "DA TAT";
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

        LinearLayout rowX = new LinearLayout(this);
        rowX.setOrientation(LinearLayout.HORIZONTAL);
        rowX.setPadding(0, 16, 0, 6);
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

        // Khu vuc tinh chinh rieng cho che do Nut 3 (khong anh huong khi dung Nut 2)
        TextView tvAimHeader = new TextView(this);
        tvAimHeader.setText("\n--- Tuy chinh rieng cho che do Nut 3 ---");
        tvAimHeader.setTextSize(13f);
        root.addView(tvAimHeader);

        btnAimSpot = new Button(this);
        btnAimSpot.setOnClickListener(v -> {
            OverlayView.aimY = (OverlayView.aimY < 0.12f) ? 0.18f : 0.08f;
            OverlayService.sendConfigToReader();
            updateStatus();
        });
        root.addView(btnAimSpot);

        LinearLayout rowFov = new LinearLayout(this);
        rowFov.setOrientation(LinearLayout.HORIZONTAL);
        rowFov.addView(makeAdjustBtn("FOV -20", () -> {
            OverlayView.aimFov = Math.max(60f, OverlayView.aimFov - 20f);
            OverlayService.sendConfigToReader();
        }));
        rowFov.addView(makeAdjustBtn("FOV +20", () -> {
            OverlayView.aimFov = Math.min(360f, OverlayView.aimFov + 20f);
            OverlayService.sendConfigToReader();
        }));
        rowFov.addView(makeAdjustBtn("Gain -0.04", () -> {
            OverlayView.aimGain = Math.max(0.08f, OverlayView.aimGain - 0.04f);
            OverlayService.sendConfigToReader();
        }));
        rowFov.addView(makeAdjustBtn("Gain +0.04", () -> {
            OverlayView.aimGain = Math.min(0.60f, OverlayView.aimGain + 0.04f);
            OverlayService.sendConfigToReader();
        }));
        root.addView(rowFov);

        setContentView(scroll);
        updateStatus();
    }

    private void startMode(boolean espOnly) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Hay cap quyen Overlay truoc!", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent it = new Intent(this, OverlayService.class);
        it.putExtra(OverlayService.EXTRA_ESP_ONLY, espOnly);
        startForegroundService(it);
        currentModeText = espOnly ? "CHI DINH VI (ESP ONLY)" : "DINH VI + GHIM TAM";
        Toast.makeText(this, "Da bat: " + currentModeText, Toast.LENGTH_SHORT).show();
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
                + "\nChe do hien tai: " + currentModeText
                + "\nOffset MH: X=" + (int) OverlayView.offsetX + ", Y=" + (int) OverlayView.offsetY
                + "\nThong so Nut 3: FOV=" + (int) OverlayView.aimFov
                + " | Gain=" + String.format("%.2f", OverlayView.aimGain));
        btnStyle.setText("Kieu ve: " + (OverlayView.minimalMode ? "SIEU NHE (Cham+Gach)" : "KHUNG MANH"));
        btnAimSpot.setText("Diem ghim (Nut 3): " + (OverlayView.aimY < 0.12f ? "DAU" : "NGUC"));
    }
}
