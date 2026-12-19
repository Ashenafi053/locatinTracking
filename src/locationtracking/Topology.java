package locationtracking;

import java.io.*;
import java.nio.charset.Charset;
import java.util.*;

/**
 * The map of all processes. Loaded from topology.txt (created with defaults when missing).
 * Line format:  type  name  parent  host  port  [multicast-group]
 * type = home | region | node.  parent = '-' for none.
 * To run on several computers, replace "localhost" by the real IP addresses, and give every
 * computer the same file.
 */
public class Topology {

    public static class Entry {
        public final String type, name, parent, host, group;
        public final int port;
        Entry(String type, String name, String parent, String host, int port, String group) {
            this.type = type; this.name = name; this.parent = parent;
            this.host = host; this.port = port; this.group = group;
        }
        public boolean isNode() { return "node".equals(type); }
        public boolean isRegion() { return "region".equals(type); }
        public boolean isHome() { return "home".equals(type); }
        @Override public String toString() { return name + " (" + type + ") " + host + ":" + port; }
    }

    public static final String DEFAULT_TEXT =
            "# type   name         parent   host       port  [multicast group]\n"
          + "home     HomeAgent    -        localhost  5000\n"
          + "region   World        -        localhost  5100  230.0.0.3\n"
          + "region   Africa       World    localhost  5101  230.0.0.1\n"
          + "region   Europe       World    localhost  5102  230.0.0.2\n"
          + "node     Ambo-Net     Africa   localhost  5001\n"
          + "node     Addis-Net    Africa   localhost  5002\n"
          + "node     Nairobi-Net  Africa   localhost  5003\n"
          + "node     Berlin-Net   Europe   localhost  5004\n"
          + "node     London-Net   Europe   localhost  5005\n";

    private final Map<String, Entry> byName = new LinkedHashMap<String, Entry>();
    public final String path;

    private Topology(String path) { this.path = path; }

    public static Topology loadOrCreate(String path) {
        File f = new File(path);
        try {
            if (!f.exists()) {
                // write a temporary file, then rename it, so a reader never sees half a file
                File tmp = new File(path + "." + System.nanoTime() + ".tmp");
                Writer w = new OutputStreamWriter(new FileOutputStream(tmp), Charset.forName("UTF-8"));
                w.write(DEFAULT_TEXT);
                w.close();
                try {
                    java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException moved) {
                    tmp.delete();                  // somebody else created it first: fine
                }
            }
            return load(path);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + path + ": " + e.getMessage());
        }
    }

    public static Topology load(String path) throws IOException {
        Topology t = new Topology(path);
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(path), Charset.forName("UTF-8")));
        String line;
        int n = 0;
        while ((line = r.readLine()) != null) {
            n++;
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] p = line.split("\\s+");
            if (p.length < 5) { r.close(); throw new IOException("line " + n + ": expected type name parent host port"); }
            String type = p[0].toLowerCase();
            if (!type.equals("home") && !type.equals("region") && !type.equals("node")) {
                r.close();
                throw new IOException("line " + n + ": unknown type " + p[0]);
            }
            String parent = p[2].equals("-") ? null : p[2];
            int port;
            try { port = Integer.parseInt(p[4]); } catch (NumberFormatException e) { r.close(); throw new IOException("line " + n + ": bad port"); }
            t.byName.put(p[1].toLowerCase(), new Entry(type, p[1], parent, p[3], port, p.length > 5 ? p[5] : null));
        }
        r.close();
        return t;
    }

    public Entry get(String name) { return name == null ? null : byName.get(name.toLowerCase()); }
    public Collection<Entry> all() { return byName.values(); }

    public Entry home() {
        for (Entry e : byName.values()) if (e.isHome()) return e;
        throw new IllegalStateException("topology has no 'home' entry");
    }

    public Entry root() {
        for (Entry e : byName.values()) if (e.isRegion() && e.parent == null) return e;
        throw new IllegalStateException("topology has no root region");
    }

    public List<Entry> nodes() { return ofType("node"); }
    public List<Entry> regions() { return ofType("region"); }

    private List<Entry> ofType(String type) {
        List<Entry> l = new ArrayList<Entry>();
        for (Entry e : byName.values()) if (e.type.equals(type)) l.add(e);
        return l;
    }

    public List<Entry> children(String name) {
        List<Entry> l = new ArrayList<Entry>();
        for (Entry e : byName.values()) if (e.parent != null && e.parent.equalsIgnoreCase(name)) l.add(e);
        return l;
    }

    /** Names of all ancestor regions, nearest first. */
    public List<String> ancestors(String name) {
        List<String> l = new ArrayList<String>();
        Entry e = get(name);
        while (e != null && e.parent != null) { l.add(e.parent); e = get(e.parent); }
        return l;
    }
}
