package locationtracking;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.*;

/**
 * The networked version of the system. It owns no data: every operation is a TCP or UDP
 * message to the node processes described in topology.txt. refreshState() copies what the
 * processes report into Zone objects so the GUI can draw the map.
 */
public class RemoteSystem implements LocationApi {
    private final Topology topo;
    private final Zone root;
    private final Map<String, Zone> zones = new LinkedHashMap<String, Zone>();      // lower-case name -> zone
    private final Map<String, Device> devices = new LinkedHashMap<String, Device>();
    private final Map<String, String> names = new HashMap<String, String>();        // key -> display name
    private final List<String> lastPath = new ArrayList<String>();
    private boolean shortcut = true;
    private int online, total;

    public RemoteSystem(Topology topo) {
        this.topo = topo;
        this.root = build(topo.root(), null);
    }

    private Zone build(Topology.Entry e, Zone parent) {
        Zone z = new Zone(e.name, parent);
        zones.put(e.name.toLowerCase(), z);
        for (Topology.Entry c : topo.children(e.name)) build(c, z);
        return z;
    }

    private static String key(String s) { return s.trim().toLowerCase(); }

    private Topology.Entry node(String name) {
        Topology.Entry e = topo.get(name);
        if (e == null || !e.isNode()) throw new IllegalArgumentException("Unknown network: " + name);
        return e;
    }

    // ------------------------------------------------------------ simple accessors

    public Zone getRoot() { return root; }
    public Zone network(String name) { return zones.get(key(name)); }
    public List<String> getLastPath() { return new ArrayList<String>(lastPath); }
    public Collection<Device> allDevices() { return devices.values(); }
    public String displayName(String k) { String n = names.get(k); return n == null ? k : n; }
    public void setShortcut(boolean on) { shortcut = on; }
    public String statusText() { return online + "/" + total + " processes online"; }

    public List<String> networkNames() {
        List<String> l = new ArrayList<String>();
        for (Topology.Entry e : topo.nodes()) l.add(e.name);
        return l;
    }

    public List<String> groupNames() {
        List<String> l = new ArrayList<String>();
        for (Topology.Entry e : topo.regions()) l.add(e.name);
        return l;
    }

    // ------------------------------------------------------------ polling

    public void refreshState() {
        online = 0;
        total = 0;
        for (Topology.Entry e : topo.all()) {
            total++;
            if (e.isHome()) continue;
            Zone z = zones.get(e.name.toLowerCase());
            Reply r = Net.call(e, "STATE");
            z.online = !r.unreachable;
            if (z.online) online++;
            z.devices.clear();
            z.forwarding.clear();
            z.pointers.clear();
            z.homeRecords.clear();
            if (r.unreachable) continue;
            for (String line : r.body) {
                String[] p = line.split("\\|", -1);
                if (p[0].equals("D") && p.length >= 4) { z.devices.add(key(p[1])); names.put(key(p[1]), p[1]); }
                else if (p[0].equals("F") && p.length >= 3) z.forwarding.put(p[1], p[2]);
                else if (p[0].equals("P") && p.length >= 3) {
                    Zone child = zones.get(p[2].toLowerCase());
                    if (child != null) z.pointers.put(p[1], child);
                }
            }
        }
        Reply h = Net.call(topo.home(), "STATE");
        if (!h.unreachable) {
            online++;
            devices.clear();
            for (String line : h.body) {
                String[] p = line.split("\\|", -1);
                if (p[0].equals("H") && p.length >= 5) {
                    Device d = new Device(p[1], p[2], p[3]);
                    d.currentNetwork = p[4];
                    devices.put(key(p[1]), d);
                    names.put(key(p[1]), p[1]);
                }
            }
        }
        for (Zone z : zones.values()) z.homeRecords.clear();
        for (Device d : devices.values()) {
            Zone home = zones.get(d.homeNetwork.toLowerCase());
            if (home != null) home.homeRecords.put(key(d.name), d.currentNetwork);
        }
    }

    public LocationApi reset() {
        for (Topology.Entry e : topo.all()) Net.call(e, "RESET");
        lastPath.clear();
        devices.clear();
        names.clear();
        refreshState();
        return this;
    }

    // ------------------------------------------------------------ operations

    private void printText(Reply r) { for (String s : r.text()) System.out.println(s); }

    public void register(String name, String address, String homeNet) {
        if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Device name is required.");
        if (address == null || address.trim().isEmpty()) throw new IllegalArgumentException("Device address is required.");
        Topology.Entry e = node(homeNet);
        Reply r = Net.call(e, "REGISTER", name.trim(), address.trim(), e.name);
        if (r.unreachable) throw new IllegalArgumentException("Network " + e.name + " is not running.");
        if (!r.ok) throw new IllegalArgumentException(r.data);
        System.out.println("Registered " + name.trim() + " [" + address.trim() + "] home=" + e.name);
        printText(r);
    }

