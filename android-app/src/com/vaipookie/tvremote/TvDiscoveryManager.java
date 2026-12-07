package com.vaipookie.tvremote;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;

/**
 * Discovers Android TV Remote v2 devices using NsdManager (_androidtvremote2._tcp),
 * raw UDP mDNS multicast probe, and optional /24 port-6466 TLS cert probing fallback.
 * Also sends Wake-on-LAN magic packets over UDP broadcast.
 */
public final class TvDiscoveryManager {
    private static final String SERVICE_TYPE = "_androidtvremote2._tcp.";

    private final Context context;
    private final AppStore store;
    private final CertHelper certHelper;
    private final ConcurrentHashMap<String, JSONObject> nsdCache = new ConcurrentHashMap<>();

    public TvDiscoveryManager(Context context, AppStore store, CertHelper certHelper) {
        this.context = context.getApplicationContext();
        this.store = store;
        this.certHelper = certHelper;
    }

    public JSONArray discover(boolean deepScan) {
        ConcurrentHashMap<String, JSONObject> found = new ConcurrentHashMap<>();

        if (deepScan) {
            nsdCache.clear();
        }

        // Run NsdManager + raw mDNS query in parallel
        CountDownLatch nsdDone = new CountDownLatch(1);
        Thread nsdThread = new Thread(() -> {
            runNsdPass(found, deepScan ? 1500 : 950);
            nsdDone.countDown();
        }, "atv-nsd");
        nsdThread.start();

        sendRawMdnsQuery(found, deepScan ? 1100 : 700);
        try {
            nsdDone.await(deepScan ? 2800 : 1800, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }

        // Fast-probe known cached and paired hosts BEFORE falling back to a 254-IP subnet scan
        if (found.isEmpty()) {
            Set<String> quickCandidates = new LinkedHashSet<>(nsdCache.keySet());
            for (JSONObject saved : store.listDevices()) {
                String h = saved.optString("host", "").trim();
                if (!h.isEmpty()) quickCandidates.add(h);
            }
            if (!quickCandidates.isEmpty()) {
                ExecutorService cachePool = Executors.newFixedThreadPool(Math.min(8, quickCandidates.size()));
                List<Callable<Void>> checks = new ArrayList<>();
                for (final String knownHost : quickCandidates) {
                    checks.add(() -> {
                        probeHostQuick(knownHost, found, "mdns");
                        return null;
                    });
                }
                try {
                    cachePool.invokeAll(checks, 1500, TimeUnit.MILLISECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                } finally {
                    cachePool.shutdownNow();
                }
            }
        }

        // Fallback /24 subnet TLS port 6466 scan when requested or when NSD/mDNS/cache found nothing
        if (deepScan || found.isEmpty()) {
            scanLocalSubnet(found);
        }

        // Merge saved paired status (match by host first, then MAC for DHCP changes)
        for (JSONObject item : found.values()) {
            String host = item.optString("host", "").trim();
            JSONObject saved = store.getDevice(host);
            if (saved == null) {
                String itemMac = item.optString("mac", "").trim();
                if (!itemMac.isEmpty()) {
                    saved = store.findDeviceByMac(itemMac);
                }
            }
            try {
                item.put("paired", saved != null && saved.optBoolean("paired", false));
                if (saved != null) {
                    if (item.optString("name", "").isEmpty()) {
                        item.put("name", saved.optString("name", "Android TV"));
                    }
                    if (item.optString("mac", "").isEmpty()) {
                        item.put("mac", saved.optString("mac", ""));
                    }
                }
            } catch (JSONException ignored) {
            }
        }

        // Include paired devices even if offline right now
        for (JSONObject saved : store.listDevices()) {
            String host = saved.optString("host", "");
            if (!host.isEmpty() && !found.containsKey(host)) {
                try {
                    JSONObject entry = new JSONObject();
                    entry.put("host", host);
                    entry.put("name", saved.optString("name", host));
                    entry.put("port", saved.optInt("api_port", 6466));
                    entry.put("pair_port", saved.optInt("pair_port", 6467));
                    entry.put("mac", saved.optString("mac", ""));
                    entry.put("source", "saved");
                    entry.put("paired", saved.optBoolean("paired", false));
                    found.put(host, entry);
                } catch (JSONException ignored) {
                }
            }
        }

        JSONArray arr = new JSONArray();
        for (JSONObject item : found.values()) {
            arr.put(item);
        }
        return arr;
    }

    @SuppressWarnings("deprecation")
    private void runNsdPass(Map<String, JSONObject> out, long durationMs) {
        NsdManager nsd = null;
        WifiManager.MulticastLock lock = null;
        NsdManager.DiscoveryListener listener = null;
        final Object resolveLock = new Object();
        final ExecutorService resolveExec = Executors.newSingleThreadExecutor();
        try {
            WifiManager wifi = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                lock = wifi.createMulticastLock("tvremote-mdns");
                lock.setReferenceCounted(false);
                lock.acquire();
            }
            nsd = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
            if (nsd == null) return;

            final NsdManager nsdRef = nsd;
            listener = new NsdManager.DiscoveryListener() {
                @Override
                public void onDiscoveryStarted(String regType) {}

                @Override
                public void onServiceFound(NsdServiceInfo service) {
                    if (resolveExec.isShutdown()) return;
                    try {
                        resolveExec.execute(() -> {
                            synchronized (resolveLock) {
                                CountDownLatch done = new CountDownLatch(1);
                                try {
                                    nsdRef.resolveService(service, new NsdManager.ResolveListener() {
                                        @Override
                                        public void onResolveFailed(NsdServiceInfo info, int errorCode) {
                                            done.countDown();
                                        }

                                        @Override
                                        public void onServiceResolved(NsdServiceInfo info) {
                                            try {
                                                InetAddress addr = pickIpv4Address(info);
                                                if (addr == null) return;
                                                String host = addr.getHostAddress();
                                                if (host == null || host.isEmpty() || host.startsWith("127.")) return;

                                                String name = info.getServiceName();
                                                if (name == null || name.isEmpty()) name = "Android TV";
                                                String mac = "";
                                                if (android.os.Build.VERSION.SDK_INT >= 21 && info.getAttributes() != null) {
                                                    byte[] bt = info.getAttributes().get("bt");
                                                    if (bt != null) {
                                                        mac = new String(bt, StandardCharsets.UTF_8).trim().toUpperCase(Locale.US);
                                                    }
                                                }
                                                JSONObject item = new JSONObject();
                                                item.put("host", host);
                                                item.put("name", name);
                                                item.put("port", info.getPort() > 0 ? info.getPort() : 6466);
                                                item.put("pair_port", 6467);
                                                item.put("mac", mac);
                                                item.put("source", "mdns");
                                                nsdCache.put(host, item);
                                                out.put(host, item);
                                            } catch (JSONException ignored) {
                                            } finally {
                                                done.countDown();
                                            }
                                        }
                                    });
                                    done.await(3000, TimeUnit.MILLISECONDS);
                                } catch (Throwable ignored) {
                                }
                            }
                        });
                    } catch (Throwable ignored) {
                    }
                }

                @Override public void onServiceLost(NsdServiceInfo service) {}
                @Override public void onDiscoveryStopped(String serviceType) {}
                @Override public void onStartDiscoveryFailed(String serviceType, int errorCode) {}
                @Override public void onStopDiscoveryFailed(String serviceType, int errorCode) {}
            };

            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener);
            Thread.sleep(durationMs);
        } catch (Throwable ignored) {
        } finally {
            if (nsd != null && listener != null) {
                try {
                    nsd.stopServiceDiscovery(listener);
                } catch (Throwable ignored) {
                }
            }
            resolveExec.shutdown();
            try {
                resolveExec.awaitTermination(1200, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            resolveExec.shutdownNow();
            if (lock != null && lock.isHeld()) {
                try {
                    lock.release();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void sendRawMdnsQuery(Map<String, JSONObject> out, int listenMs) {
        WifiManager.MulticastLock lock = null;
        DatagramSocket sock = null;
        MulticastSocket mcSock = null;
        InetAddress group = null;
        Set<String> candidates = new LinkedHashSet<>();
        try {
            WifiManager wifi = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                lock = wifi.createMulticastLock("tvremote-raw-mdns");
                lock.setReferenceCounted(false);
                lock.acquire();
            }
            group = InetAddress.getByName("224.0.0.251");
            try {
                mcSock = new MulticastSocket(null);
                mcSock.setReuseAddress(true);
                mcSock.bind(new InetSocketAddress(5353));
                NetworkInterface lanIf = findPreferredLanNetworkInterface();
                if (lanIf != null) {
                    try {
                        mcSock.setNetworkInterface(lanIf);
                    } catch (Throwable ignored) {
                    }
                }
                mcSock.joinGroup(group);
                sock = mcSock;
            } catch (Throwable ignored) {
                if (mcSock != null) {
                    try { mcSock.close(); } catch (Throwable ignored2) {}
                    mcSock = null;
                }
                sock = new DatagramSocket();
            }
            sock.setSoTimeout(250);
            byte[] query = buildMdnsPtrQuery("_androidtvremote2._tcp.local.");
            sock.send(new DatagramPacket(query, query.length, group, 5353));

            long deadline = System.currentTimeMillis() + listenMs;
            byte[] buf = new byte[2048];
            while (System.currentTimeMillis() < deadline) {
                try {
                    DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                    sock.receive(pkt);
                    String host = pkt.getAddress().getHostAddress();
                    if (host == null || host.startsWith("127.") || !(pkt.getAddress() instanceof Inet4Address)) {
                        continue;
                    }
                    String rawText = new String(pkt.getData(), 0, pkt.getLength(), StandardCharsets.ISO_8859_1);
                    if (rawText.toLowerCase(Locale.US).contains("_androidtvremote2")) {
                        candidates.add(host);
                    }
                } catch (java.net.SocketTimeoutException ignored) {
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (mcSock != null && group != null) {
                try { mcSock.leaveGroup(group); } catch (Throwable ignored) {}
            }
            if (sock != null) {
                try { sock.close(); } catch (Throwable ignored) {}
            }
            if (lock != null && lock.isHeld()) {
                try { lock.release(); } catch (Throwable ignored) {}
            }
        }

        if (!candidates.isEmpty()) {
            ExecutorService probePool = Executors.newFixedThreadPool(Math.min(8, candidates.size()));
            List<Callable<Void>> tasks = new ArrayList<>();
            for (final String host : candidates) {
                tasks.add(() -> {
                    probeHostQuick(host, out, "mdns");
                    return null;
                });
            }
            try {
                probePool.invokeAll(tasks, 1800, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } finally {
                probePool.shutdownNow();
            }
        }
    }

    private static byte[] buildMdnsPtrQuery(String name) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // DNS header: ID=0, Flags=0, QDCOUNT=1, AN/NS/AR=0
        out.write(0); out.write(0);
        out.write(0); out.write(0);
        out.write(0); out.write(1);
        out.write(0); out.write(0);
        out.write(0); out.write(0);
        out.write(0); out.write(0);
        for (String label : name.split("\\.")) {
            if (label.isEmpty()) continue;
            byte[] b = label.getBytes(StandardCharsets.UTF_8);
            out.write(b.length);
            out.write(b, 0, b.length);
        }
        out.write(0);
        out.write(0); out.write(12);   // QTYPE = PTR
        out.write(0x80); out.write(1); // QCLASS = IN with QU (unicast response) bit
        return out.toByteArray();
    }

    private void scanLocalSubnet(Map<String, JSONObject> out) {
        String localIp = getLocalIpv4();
        if (localIp == null) return;
        int lastDot = localIp.lastIndexOf('.');
        if (lastDot <= 0) return;
        String prefix = localIp.substring(0, lastDot + 1);

        ExecutorService pool = Executors.newFixedThreadPool(80);
        List<Callable<JSONObject>> tasks = new ArrayList<>();
        for (int i = 1; i <= 254; i++) {
            final String candidate = prefix + i;
            if (candidate.equals(localIp) || out.containsKey(candidate)) continue;
            tasks.add(() -> probeHostTls(candidate));
        }
        try {
            List<Future<JSONObject>> results = pool.invokeAll(tasks, 7500, TimeUnit.MILLISECONDS);
            for (Future<JSONObject> f : results) {
                if (f.isDone() && !f.isCancelled()) {
                    try {
                        JSONObject item = f.get();
                        if (item != null) {
                            String host = item.optString("host");
                            if (!out.containsKey(host)) {
                                out.put(host, item);
                                nsdCache.put(host, item);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdownNow();
        }
    }

    private void probeHostQuick(String host, Map<String, JSONObject> out, String source) {
        if (out.containsKey(host)) return;
        JSONObject item = probeHostTls(host);
        if (item != null) {
            try {
                item.put("source", source);
                nsdCache.put(host, item);
                out.putIfAbsent(host, item);
            } catch (JSONException ignored) {
            }
        }
    }

    private JSONObject probeHostTls(String host) {
        if (certHelper == null) return null;
        try (Socket raw = new Socket()) {
            raw.connect(new InetSocketAddress(host, 6466), 500);
            raw.setSoTimeout(1200);
            String name = "Android TV (" + host + ")";
            String mac = "";
            SSLContext ctx = certHelper.createMutualTlsContext();
            try (SSLSocket ssl = (SSLSocket) ctx.getSocketFactory().createSocket(raw, host, 6466, false)) {
                ssl.startHandshake();
                Certificate[] certs = ssl.getSession().getPeerCertificates();
                if (certs == null || certs.length == 0) {
                    return null;
                }
                if (certs[0] instanceof X509Certificate) {
                    String[] info = CertHelper.extractNameAndMac((X509Certificate) certs[0]);
                    if (!info[0].isEmpty()) name = info[0];
                    if (!info[1].isEmpty()) mac = info[1];
                }
            }
            JSONObject obj = new JSONObject();
            obj.put("host", host);
            obj.put("name", name);
            obj.put("port", 6466);
            obj.put("pair_port", 6467);
            obj.put("mac", mac);
            obj.put("source", "scan");
            return obj;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public JSONObject sendWol(String host, String mac) throws Exception {
        String targetMac = mac == null ? "" : mac.trim();
        if (targetMac.isEmpty() && host != null && !host.isEmpty()) {
            JSONObject dev = store.getDevice(host);
            if (dev != null) targetMac = dev.optString("mac", "");
        }
        String hex = targetMac.replaceAll("[^0-9A-Fa-f]", "");
        if (hex.length() != 12) {
            throw new IllegalArgumentException("Valid MAC address required for Wake-on-LAN");
        }
        byte[] macBytes = new byte[6];
        for (int i = 0; i < 6; i++) {
            macBytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        String formattedMac = String.format(Locale.US, "%02X:%02X:%02X:%02X:%02X:%02X",
                macBytes[0], macBytes[1], macBytes[2], macBytes[3], macBytes[4], macBytes[5]);

        byte[] magic = new byte[102];
        for (int i = 0; i < 6; i++) magic[i] = (byte) 0xFF;
        for (int r = 0; r < 16; r++) {
            System.arraycopy(macBytes, 0, magic, 6 + r * 6, 6);
        }

        List<String> targets = new ArrayList<>();
        targets.add("255.255.255.255");
        String bcast = getBroadcastIpv4();
        if (bcast != null && !targets.contains(bcast)) targets.add(bcast);
        if (host != null && !host.isEmpty() && !targets.contains(host)) targets.add(host);

        JSONArray sentArr = new JSONArray();
        try (DatagramSocket ds = new DatagramSocket()) {
            ds.setBroadcast(true);
            for (String ip : targets) {
                try {
                    InetAddress addr = InetAddress.getByName(ip);
                    ds.send(new DatagramPacket(magic, magic.length, addr, 9));
                    ds.send(new DatagramPacket(magic, magic.length, addr, 7));
                    sentArr.put(ip + ":9");
                } catch (Throwable ignored) {
                }
            }
        }

        JSONObject res = new JSONObject();
        res.put("ok", true);
        res.put("mac", formattedMac);
        res.put("sent_to", sentArr);
        return res;
    }

    @SuppressWarnings("deprecation")
    private static InetAddress pickIpv4Address(NsdServiceInfo info) {
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                for (InetAddress a : info.getHostAddresses()) {
                    if (isUsableIpv4(a)) return a;
                }
            } catch (Throwable ignored) {
            }
        }
        InetAddress single = info.getHost();
        return isUsableIpv4(single) ? single : null;
    }

    private static boolean isUsableIpv4(InetAddress addr) {
        return addr instanceof Inet4Address && !addr.isLinkLocalAddress() && !addr.isLoopbackAddress();
    }

    private static boolean isLanInterfaceName(String name) {
        if (name == null) return true;
        String lower = name.toLowerCase(Locale.US);
        return !lower.startsWith("rmnet") && !lower.startsWith("tun")
                && !lower.startsWith("ppp") && !lower.startsWith("v4-");
    }

    private NetworkInterface findPreferredLanNetworkInterface() {
        try {
            String localIp = getLocalIpv4();
            if (localIp != null) {
                NetworkInterface nif = NetworkInterface.getByInetAddress(InetAddress.getByName(localIp));
                if (nif != null) return nif;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private LinkProperties findPreferredLanLinkProperties(ConnectivityManager cm) {
        if (cm == null) return null;
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                Network[] all = cm.getAllNetworks();
                for (Network net : all) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                    if (caps != null
                            && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                            || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
                            && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                        LinkProperties lp = cm.getLinkProperties(net);
                        if (lp != null) return lp;
                    }
                }
                Network active = cm.getActiveNetwork();
                if (active != null) {
                    return cm.getLinkProperties(active);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private String getLocalIpv4() {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            LinkProperties lp = findPreferredLanLinkProperties(cm);
            if (lp != null) {
                for (LinkAddress la : lp.getLinkAddresses()) {
                    InetAddress addr = la.getAddress();
                    if (isUsableIpv4(addr)) {
                        return addr.getHostAddress();
                    }
                }
            }
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback() || !isLanInterfaceName(nif.getName())) continue;
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (isUsableIpv4(a)) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private String getBroadcastIpv4() {
        try {
            String localIp = getLocalIpv4();
            if (localIp != null) {
                InetAddress localAddr = InetAddress.getByName(localIp);
                NetworkInterface nif = NetworkInterface.getByInetAddress(localAddr);
                if (nif != null) {
                    for (InterfaceAddress ia : nif.getInterfaceAddresses()) {
                        if (ia.getAddress() instanceof Inet4Address && ia.getBroadcast() != null) {
                            return ia.getBroadcast().getHostAddress();
                        }
                    }
                }
                ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
                LinkProperties lp = findPreferredLanLinkProperties(cm);
                if (lp != null) {
                    for (LinkAddress la : lp.getLinkAddresses()) {
                        InetAddress addr = la.getAddress();
                        if (isUsableIpv4(addr)) {
                            int prefix = la.getPrefixLength();
                            if (prefix >= 0 && prefix <= 32) {
                                byte[] raw = addr.getAddress();
                                int ipInt = ((raw[0] & 0xFF) << 24) | ((raw[1] & 0xFF) << 16)
                                        | ((raw[2] & 0xFF) << 8) | (raw[3] & 0xFF);
                                int mask = prefix == 0 ? 0 : (~0 << (32 - prefix));
                                int bcast = ipInt | ~mask;
                                return ((bcast >>> 24) & 0xFF) + "." + ((bcast >>> 16) & 0xFF)
                                        + "." + ((bcast >>> 8) & 0xFF) + "." + (bcast & 0xFF);
                            }
                        }
                    }
                }
            }
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback() || !isLanInterfaceName(nif.getName())) continue;
                for (InterfaceAddress ia : nif.getInterfaceAddresses()) {
                    if (ia.getAddress() instanceof Inet4Address && ia.getBroadcast() != null) {
                        return ia.getBroadcast().getHostAddress();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
