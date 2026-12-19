package locationtracking;

import java.io.*;
import java.net.*;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/**
 * A TCP server that answers one request per connection.
 * Subclasses implement handle(), and dump()/restore() to persist their state in data/NAME.state
 * so that a restarted process recovers what it knew.
 */
public abstract class BaseServer {
    protected final Topology topo;
    protected final Topology.Entry me;
    private ServerSocket server;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss.SSS");

    protected BaseServer(Topology topo, Topology.Entry me) { this.topo = topo; this.me = me; }

    protected abstract Reply handle(String[] f);
    protected abstract List<String> dump();
    protected abstract void restore(List<String> lines);

    protected static String key(String s) { return s.trim().toLowerCase(); }

    public void start() throws IOException {
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(me.port));
        loadState();
        log("started as " + me.type + " on TCP port " + me.port);
        Thread t = new Thread(new Runnable() {
            public void run() {
                while (!server.isClosed()) {
                    try {
                        final Socket s = server.accept();
                        pool.execute(new Runnable() { public void run() { serve(s); } });
                    } catch (IOException e) { break; }
                }
            }
        }, "accept-" + me.name);
        t.start();
    }

    private void serve(Socket s) {
        try {
            s.setSoTimeout(10000);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            String line = in.readLine();
            if (line == null) return;
            String[] f = line.split("\\|", -1);
            boolean quiet = f[0].equalsIgnoreCase("STATE") || f[0].equalsIgnoreCase("PING");
            if (!quiet) log("<- " + line);
            Reply r;
            try { r = handle(f); } catch (Exception e) { r = Reply.fail("internal error: " + e); }
            if (!quiet) log("-> " + (r.ok ? "OK " : "ERR ") + r.data);
            Writer w = new OutputStreamWriter(s.getOutputStream(), "UTF-8");
            w.write(r.serialize());
            w.flush();
        } catch (IOException ignored) {
        } finally {
            try { s.close(); } catch (IOException ignored) { }
        }
    }

    protected Topology.Entry parentEntry() { return topo.get(me.parent); }

    /** Calls the parent region, if there is one. Returns null when there is none. */
    protected Reply parentCall(String... fields) {
        Topology.Entry p = parentEntry();
        return p == null ? null : Net.call(p, fields);
    }

    /** Adds the result of a parent call to a reply as trace text. */
    protected void addParent(Reply out, Reply p) {
        if (p == null) return;
        if (p.unreachable) out.line("  warning: region " + me.parent + " is not reachable, hierarchy not updated");
        else out.addAll(p);
    }

    /** Builds the reply of a relayed request: own lines first, then the child's, with the child's status. */
    protected Reply relay(Reply mine, Reply child, String downMessage) {
        if (child.unreachable) { mine.ok = false; mine.data = downMessage; return mine; }
        mine.ok = child.ok;
        mine.data = child.data;
        mine.addAll(child);
        return mine;
    }

    public synchronized void saveState() {
        try {
            File f = new File("data", me.name + ".state");
            f.getParentFile().mkdirs();
            Files.write(f.toPath(), dump(), Charset.forName("UTF-8"));
        } catch (IOException e) { log("warning: cannot save state: " + e); }
    }

    private void loadState() {
        File f = new File("data", me.name + ".state");
        if (!f.exists()) return;
        try {
            restore(Files.readAllLines(f.toPath(), Charset.forName("UTF-8")));
            log("restored saved state from " + f.getPath());
        } catch (IOException e) { log("warning: cannot read saved state: " + e); }
    }

    public void log(String s) {
        System.out.println(fmt.format(new Date()) + " [" + me.name + "] " + s);
        System.out.flush();
    }
}
