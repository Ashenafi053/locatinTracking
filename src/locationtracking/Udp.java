package locationtracking;

import java.io.IOException;
import java.net.*;
import java.nio.charset.Charset;
import java.util.*;

/**
 * UDP discovery. Every network node listens for "WHO|device" on
 *   - the broadcast port (any datagram sent to the local network's broadcast address),
 *   - the multicast port, after joining the multicast group of every region above it,
 *   - a private direct port (TCP port + 1000), used when broadcast is unavailable on this machine.
 * A node answers  HAVE|network|YES|address  or  HAVE|network|NO|  to the sender.
 */
public class Udp {
    public static final int BCAST_PORT = 5999, MCAST_PORT = 5998, DIRECT_OFFSET = 1000;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    // ------------------------------------------------------------ node side

    public static class Responder {
        private final NodeServer node;
        private final Topology topo;
        private final Topology.Entry me;

        public Responder(NodeServer node, Topology topo, Topology.Entry me) {
            this.node = node; this.topo = topo; this.me = me;
        }

        public void start() {
            try {
                DatagramSocket s = new DatagramSocket((SocketAddress) null);
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(BCAST_PORT));
                s.setBroadcast(true);
                listen(s, "broadcast");
            } catch (Exception e) { node.log("warning: UDP broadcast listener not started: " + e); }
            try {
                MulticastSocket s = new MulticastSocket((SocketAddress) null);
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(MCAST_PORT));
                for (String anc : topo.ancestors(me.name)) {
                    Topology.Entry g = topo.get(anc);
                    if (g != null && g.group != null) s.joinGroup(InetAddress.getByName(g.group));
                }
                listen(s, "multicast");
            } catch (Exception e) { node.log("warning: UDP multicast listener not started: " + e); }
            try {
                DatagramSocket s = new DatagramSocket((SocketAddress) null);
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(me.port + DIRECT_OFFSET));
                listen(s, "direct");
            } catch (Exception e) { node.log("warning: UDP direct listener not started: " + e); }
        }

        private void listen(final DatagramSocket s, final String kind) {
            Thread t = new Thread(new Runnable() {
                public void run() {
                    byte[] buf = new byte[1024];
                    while (true) {
                        DatagramPacket p = new DatagramPacket(buf, buf.length);
                        try { s.receive(p); } catch (IOException e) { return; }
                        String msg = new String(p.getData(), 0, p.getLength(), UTF8).trim();
                        String reply = answer(msg);
                        node.log("UDP " + kind + " from " + p.getAddress().getHostAddress() + ": " + msg + (reply == null ? "" : "  -> " + reply));
                        if (reply != null) {
                            byte[] b = reply.getBytes(UTF8);
                            try { s.send(new DatagramPacket(b, b.length, p.getSocketAddress())); } catch (IOException ignored) { }
                        }
                    }
                }
            }, "udp-" + kind);
            t.setDaemon(true);
            t.start();
        }

        private String answer(String msg) {
            String[] f = msg.split("\\|", -1);
            if (f.length >= 2 && f[0].equals("WHO")) {
                String addr = node.addressOf(f[1]);
                return "HAVE|" + me.name + "|" + (addr != null ? "YES|" + addr : "NO|");
            }
            return null;
        }
    }

    // ------------------------------------------------------------ client side

    public static List<InetAddress> broadcastTargets() {
        Set<InetAddress> set = new LinkedHashSet<InetAddress>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses())
                    if (ia.getBroadcast() != null) set.add(ia.getBroadcast());
            }
        } catch (SocketException ignored) { }
        try { set.add(InetAddress.getByName("255.255.255.255")); } catch (UnknownHostException ignored) { }
        return new ArrayList<InetAddress>(set);
    }

    /** Sends msg to every target:port and collects the distinct replies for waitMs. Throws if nothing could be sent. */
    public static List<String> ask(String msg, List<InetSocketAddress> targets, int waitMs, boolean multicast) throws IOException {
        DatagramSocket s;
        if (multicast) { MulticastSocket ms = new MulticastSocket(); ms.setTimeToLive(1); s = ms; }
        else { s = new DatagramSocket(); s.setBroadcast(true); }
        try {
            byte[] b = msg.getBytes(UTF8);
            boolean sent = false;
            IOException last = null;
            for (InetSocketAddress t : targets) {
                try { s.send(new DatagramPacket(b, b.length, t)); sent = true; }
                catch (IOException e) { last = e; }
            }
            if (!sent) throw last != null ? last : new IOException("no target");
            Set<String> got = new LinkedHashSet<String>();
            long end = System.currentTimeMillis() + waitMs;
            byte[] buf = new byte[1024];
            while (true) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                s.setSoTimeout((int) left);
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try { s.receive(p); } catch (SocketTimeoutException e) { break; }
                got.add(new String(p.getData(), 0, p.getLength(), UTF8).trim());
            }
            return new ArrayList<String>(got);
        } finally { s.close(); }
    }

    public static List<InetSocketAddress> broadcastAddresses() {
        List<InetSocketAddress> l = new ArrayList<InetSocketAddress>();
        for (InetAddress a : broadcastTargets()) l.add(new InetSocketAddress(a, BCAST_PORT));
        return l;
    }

    /** One direct datagram per node of the topology (fallback when broadcast is unavailable). */
    public static List<InetSocketAddress> directAddresses(Topology topo) {
        List<InetSocketAddress> l = new ArrayList<InetSocketAddress>();
        for (Topology.Entry e : topo.nodes()) l.add(new InetSocketAddress(e.host, e.port + DIRECT_OFFSET));
        return l;
    }
}
