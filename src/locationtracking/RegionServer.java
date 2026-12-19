package locationtracking;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** A directory node of the hierarchical location service (World, Africa, Europe, ...). */
public class RegionServer extends BaseServer {
    private final Map<String, String> ptr = new ConcurrentHashMap<String, String>();   // device key -> child name

    public RegionServer(Topology t, Topology.Entry me) { super(t, me); }

    @Override protected Reply handle(String[] f) {
        String cmd = f[0].toUpperCase();
        if (cmd.equals("PING")) return Reply.success("PONG");
        if (cmd.equals("RESET")) { ptr.clear(); saveState(); return Reply.success("reset"); }
        if (cmd.equals("STATE")) {
            Reply r = Reply.success("STATE");
            for (Map.Entry<String, String> e : ptr.entrySet()) r.line("P|" + e.getKey() + "|" + e.getValue());
            return r;
        }
        if (cmd.equals("PSET") && f.length >= 3) return pset(f[1], f[2]);
        if (cmd.equals("PDEL") && f.length >= 3) return pdel(f[1], f[2]);
        if (cmd.equals("HUP") && f.length >= 4) return hup(f[1], f[2], parseTtl(f[3]));
        if (cmd.equals("HDOWN") && f.length >= 3) return hdown(f[1], parseTtl(f[2]));
        return Reply.fail("unknown command: " + f[0]);
    }

    private static int parseTtl(String s) { try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; } }

    private Reply pset(String k, String child) {
        ptr.put(k, child);
        saveState();
        Reply out = Reply.success("set").line("  [" + me.name + "] pointer: " + k + " -> " + child);
        addParent(out, parentCall("PSET", k, me.name));
        return out;
    }

    private Reply pdel(String k, String child) {
        if (child.equals(ptr.get(k))) {
            ptr.remove(k);
            saveState();
            Reply out = Reply.success("removed").line("  [" + me.name + "] pointer for " + k + " removed");
            addParent(out, parentCall("PDEL", k, me.name));
            return out;
        }
        return Reply.success("kept").line("  [" + me.name + "] pointer already points to the newer location, kept");
    }

    /** Request coming up from a child. */
    private Reply hup(String name, String fromChild, int ttl) {
        String k = key(name);
        Reply mine = Reply.success("").line("@" + me.name);
        String child = ptr.get(k);
        if (child != null && !child.equalsIgnoreCase(fromChild)) {
            mine.line("  [" + me.name + "] pointer found -> " + child + ", going down");
            return relay(mine, Net.call(topo.get(child), "HDOWN", name, String.valueOf(ttl - 1)),
                    "region or network " + child + " is down");
        }
        if (parentEntry() != null && ttl > 0) {
            mine.line("  up   [" + me.name + "] no pointer yet");
            return relay(mine, Net.call(parentEntry(), "HUP", name, me.name, String.valueOf(ttl - 1)),
                    "region " + me.parent + " is down");
        }
        mine.line("  [" + me.name + "] no pointer, reached the root");
        mine.ok = false;
        mine.data = "reached the root without a pointer";
        return mine;
    }

    /** Request going down towards the device. */
    private Reply hdown(String name, int ttl) {
        Reply mine = Reply.success("").line("@" + me.name);
        String child = ptr.get(key(name));
        if (child == null || ttl <= 0) {
            mine.line("  [" + me.name + "] pointer missing (stale)");
            mine.ok = false;
            mine.data = "pointer missing at " + me.name;
            return mine;
        }
        mine.line("  down [" + me.name + "] -> " + child);
        return relay(mine, Net.call(topo.get(child), "HDOWN", name, String.valueOf(ttl - 1)),
                "region or network " + child + " is down");
    }

    @Override protected List<String> dump() {
        List<String> l = new ArrayList<String>();
        for (Map.Entry<String, String> e : ptr.entrySet()) l.add("P|" + e.getKey() + "|" + e.getValue());
        return l;
    }

    @Override protected void restore(List<String> lines) {
        for (String s : lines) {
            String[] p = s.split("\\|", -1);
            if (p.length >= 3 && p[0].equals("P")) ptr.put(p[1], p[2]);
        }
    }
}
