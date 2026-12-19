package locationtracking;

import java.io.*;
import java.net.*;

/** Tiny TCP client: sends one line, reads one Reply. Never throws. */
public class Net {
    public static final int CONNECT_MS = 800, READ_MS = 6000;

    public static Reply call(Topology.Entry e, String... fields) {
        return call(e.host, e.port, fields);
    }

    public static Reply call(String host, int port, String... fields) {
        StringBuilder req = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) req.append('|');
            req.append(fields[i]);
        }
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), CONNECT_MS);
            s.setSoTimeout(READ_MS);
            PrintWriter out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), "UTF-8"), true);
            out.println(req);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            String first = in.readLine();
            if (first == null) return Reply.down("connection closed by " + host + ":" + port);
            int i = first.indexOf('|');
            Reply r = new Reply();
            r.ok = first.startsWith("OK");
            r.data = i < 0 ? "" : first.substring(i + 1);
            String line;
            while ((line = in.readLine()) != null && !line.equals("END")) r.body.add(line);
            return r;
        } catch (IOException ex) {
            return Reply.down("cannot reach " + host + ":" + port);
        } finally {
            try { s.close(); } catch (IOException ignored) { }
        }
    }
}
