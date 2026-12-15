package com.ff.overlay;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;

public class MainActivity extends Activity {
    private static final String BIN = "/data/local/tmp/ff_reader";
    private static final String OUT = "/data/local/tmp/ff_diag.txt";

    private TextView tvStatus;
    private Button btnStyle;
    private Button btnHud;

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

        Button btnDiag = new Button(this);
        btnDiag.setText("4. Chan doan (--diag)  <-- chay trong tran");
        btnDiag.setOnClickListener(v -> runReader("-diag"));
        root.addView(btnDiag);

        Button btnScan = new Button(this);
        btnScan.setText("5. Quet class (--scan)");
        btnScan.setOnClickListener(v -> runReader("-scan"));
        root.addView(btnScan);

        btnStyle = new Button(this);
        btnStyle.setOnClickListener(v -> {
            OverlayView.minimalMode = !OverlayView.minimalMode;
            OverlayView.refreshActive();
            updateStatus();
        });
        root.addView(btnStyle);

        btnHud = new Button(this);
        btnHud.setOnClickListener(v -> {
            OverlayView.showHud = !OverlayView.showHud;
            OverlayView.refreshActive();
            updateStatus();
        });
        root.addView(btnHud);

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

        ScrollView sc = new ScrollView(this);
        sc.addView(root);
        setContentView(sc);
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

    /** Chay binary qua su roi hien output ra dialog (khong can quyen doc /sdcard). */
    private void runReader(final String mode) {
        Toast.makeText(this, "Dang chay " + mode + " ...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final String cmd = BIN + " " + mode + " > " + OUT + " 2>&1";
            try {
                new ProcessBuilder("su", "-c", cmd).start().waitFor();
            } catch (Throwable ignored) {}
            String out = execSu("cat " + OUT + " 2>/dev/null");
            runOnUiThread(() -> showOutput(mode, out));
        }).start();
    }

    private String execSu(String cmd) {
        StringBuilder sb = new StringBuilder();
        try {
            Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
                if (sb.length() > 200000) break;
            }
            br.close();
            p.waitFor();
        } catch (Throwable t) {
            sb.append("LOI: ").append(t);
        }
        return sb.toString();
    }

    private void showOutput(String title, final String text) {
        TextView tv = new TextView(this);
        tv.setTextSize(10f);
        tv.setTextIsSelectable(true);
        tv.setPadding(32, 24, 32, 24);
        tv.setText(text.isEmpty() ? "(khong co output - da push binary chua?)" : text);

        ScrollView sc = new ScrollView(this);
        sc.addView(tv, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(sc)
                .setPositiveButton("Copy", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("ffdiag", text));
                    Toast.makeText(this, "Da copy", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Dong", null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void updateStatus() {
        boolean ok = Settings.canDrawOverlays(this);
        long last = OverlayView.lastPacketAt();
        String alive = (last == 0L) ? "chua co du lieu"
                : ("goi tin cuoi: " + ((System.currentTimeMillis() - last) / 1000) + "s truoc");
        tvStatus.setText("Quyen Overlay: " + (ok ? "DA CAP" : "CHUA CAP")
                + "\nOffset: X=" + (int) OverlayView.offsetX + ", Y=" + (int) OverlayView.offsetY
                + "\nReader: " + alive);
        btnStyle.setText("Kieu ve: " + (OverlayView.minimalMode ? "SIEU NHE (Cham+Gach)" : "KHUNG MANH"));
        btnHud.setText("HUD (LIVE/fps): " + (OverlayView.showHud ? "BAT" : "TAT"));
    }
}
