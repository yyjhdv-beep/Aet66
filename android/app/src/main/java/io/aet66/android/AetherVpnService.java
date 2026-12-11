package io.aet66.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.content.Intent;
import android.content.pm.PackageManager;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.RandomAccessFile;

public final class AetherVpnService extends VpnService {
    static final String ACTION_START = "io.aet66.android.START";
    static final String ACTION_STOP = "io.aet66.android.STOP";
    static final String ACTION_STATUS = "io.aet66.android.STATUS";
    static final String EXTRA_PROTOCOL = "protocol";
    static final String EXTRA_STATUS = "status";

    private static final String CHANNEL_ID = "aet66-vpn";
    private static final int NOTIFICATION_ID = 66;
    private static final String PREFS = "aet66";
    private static final String STATUS_KEY = "status";
    private static final String TAG = "Aet66Vpn";

    private volatile ParcelFileDescriptor vpnInterface;
    private volatile Process aetherProcess;
    private volatile boolean tunStarted;
    private volatile boolean stopping;
    private volatile String finalStatus = "آماده اتصال";

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            new Thread(() -> {
                stopTunnel();
                stopForeground(true);
                stopSelf(startId);
            }, "aet66-stop").start();
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(action)) {
            return START_NOT_STICKY;
        }

        stopping = false;
        finalStatus = "آماده اتصال";
        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification("در حال اتصال..."));
        publishStatus("در حال اتصال...");
        String protocol = intent.getStringExtra(EXTRA_PROTOCOL);
        if (!"wg".equals(protocol)) {
            protocol = "masque";
        }
        String selectedProtocol = protocol;
        new Thread(() -> runTunnel(selectedProtocol), "aet66-start").start();
        return START_NOT_STICKY;
    }

    @Override
    public void onRevoke() {
        stopTunnel();
        stopSelf();
        super.onRevoke();
    }

    @Override
    public void onDestroy() {
        stopTunnel();
        publishStatus(finalStatus);
        super.onDestroy();
    }

    private void runTunnel(String protocol) {
        try {
            Builder builder = new Builder()
                    .setSession("Aet66")
                    .setMtu(1500)
                    .addAddress("10.77.0.1", 30)
                    .addAddress("fd00:77::1", 126)
                    .addRoute("0.0.0.0", 0)
                    .addRoute("::", 0)
                    .addDnsServer("1.1.1.1")
                    .addDnsServer("2606:4700:4700::1111");
            try {
                builder.addDisallowedApplication(getPackageName());
            } catch (PackageManager.NameNotFoundException e) {
                throw new IOException("Unable to exclude Aet66 from its own VPN", e);
            }
            vpnInterface = builder.establish();
            if (vpnInterface == null) {
                throw new IOException("Android did not create the VPN interface");
            }
            if (stopping) {
                return;
            }

            File executable = new File(getApplicationInfo().nativeLibraryDir, "libaether.so");
            if (!executable.isFile()) {
                throw new IOException("Aether executable is missing from this APK");
            }
            File config = new File(getFilesDir(), "aether.toml");
            File log = new File(getFilesDir(), "aether.log");
            aetherProcess = new ProcessBuilder(
                    executable.getAbsolutePath(),
                    "--protocol", protocol,
                    "--config", config.getAbsolutePath(),
                    "--bind", "127.0.0.1:1819")
                    .directory(getFilesDir())
                    .redirectErrorStream(true)
                    .redirectOutput(log)
                    .start();
            if (stopping) {
                return;
            }

            File tunConfig = new File(getFilesDir(), "tun2socks.yml");
            writeTunConfig(tunConfig);
            if (stopping) {
                return;
            }
            if (!TunBridge.TProxyStartService(tunConfig.getAbsolutePath(), vpnInterface.getFd())) {
                throw new IOException("Unable to start the TUN-to-SOCKS bridge");
            }
            tunStarted = true;
            if (stopping) {
                return;
            }
            Thread monitor = new Thread(() -> monitorCoreLog(log), "aet66-monitor");
            monitor.start();

            int exitCode = aetherProcess.waitFor();
            if (!stopping) {
                throw new IOException("Aether stopped unexpectedly (exit " + exitCode + ")");
            }
        } catch (IOException e) {
            if (!stopping) {
                publishFailure(e.getMessage());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (!stopping) {
                publishFailure("راه‌اندازی قطع شد");
            }
        } catch (LinkageError e) {
            if (!stopping) {
                publishFailure("کتابخانهٔ بومی VPN بارگذاری نشد");
            }
        } catch (SecurityException e) {
            if (!stopping) {
                publishFailure("اجازهٔ لازم برای راه‌اندازی VPN در دسترس نیست");
            }
        } finally {
            stopTunnel();
            stopForeground(true);
            stopSelf();
        }
    }

    private void writeTunConfig(File file) throws IOException {
        String config = "tunnel:\n"
                + "  mtu: 1500\n"
                + "  ipv4: 10.77.0.1\n"
                + "  ipv6: 'fd00:77::1'\n"
                + "socks5:\n"
                + "  port: 1819\n"
                + "  address: 127.0.0.1\n"
                + "  udp: 'udp'\n"
                + "misc:\n"
                + "  log-level: warn\n";
        try (FileWriter writer = new FileWriter(file, false)) {
            writer.write(config);
        }
    }

    private void monitorCoreLog(File log) {
        long position = 0;
        try {
            while (!stopping && aetherProcess != null) {
                try (RandomAccessFile input = new RandomAccessFile(log, "r")) {
                    input.seek(position);
                    String line;
                    while ((line = input.readLine()) != null) {
                        position = input.getFilePointer();
                        if (line.contains("exposing socks5") || line.contains("serving socks5")) {
                            publishStatus("متصل");
                            updateNotification("متصل");
                            return;
                        }
                    }
                }
                Thread.sleep(500);
            }
        } catch (IOException e) {
            if (!stopping) {
                Log.w(TAG, "Unable to monitor Aether startup logs", e);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized void stopTunnel() {
        stopping = true;
        if (tunStarted) {
            try {
                if (!TunBridge.TProxyStopService()) {
                    Log.w(TAG, "TUN bridge did not report a clean stop");
                }
            } catch (LinkageError e) {
                Log.e(TAG, "Unable to stop the TUN bridge", e);
            }
            tunStarted = false;
        }
        Process process = aetherProcess;
        aetherProcess = null;
        if (process != null) {
            process.destroy();
            try {
                if (!process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
        }
        ParcelFileDescriptor descriptor = vpnInterface;
        vpnInterface = null;
        if (descriptor != null) {
            try {
                descriptor.close();
            } catch (IOException e) {
                Log.w(TAG, "Unable to close the VPN descriptor", e);
            }
        }
    }

    private void publishFailure(String message) {
        String status = "خطا: " + (message == null ? "اتصال برقرار نشد" : message);
        finalStatus = status;
        publishStatus(status);
    }

    private void publishStatus(String status) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(STATUS_KEY, status).apply();
        Intent intent = new Intent(ACTION_STATUS)
                .setPackage(getPackageName())
                .putExtra(EXTRA_STATUS, status);
        sendBroadcast(intent);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Aet66 VPN", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String status) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPendingIntent = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE);
        Intent stopIntent = new Intent(this, AetherVpnService.class).setAction(ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getService(
                this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return builder
                .setContentTitle("Aet66")
                .setContentText(status)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentIntent(openPendingIntent)
                .setOngoing(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "قطع اتصال", stopPendingIntent)
                .build();
    }

    private void updateNotification(String status) {
        getSystemService(NotificationManager.class)
                .notify(NOTIFICATION_ID, buildNotification(status));
    }
}
