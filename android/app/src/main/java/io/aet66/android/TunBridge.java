package io.aet66.android;

final class TunBridge {
    static {
        System.loadLibrary("hev-socks5-tunnel");
    }

    private TunBridge() {}

    static native boolean TProxyStartService(String configPath, int fd);
    static native boolean TProxyStopService();
    static native boolean TProxyIsRunning();
}
