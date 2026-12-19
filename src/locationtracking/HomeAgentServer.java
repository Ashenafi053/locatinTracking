package locationtracking;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** The home agent directory: the latest known location of every registered device. */
public class HomeAgentServer extends BaseServer {
    // key -> {name, address, homeNetwork, currentNetwork}
    private final Map<String, String[]> rec = new ConcurrentHashMap<String, String[]>();

    public HomeAgentServer(Topology t, Topology.Entry me) { super(t, me); }

    @Override protected Reply handle(String[] f) {
        String cmd = f[0].toUpperCase();
        if (cmd.equals("PING")) return Reply.success("PONG");
        if (cmd.equals("RESET")) { rec.clear(); saveState(); return Reply.success("reset"); }
        if (cmd.equals("STATE")) {
            Reply r = Reply.success("STATE");
            for (String[] d : rec.values()) r.line("H|" + d[0] + "|" + d[1] + "|" + d[2] + "|" + d[3]);
            return r;
        }
        if (cmd.equals("REG") && f.length >= 5) {
            String name = f[1].trim(), addr = f[2].trim();
            if (name.isEmpty() || addr.isEmpty()) return Reply.fail("name and address are required");
            if (rec.containsKey(key(name))) return Reply.fail("name already registered: " + name);
            for (String[] d : rec.values())
                if (d[1].equalsIgnoreCase(addr)) return Reply.fail("address already used by " + d[0]);
            rec.put(key(name), new String[]{name, addr, f[3].trim(), f[4].trim()});
            saveState();
            return Reply.success("registered").line("  [" + me.name + "] recorded " + name + " -> " + f[4].trim());
        }
        if (cmd.equals("SET") && f.length >= 3) {
            String[] d = rec.get(key(f[1]));
            if (d == null) return Reply.fail("unknown device: " + f[1]);
            d[3] = f[2].trim();
            saveState();
            return Reply.success("updated").line("  [" + me.name + "] " + d[0] + " is now in " + d[3]);
        }
        if (cmd.equals("GET") && f.length >= 2) {
            String[] d = rec.get(key(f[1]));
            if (d == null) return Reply.fail("unknown device: " + f[1]);
            return Reply.success(d[3] + "|" + d[1] + "|" + d[2]);
        }
        return Reply.fail("unknown command: " + f[0]);
    }

    @Override protected List<String> dump() {
        List<String> l = new ArrayList<String>();
        for (String[] d : rec.values()) l.add("H|" + d[0] + "|" + d[1] + "|" + d[2] + "|" + d[3]);
        return l;
    }

    @Override protected void restore(List<String> lines) {
        for (String s : lines) {
            String[] p = s.split("\\|", -1);
            if (p.length >= 5 && p[0].equals("H")) rec.put(key(p[1]), new String[]{p[1], p[2], p[3], p[4]});
        }
    }
}
