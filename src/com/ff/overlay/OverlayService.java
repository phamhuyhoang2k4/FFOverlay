package com.ff.overlay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.view.Gravity;
import android.view.WindowManager;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public class OverlayService extends Service {
    public static final String EXTRA_ESP_ONLY = "esp_only";
    private static final String PREFS_NAME = "ff_overlay_prefs";
    private static final String KEY_ESP_ONLY = "esp_only";
    private static final String CHANNEL_ID = "ff_overlay_channel";
    private static final int UDP_DATA_P = 27015;
    private static final int UDP_CTRL_P = 27016;

    private static final String STOP_CMD =
            "kill $(cat /data/local/tmp/ff_loop.pid 2>/dev/null) 2>/dev/null; "
            + "rm -f /data/local/tmp/ff_loop.pid; "
            + "killall -9 ff_reader 2>/dev/null; "
            + "pkill -9 -f /data/local/tmp/ff_reader 2>/dev/null";

    private WindowManager windowManager;
    private OverlayView overlayView;
    private volatile boolean running = false;
    private DatagramSocket socket;
    private Thread udpThread;
    private final Object procLock = new Object();
    private final AtomicInteger launchGen = new AtomicInteger(0);
    private Process readerProcess;

    private static String buildStartCmd(boolean espOnly) {
        String arg = espOnly ? " --esp-only" : "";
        return STOP_CMD + "; "
                + "echo $$ > /data/local/tmp/ff_loop.pid; "
                + "while true; do "
                + "  if pidof com.dts.freefireth >/dev/null 2>&1; then "
                + "    /data/local/tmp/ff_reader" + arg + " >/dev/null 2>&1; "
                + "  fi; "
                + "  sleep 2; "
                + "done";
    }

    public static void sendConfigToReader() {
        final String msg = String.format(Locale.US, "CFG,%d,%.0f,%.2f,%.2f,%.0f,%.0f",
                OverlayView.aimEnabled ? 1 : 0,
                OverlayView.aimFov,
                OverlayView.aimGain,
                OverlayView.aimY,
                OverlayView.fireX,
                OverlayView.fireY);
        new Thread(() -> {
            try (DatagramSocket s = new DatagramSocket()) {
                byte[] b = msg.getBytes(StandardCharsets.UTF_8);
                s.send(new DatagramPacket(b, b.length, InetAddress.getByName("127.0.0.1"), UDP_CTRL_P));
            } catch (Throwable ignored) {}
        }, "ff-cfg-sender").start();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        updateForegroundNotif(true);

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        overlayView = new OverlayView(this);

        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;

        if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        if (windowManager != null) {
            try {
                windowManager.addView(overlayView, params);
            } catch (Throwable ignored) {}
        }

        running = true;
        udpThread = new Thread(this::udpLoop, "ff-udp-receiver");
        udpThread.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        boolean espOnly;
        if (intent != null && intent.hasExtra(EXTRA_ESP_ONLY)) {
            espOnly = intent.getBooleanExtra(EXTRA_ESP_ONLY, true);
            prefs.edit().putBoolean(KEY_ESP_ONLY, espOnly).apply();
        } else {
            espOnly = prefs.getBoolean(KEY_ESP_ONLY, true);
        }

        OverlayView.aimEnabled = !espOnly;
        OverlayView.refreshActive();
        updateForegroundNotif(espOnly);
        restartNativeReader(espOnly);
        return START_STICKY;
    }

    private void restartNativeReader(final boolean espOnly) {
        final int gen = launchGen.incrementAndGet();
        synchronized (procLock) {
            if (readerProcess != null) {
                readerProcess.destroyForcibly();
                readerProcess = null;
            }
        }

        new Thread(() -> {
            byte[] drain = new byte[256];
            try {
                ProcessBuilder pb = new ProcessBuilder("su", "-c", buildStartCmd(espOnly));
                pb.redirectErrorStream(true);
                Process p = pb.start();
                synchronized (procLock) {
                    if (!running || gen != launchGen.get()) {
                        p.destroyForcibly();
                        return;
                    }
                    readerProcess = p;
                }
                if (!espOnly) {
                    sendConfigToReader();
                }
                InputStream in = p.getInputStream();
                while (running && gen == launchGen.get() && in.read(drain) != -1) {
                }
                p.waitFor();
            } catch (Throwable ignored) {
            }
        }, "ff-reader-launcher-" + gen).start();
    }

    private void updateForegroundNotif(boolean espOnly) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "FFOverlay Service", NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
            String modeText = espOnly ? "CHI DINH VI (Khong keo tam)" : "Dinh vi + Ghim tam";
            Notification notif = new Notification.Builder(this, CHANNEL_ID)
                    .setContentTitle("FFOverlay: " + modeText)
                    .setContentText("UDP:" + UDP_DATA_P)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .build();
            startForeground(1, notif);
        } catch (Throwable ignored) {}
    }

    private void udpLoop() {
        byte[] buf = new byte[2048];
        try {
            socket = new DatagramSocket(null);
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress("127.0.0.1", UDP_DATA_P));
            socket.setSoTimeout(300);

            DatagramPacket pkt = new DatagramPacket(buf, buf.length);
            while (running) {
                try {
                    socket.receive(pkt);
                    parseAndCommitZeroAlloc(buf, pkt.getLength());
                } catch (SocketTimeoutException ignored) {
                    if (overlayView != null) overlayView.clearIfStale();
                } catch (Throwable ignored) {
                    if (!running) break;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        }
    }

    private void parseAndCommitZeroAlloc(byte[] data, int len) {
        OverlayView view = this.overlayView;
        if (view == null || len <= 0) return;

        OverlayView.Target[] out = view.getWriteBuffer();
        float srcW = 1520f;
        float srcH = 720f;
        int count = 0;
        boolean locking = false;

        int pos = 0;
        while (pos < len) {
            int lineEnd = pos;
            while (lineEnd < len && data[lineEnd] != '\n') lineEnd++;

            int lineLen = lineEnd - pos;
            if (lineLen >= 3 && data[pos + 1] == ',') {
                byte tag = data[pos];
                if (tag == 'F') {
                    int p1 = findComma(data, pos + 2, lineEnd);
                    int p2 = findComma(data, p1 + 1, lineEnd);
                    int p3 = findComma(data, p2 + 1, lineEnd);
                    if (p1 < lineEnd && p2 <= lineEnd) {
                        float w = parseFloatFast(data, pos + 2, p1);
                        float h = parseFloatFast(data, p1 + 1, p2);
                        if (w > 100f && h > 100f) {
                            srcW = w;
                            srcH = h;
                        }
                        if (p3 < lineEnd) {
                            locking = parseFloatFast(data, p3 + 1, lineEnd) > 0.5f;
                        }
                    }
                } else if (tag == 'T' && count < OverlayView.MAX_TARGETS) {
                    int c1 = findComma(data, pos + 2, lineEnd);
                    int c2 = findComma(data, c1 + 1, lineEnd);
                    int c3 = findComma(data, c2 + 1, lineEnd);
                    int c4 = findComma(data, c3 + 1, lineEnd);
                    if (c4 < lineEnd) {
                        OverlayView.Target t = out[count++];
                        t.headX = parseFloatFast(data, pos + 2, c1);
                        t.headY = parseFloatFast(data, c1 + 1, c2);
                        t.feetY = parseFloatFast(data, c2 + 1, c3);
                        t.dist  = (int) (parseFloatFast(data, c3 + 1, c4) + 0.5f);
                        t.isBot = (int) parseFloatFast(data, c4 + 1, lineEnd);
                    }
                }
            }
            pos = lineEnd + 1;
        }

        view.commitWriteBuffer(srcW, srcH, count, locking);
    }

    private static int findComma(byte[] b, int start, int end) {
        int i = start;
        while (i < end && b[i] != ',') i++;
        return i;
    }

    private static float parseFloatFast(byte[] b, int start, int end) {
        int i = start;
        while (i < end && (b[i] == ' ' || b[i] == '\r')) i++;
        if (i >= end) return 0f;

        boolean neg = false;
        if (b[i] == '-') {
            neg = true;
            i++;
        }

        float val = 0f;
        while (i < end && b[i] >= '0' && b[i] <= '9') {
            val = val * 10f + (b[i] - '0');
            i++;
        }
        if (i < end && b[i] == '.') {
            i++;
            float scale = 0.1f;
            while (i < end && b[i] >= '0' && b[i] <= '9') {
                val += (b[i] - '0') * scale;
                scale *= 0.1f;
                i++;
            }
        }
        return neg ? -val : val;
    }

    @Override
    public void onDestroy() {
        running = false;
        launchGen.incrementAndGet();
        if (socket != null) socket.close();

        synchronized (procLock) {
            if (readerProcess != null) {
                readerProcess.destroyForcibly();
                readerProcess = null;
            }
        }

        new Thread(() -> {
            try {
                new ProcessBuilder("su", "-c", STOP_CMD).start().waitFor();
            } catch (Throwable ignored) {}
        }, "ff-reader-stopper").start();

        if (overlayView != null) {
            overlayView.detachInstance();
            if (windowManager != null) {
                try {
                    windowManager.removeView(overlayView);
                } catch (Throwable ignored) {}
            }
            overlayView = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
