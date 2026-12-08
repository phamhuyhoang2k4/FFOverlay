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
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class OverlayService extends Service {
    private static final String CHANNEL_ID = "ff_overlay_channel";
    private static final int UDP_PORT = 27015;

    // Dung chung 1 phien su de tu dong cho game mo va tranh thong bao root lap lai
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
            windowManager.addView(overlayView, params);
        }

        running = true;
        udpThread = new Thread(this::udpLoop, "ff-udp-receiver");
        udpThread.start();

        readerThread = new Thread(this::startNativeReader, "ff-reader-launcher");
        readerThread.start();
    }

    private void startNativeReader() {
        try {
            readerProcess = new ProcessBuilder("su", "-c", START_CMD).start();
            readerProcess.waitFor();
        } catch (Exception ignored) {
        }
    }

    private void startForegroundCompat() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "FFOverlay Service", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        Notification notif = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("FFOverlay dang chay")
                .setContentText("Dang chay ff_reader & lang nghe UDP:" + UDP_PORT)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build();
        startForeground(1, notif);
    }

    private void udpLoop() {
        byte[] buf = new byte[4096];
        try {
            socket = new DatagramSocket(null);
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress("127.0.0.1", UDP_PORT));
            socket.setSoTimeout(300);

            DatagramPacket pkt = new DatagramPacket(buf, buf.length);
            while (running) {
                try {
                    socket.receive(pkt);
                    String payload = new String(pkt.getData(), 0, pkt.getLength(), StandardCharsets.UTF_8);
                    parseAndApply(payload);
                } catch (SocketTimeoutException ignored) {
                    if (overlayView != null) overlayView.clearIfStale();
                } catch (Exception ignored) {
                    if (!running) break;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        }
    }

    private void parseAndApply(String payload) {
        String[] lines = payload.split("\n");
        float srcW = 1520f;
        float srcH = 720f;
        long frameId = 0L;
        List<OverlayView.Target> list = new ArrayList<>();

        for (String line : lines) {
            if (line.startsWith("F,")) {
                String[] h = line.split(",");
                if (h.length >= 5) {
                    try {
                        srcW = Float.parseFloat(h[1]);
                        srcH = Float.parseFloat(h[2]);
                        frameId = Long.parseLong(h[4].trim());
                    } catch (Exception ignored) {}
                }
            } else if (line.startsWith("T,")) {
                String[] p = line.split(",", 9);
                if (p.length >= 9) {
                    try {
                        OverlayView.Target t = new OverlayView.Target();
                        t.headX  = Float.parseFloat(p[1]);
                        t.headY  = Float.parseFloat(p[2]);
                        t.feetY  = Float.parseFloat(p[3]);
                        t.boxH   = Float.parseFloat(p[4]);
                        t.dist   = Float.parseFloat(p[5]);
                        t.isAlly = Integer.parseInt(p[6]);
                        t.isBot  = Integer.parseInt(p[7]);
                        t.nick   = p[8].trim();
                        list.add(t);
                    } catch (Exception ignored) {}
                }
            }
        }

        if (overlayView != null) {
            overlayView.updateFrame(srcW, srcH, frameId, list);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_NOT_STICKY;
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
            } catch (Exception ignored) {}
        }, "ff-reader-stopper").start();

        if (overlayView != null) {
            overlayView.detachInstance();
            if (windowManager != null) {
                try {
                    windowManager.removeView(overlayView);
                } catch (Exception ignored) {}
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
