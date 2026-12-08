package com.ff.overlay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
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

public class OverlayService extends Service {
    private static final String CHANNEL_ID = "ff_overlay_channel";
    private static final int UDP_DATA_P = 27015;
    private static final int UDP_CTRL_P = 27016;

    private static final String STOP_CMD =
            "kill $(cat /data/local/tmp/ff_loop.pid 2>/dev/null) 2>/dev/null; "
            + "rm -f /data/local/tmp/ff_loop.pid; "
            + "killall ff_reader 2>/dev/null; "
            + "pkill -f /data/local/tmp/ff_reader 2>/dev/null";

    private static final String START_CMD =
            STOP_CMD + "; "
            + "echo $$ > /data/local/tmp/ff_loop.pid; "
            + "while true; do "
            + "  if pidof com.dts.freefireth >/dev/null 2>&1; then "
            + "    /data/local/tmp/ff_reader >/dev/null 2>&1; "
            + "  fi; "
            + "  sleep 2; "
            + "done";

    private WindowManager windowManager;
    private OverlayView overlayView;
    private volatile boolean running = false;
    private DatagramSocket socket;
    private Thread udpThread;
    private Thread readerThread;
    private volatile Process readerProcess;

    public static void sendConfigToReader() {
        sendConfigDelayed(0L);
    }

    private static void sendConfigDelayed(final long delayMs) {
        final String msg = String.format(Locale.US, "CFG,%d,%.0f,%.2f,%.2f,%.0f,%.0f",
                OverlayView.aimEnabled ? 1 : 0,
                OverlayView.bodyPad,
                OverlayView.aimGain,
                OverlayView.aimY,
                OverlayView.fireX,
                OverlayView.fireY);
        new Thread(() -> {
            try {
                if (delayMs > 0L) Thread.sleep(delayMs);
                try (DatagramSocket s = new DatagramSocket()) {
                    byte[] b = msg.getBytes(StandardCharsets.UTF_8);
                    s.send(new DatagramPacket(b, b.length, InetAddress.getByName("127.0.0.1"), UDP_CTRL_P));
                }
            } catch (Throwable ignored) {}
        }, "ff-cfg-sender").start();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        startForegroundCompat();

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

        readerThread = new Thread(this::startNativeReader, "ff-reader-launcher");
        readerThread.start();

        // Gui dong bo cau hinh sau 2.5s de dam bao ff_reader da mo xong cong 27016
        sendConfigDelayed(2500L);
    }

    private void startNativeReader() {
        byte[] drain = new byte[256];
        try {
            ProcessBuilder pb = new ProcessBuilder("su", "-c", START_CMD);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            readerProcess = p;
            InputStream in = p.getInputStream();
            while (running && in.read(drain) != -1) {
            }
            p.waitFor();
        } catch (Throwable ignored) {
        }
    }

    private void startForegroundCompat() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "FFOverlay Service", NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
            Notification notif = new Notification.Builder(this, CHANNEL_ID)
                    .setContentTitle("FFOverlay dang chay")
                    .setContentText("ESP + Vuot dau theo than | UDP:" + UDP_DATA_P)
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
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (socket != null) socket.close();

        Process proc = readerProcess;
        readerProcess = null;
        if (proc != null) {
            proc.destroyForcibly();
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
