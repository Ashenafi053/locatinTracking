package locationtracking;

import java.util.*;

/**
 * Response of one TCP request.
 * Wire format:   OK|data  (or ERR|data)  then body lines, then a line "END".
 * Body lines that start with "@" name a node that was contacted (used for contact
 * counts and for highlighting the lookup path). All other body lines are trace text.
 */
public class Reply {
    public boolean ok;
    public boolean unreachable;               // could not connect at all
    public String data = "";
    public final List<String> body = new ArrayList<String>();

    public static Reply success(String data) { Reply r = new Reply(); r.ok = true; r.data = data; return r; }
    public static Reply fail(String msg) { Reply r = new Reply(); r.ok = false; r.data = msg; return r; }
    public static Reply down(String msg) { Reply r = fail(msg); r.unreachable = true; return r; }

    public Reply line(String s) { body.add(s); return this; }
    public Reply addAll(Reply other) { body.addAll(other.body); return this; }
    public String[] fields() { return data.split("\\|", -1); }

    public List<String> path() {
        List<String> p = new ArrayList<String>();
        for (String b : body) if (b.startsWith("@")) p.add(b.substring(1));
        return p;
    }

    public int contacts() { return path().size(); }

    public List<String> text() {
        List<String> t = new ArrayList<String>();
        for (String b : body) if (!b.startsWith("@")) t.add(b);
        return t;
    }

    public String serialize() {
        StringBuilder sb = new StringBuilder();
        sb.append(ok ? "OK|" : "ERR|").append(data).append('\n');
        for (String b : body) sb.append(b).append('\n');
        sb.append("END\n");
        return sb.toString();
    }
}
