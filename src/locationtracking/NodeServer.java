package locationtracking;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One network (Ambo-Net, Addis-Net, ...). Holds the devices attached to it and the
 * forwarding pointers of devices that left. Runs as its own process.
 */
public class NodeServer extends BaseServer {
    private final Map<String, String[]> devices = new ConcurrentHashMap<String, String[]>();   // key -> {name, address, home}
    private final Map<String, String> forwarding = new ConcurrentHashMap<String, String>();    // key -> next network

    public NodeServer(Topology t, Topology.Entry me) { super(t, me); }

    /** Address of a device attached here now, or null. */
    public String addressOf(String name) {
        String[] r = devices.get(key(name));
        return r == null ? null : r[1];
    }

    @Override protected Reply handle(String[] f) {
        String cmd = f[0].toUpperCase();
        if (cmd.equals("PING")) return Reply.success("PONG");
        if (cmd.equals("STATE")) return state();
        if (cmd.equals("RESET")) { devices.clear(); forwarding.clear(); saveState(); return Reply.success("reset"); }
        if (cmd.equals("REGISTER") && f.length >= 4) return register(f[1].trim(), f[2].trim(), f[3].trim());
        if (cmd.equals("ARRIVE") && f.length >= 5) return arrive(f[1], f[2], f[3], f[4]);
        if (cmd.equals("LEAVE") && f.length >= 2) return leave(f[1]);
        if (cmd.equals("MOVE") && f.length >= 3) return move(f[1], f[2]);
        if (cmd.equals("LOOKUP") && f.length >= 4) return lookup(f[1], f[2].equals("1"), parseTtl(f[3]));
        if (cmd.equals("HLOOKUP") && f.length >= 3) return hlookup(f[1], parseTtl(f[2]));
        if (cmd.equals("HDOWN") && f.length >= 3) return hdown(f[1]);
        if (cmd.equals("HAS") && f.length >= 2) {
            String a = addressOf(f[1]);
            return Reply.success(a != null ? "YES|" + a : "NO|");
        }
        return Reply.fail("unknown command: " + f[0]);
    }