    public void move(String name, String destNet) {
        Topology.Entry dest = node(destNet);
        Reply g = Net.call(topo.home(), "GET", name);
        if (g.unreachable) throw new IllegalArgumentException("The home agent is not reachable.");
        if (!g.ok) throw new IllegalArgumentException("Unknown device: " + name);
        String cur = g.fields()[0];
        Topology.Entry from = node(cur);
        if (from.name.equalsIgnoreCase(dest.name)) throw new IllegalArgumentException(name + " is already in " + dest.name);
        Reply r = Net.call(from, "MOVE", name, dest.name);
        if (r.unreachable) throw new IllegalArgumentException("Current network " + from.name + " is down, cannot move.");
        printText(r);
        if (!r.ok) throw new IllegalArgumentException(r.data);
        System.out.println(name + " moved " + from.name + " -> " + dest.name);
    }

    private void finish(Reply r, String startNet) {
        lastPath.clear();
        if (r.unreachable) {
            System.out.println("  [" + startNet + "] DOWN, cannot connect");
            System.out.println("  NOT FOUND: the network is not running");
            System.out.println("  Contacts: 1");
            lastPath.add(startNet);
            return;
        }
        printText(r);
        if (!r.ok) System.out.println("  NOT FOUND: " + r.data);
        System.out.println("  Contacts: " + r.contacts());
        lastPath.addAll(r.path());
    }

    public void lookupForwarding(String name, String startNet) {
        Topology.Entry e = node(startNet);
        System.out.println("Forwarding-pointer lookup for " + name + " starting at " + e.name);
        finish(Net.call(e, "LOOKUP", name, shortcut ? "1" : "0", "20"), e.name);
    }

    public void lookupHierarchical(String name, String fromNet) {
        Topology.Entry e = node(fromNet);
        System.out.println("Hierarchical lookup for " + name + " from " + e.name);
        finish(Net.call(e, "HLOOKUP", name, "20"), e.name);
    }

    public void lookupHome(String name) {
        System.out.println("Home-agent lookup for " + name);
        lastPath.clear();
        Reply g = Net.call(topo.home(), "GET", name);
        if (g.unreachable) {
            System.out.println("  [" + topo.home().name + "] DOWN, the home agent is not running");
            System.out.println("  NOT FOUND: no home agent");
            return;
        }
        if (!g.ok) throw new IllegalArgumentException("Unknown device: " + name);
        String cur = g.fields()[0];
        System.out.println("  [" + topo.home().name + "] home agent asked");
        System.out.println("  Home agent replies: current network is " + cur);
        Topology.Entry e = node(cur);
        lastPath.add(e.name);
        Reply h = Net.call(e, "HAS", name);
        if (h.unreachable) System.out.println("  [" + e.name + "] DOWN (the home agent record may be stale)");
        else if (h.fields()[0].equals("YES")) System.out.println("  [" + e.name + "] FOUND " + name + " (" + h.fields()[1] + ")");
        else System.out.println("  [" + e.name + "] device not there (stale record)");
        System.out.println("  Contacts: 2");
    }

    public void broadcast(String name) {
        System.out.println("Broadcast (UDP): \"who has " + name + "?\" sent to the local network");
        List<String> replies;
        try {
            replies = Udp.ask("WHO|" + name, Udp.broadcastAddresses(), 1200, false);
        } catch (IOException ex) {
            System.out.println("  Broadcast is not available here (" + ex.getMessage() + ").");
            System.out.println("  Using one direct UDP datagram per node instead.");
            try { replies = Udp.ask("WHO|" + name, Udp.directAddresses(topo), 1200, false); }
            catch (IOException e2) { System.out.println("  UDP failed: " + e2.getMessage()); return; }
        }
        report(replies, name);
    }

    public void multicast(String name, String group) {
        Topology.Entry g = topo.get(group);
        if (g == null || !g.isRegion()) throw new IllegalArgumentException("Unknown group: " + group);
        if (g.group == null) throw new IllegalArgumentException("Group " + g.name + " has no multicast address in the topology.");
        System.out.println("Multicast (UDP) to group " + g.name + " (" + g.group + "): \"who has " + name + "?\"");
        List<String> replies;
        try {
            List<InetSocketAddress> t = new ArrayList<InetSocketAddress>();
            t.add(new InetSocketAddress(InetAddress.getByName(g.group), Udp.MCAST_PORT));
            replies = Udp.ask("WHO|" + name, t, 1200, true);
        } catch (IOException ex) {
            System.out.println("  Multicast failed: " + ex.getMessage());
            return;
        }
        report(replies, name);
    }

    private void report(List<String> replies, String name) {
        lastPath.clear();
        final List<String> order = networkNames();
        Collections.sort(replies, new Comparator<String>() {
            public int compare(String a, String b) { return idx(a) - idx(b); }
            private int idx(String s) { String[] f = s.split("\\|", -1); return f.length > 1 ? order.indexOf(f[1]) : 999; }
        });
        String foundAt = null;
        int n = 0;
        for (String s : replies) {
            String[] f = s.split("\\|", -1);
            if (f.length < 4 || !f[0].equals("HAVE")) continue;
            n++;
            lastPath.add(f[1]);
            boolean yes = f[2].equals("YES");
            System.out.println("  [" + f[1] + "] " + (yes ? "YES, I have it (" + f[3] + ")" : "no"));
            if (yes) foundAt = f[1];
        }
        if (n == 0) System.out.println("  No replies. Are the nodes running? A firewall may block UDP.");
        System.out.println(foundAt != null ? "  FOUND at " + foundAt : "  NOT FOUND");
        System.out.println("  Contacts: " + n);
    }
}