    private static int parseTtl(String s) { try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; } }

    private Reply state() {
        Reply r = Reply.success("STATE");
        for (String[] d : devices.values()) r.line("D|" + d[0] + "|" + d[1] + "|" + d[2]);
        for (Map.Entry<String, String> e : forwarding.entrySet()) r.line("F|" + e.getKey() + "|" + e.getValue());
        return r;
    }

    // ------------------------------------------------------------ registration and movement

    private Reply register(String name, String addr, String home) {
        if (name.isEmpty() || addr.isEmpty()) return Reply.fail("name and address are required");
        if (name.contains("|") || addr.contains("|")) return Reply.fail("the character | is not allowed");
        Reply h = Net.call(topo.home(), "REG", name, addr, home, me.name);
        if (h.unreachable) return Reply.fail("home agent is not reachable, registration cancelled");
        if (!h.ok) return Reply.fail(h.data);
        devices.put(key(name), new String[]{name, addr, home});
        forwarding.remove(key(name));
        saveState();
        Reply out = Reply.success("registered").line("  [" + me.name + "] device record created");
        out.addAll(h);
        addParent(out, parentCall("PSET", key(name), me.name));
        return out;
    }

    /** Another network hands a device over to this one. */
    private Reply arrive(String name, String addr, String home, String from) {
        devices.put(key(name), new String[]{name, addr, home});
        forwarding.remove(key(name));
        saveState();
        Reply out = Reply.success("arrived").line("  [" + me.name + "] accepted " + name + " from " + from);
        addParent(out, parentCall("PSET", key(name), me.name));
        return out;
    }

    private Reply leave(String name) {
        devices.remove(key(name));
        saveState();
        Reply out = Reply.success("left");
        addParent(out, parentCall("PDEL", key(name), me.name));
        return out;
    }

    private Reply move(String name, String dest) {
        String k = key(name);
        String[] rec = devices.get(k);
        if (rec == null) return Reply.fail(name + " is not attached to " + me.name);
        Topology.Entry de = topo.get(dest);
        if (de == null || !de.isNode()) return Reply.fail("unknown network: " + dest);
        if (de.name.equalsIgnoreCase(me.name)) return Reply.fail(name + " is already in " + me.name);

        Reply a = Net.call(de, "ARRIVE", rec[0], rec[1], rec[2], me.name);
        if (a.unreachable) return Reply.fail("destination network " + de.name + " is down, move cancelled");
        if (!a.ok) return Reply.fail(a.data);

        Reply h = Net.call(topo.home(), "SET", rec[0], de.name);
        if (!h.ok) {                                         // roll back: nothing may be left half-moved
            Net.call(de, "LEAVE", rec[0]);
            parentCall("PSET", k, me.name);
            Reply out = Reply.fail((h.unreachable ? "home agent is not reachable" : h.data) + "; move rolled back");
            out.line("  rollback: " + de.name + " released the device again");
            return out;
        }
        devices.remove(k);
        forwarding.put(k, de.name);
        saveState();
        Reply out = Reply.success("moved|" + de.name).line("  [" + me.name + "] forwarding pointer -> " + de.name);
        out.addAll(a);
        out.addAll(h);
        addParent(out, parentCall("PDEL", k, me.name));
        return out;
    }

    // ------------------------------------------------------------ lookups

    /** Forwarding-pointer lookup: follows the chain node by node. */
    private Reply lookup(String name, boolean shortcut, int ttl) {
        String k = key(name);
        String[] rec = devices.get(k);
        Reply mine = Reply.success("").line("@" + me.name);
        if (rec != null) {
            mine.data = me.name + "|" + rec[1];
            mine.line("  [" + me.name + "] FOUND " + rec[0] + " (" + rec[1] + ")");
            return mine;
        }
        String next = forwarding.get(k);
        if (next == null || ttl <= 0) {
            mine.ok = false;
            mine.data = "no record and no pointer";
            mine.line("  [" + me.name + "] no record and no pointer");
            return mine;
        }
        mine.line("  [" + me.name + "] not here, forwarding pointer -> " + next);
        Reply r = Net.call(topo.get(next), "LOOKUP", name, shortcut ? "1" : "0", String.valueOf(ttl - 1));
        if (r.unreachable) {
            mine.line("@" + next).line("  [" + next + "] DOWN, cannot connect");
        }
        relay(mine, r, "next network " + next + " is down");
        if (r.ok && shortcut) {
            String fin = r.fields()[0];
            if (!fin.equalsIgnoreCase(next) && !fin.equalsIgnoreCase(me.name)) {
                forwarding.put(k, fin);
                saveState();
                mine.line("  [" + me.name + "] shortcut: pointer now -> " + fin);
            }
        }
        return mine;
    }

    /** Hierarchical lookup: ask the parent region, which climbs and descends. */
    private Reply hlookup(String name, int ttl) {
        String[] rec = devices.get(key(name));
        Reply mine = Reply.success("").line("@" + me.name);
        if (rec != null) {
            mine.data = me.name + "|" + rec[1];
            mine.line("  [" + me.name + "] FOUND " + rec[0] + " (" + rec[1] + ")");
            return mine;
        }
        mine.line("  [" + me.name + "] asked, not here");
        if (parentEntry() == null) { mine.ok = false; mine.data = "no parent region"; return mine; }
        return relay(mine, Net.call(parentEntry(), "HUP", name, me.name, String.valueOf(ttl - 1)),
                "region " + me.parent + " is down");
    }

    private Reply hdown(String name) {
        String[] rec = devices.get(key(name));
        Reply mine = Reply.success("").line("@" + me.name);
        if (rec == null) {
            mine.ok = false;
            mine.data = "pointer was stale, device not at " + me.name;
            mine.line("  [" + me.name + "] device not here (stale pointer)");
            return mine;
        }
        mine.data = me.name + "|" + rec[1];
        mine.line("  down [" + me.name + "] pointer found");
        mine.line("  FOUND " + rec[0] + " at " + me.name + " (" + rec[1] + ")");
        return mine;
    }

    // ------------------------------------------------------------ persistence

    @Override protected List<String> dump() {
        List<String> l = new ArrayList<String>();
        for (String[] d : devices.values()) l.add("D|" + d[0] + "|" + d[1] + "|" + d[2]);
        for (Map.Entry<String, String> e : forwarding.entrySet()) l.add("F|" + e.getKey() + "|" + e.getValue());
        return l;
    }

    @Override protected void restore(List<String> lines) {
        for (String s : lines) {
            String[] p = s.split("\\|", -1);
            if (p.length >= 4 && p[0].equals("D")) devices.put(key(p[1]), new String[]{p[1], p[2], p[3]});
            else if (p.length >= 3 && p[0].equals("F")) forwarding.put(p[1], p[2]);
        }
    }
}
