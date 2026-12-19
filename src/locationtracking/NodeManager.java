package locationtracking;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.*;
import java.util.List;

/**
 * Control window for the distributed system: starts and stops every process (each one is its own
 * Java process with its own log file in logs/). Stopping a node is how you demonstrate a failure.
 */
public class NodeManager {
    private final Topology topo;
    private final Map<String, Process> procs = new HashMap<String, Process>();
    private final Map<String, JLabel> status = new LinkedHashMap<String, JLabel>();

    public static void main(String[] args) {
        final String path = args.length > 0 ? args[0] : "topology.txt";
        SwingUtilities.invokeLater(new Runnable() {
            public void run() { new NodeManager(Topology.loadOrCreate(path)).show(); }
        });
    }

    public NodeManager(Topology topo) { this.topo = topo; }

    private void show() {
        final JFrame f = new JFrame("Node manager");
        f.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(GuiMain.APP_BG);
        root.setBorder(new EmptyBorder(16, 16, 16, 16));

        JLabel title = new JLabel("Distributed processes");
        title.setFont(GuiMain.font(Font.BOLD, 20f));
        title.setForeground(GuiMain.TEXT);
        JLabel sub = new JLabel("Each row is a separate Java process. Stop one to test failure, start it again to test recovery.");
        sub.setFont(GuiMain.font(Font.PLAIN, 12.5f));
        sub.setForeground(GuiMain.MUTED);
        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.add(title);
        head.add(sub);

        JPanel rows = new JPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        for (Topology.Entry e : topo.all()) {
            rows.add(row(e));
            rows.add(Box.createVerticalStrut(6));
        }

        GuiMain.RoundButton all = new GuiMain.RoundButton("Start all", true);
        all.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { for (Topology.Entry t : topo.all()) start(t); }
        });
        GuiMain.RoundButton stopAll = new GuiMain.RoundButton("Stop all", false);
        stopAll.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { stopAll(); }
        });
        GuiMain.RoundButton clear = new GuiMain.RoundButton("Delete saved data", false);
        clear.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { clearData(f); }
        });
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        bottom.setOpaque(false);
        bottom.add(all);
        bottom.add(stopAll);
        bottom.add(clear);

        root.add(head, BorderLayout.NORTH);
        root.add(rows, BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);
        f.setContentPane(root);
        f.addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent e) { stopAll(); f.dispose(); System.exit(0); }
        });
        f.pack();
        f.setMinimumSize(new Dimension(560, f.getHeight()));
        f.setLocationRelativeTo(null);
        f.setVisible(true);

        Thread poll = new Thread(new Runnable() {
            public void run() {
                while (true) {
                    for (final Topology.Entry e : topo.all()) {
                        final boolean up = Net.call(e, "PING").ok;
                        SwingUtilities.invokeLater(new Runnable() {
                            public void run() {
                                JLabel l = status.get(e.name);
                                l.setText(up ? "running" : "stopped");
                                l.setForeground(up ? GuiMain.TEAL_T : GuiMain.MUTED);
                            }
                        });
                    }
                    try { Thread.sleep(1200); } catch (InterruptedException ex) { return; }
                }
            }
        });
        poll.setDaemon(true);
        poll.start();
    }

    private JComponent row(final Topology.Entry e) {
        GuiMain.RoundPanel p = new GuiMain.RoundPanel(14, GuiMain.CARD, GuiMain.LINE);
        p.setLayout(new BorderLayout(12, 0));
        p.setBorder(new EmptyBorder(8, 14, 8, 10));

        JLabel name = new JLabel(e.name);
        name.setFont(GuiMain.font(Font.BOLD, 14f));
        name.setForeground(GuiMain.TEXT);
        JLabel info = new JLabel(e.type + "  " + e.host + ":" + e.port);
        info.setFont(GuiMain.font(Font.PLAIN, 12f));
        info.setForeground(GuiMain.MUTED);
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.add(name);
        left.add(info);

        JLabel st = new JLabel("checking");
        st.setFont(GuiMain.font(Font.BOLD, 12.5f));
        st.setForeground(GuiMain.MUTED);
        st.setPreferredSize(new Dimension(80, 20));
        status.put(e.name, st);

        GuiMain.RoundButton b1 = new GuiMain.RoundButton("Start", true);
        b1.addActionListener(new ActionListener() { public void actionPerformed(ActionEvent a) { start(e); } });
        GuiMain.RoundButton b2 = new GuiMain.RoundButton("Stop", false);
        b2.addActionListener(new ActionListener() { public void actionPerformed(ActionEvent a) { stop(e); } });
        GuiMain.RoundButton b3 = new GuiMain.RoundButton("Log", false);
        b3.addActionListener(new ActionListener() { public void actionPerformed(ActionEvent a) { showLog(e); } });
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        right.add(st);
        right.add(b1);
        right.add(b2);
        right.add(b3);

        p.add(left, BorderLayout.WEST);
        p.add(right, BorderLayout.EAST);
        return p;
    }

    private synchronized void start(Topology.Entry e) {
        Process old = procs.get(e.name);
        if (old != null && isAlive(old)) return;
        if (Net.call(e, "PING").ok) return;                       // already running somewhere
        try {
            new File("logs").mkdirs();
            String java = System.getProperty("java.home") + File.separator + "bin" + File.separator
                    + (System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java");
            ProcessBuilder pb = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
                    "locationtracking.NodeMain", e.name, topo.path);
            pb.redirectErrorStream(true);
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File("logs", e.name + ".log")));
            procs.put(e.name, pb.start());
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(null, "Cannot start " + e.name + ": " + ex.getMessage());
        }
    }

    private static boolean isAlive(Process p) {
        try { p.exitValue(); return false; } catch (IllegalThreadStateException e) { return true; }
    }

    private synchronized void stop(Topology.Entry e) {
        Process p = procs.remove(e.name);
        if (p != null) p.destroy();
    }

    private synchronized void stopAll() {
        for (Process p : procs.values()) p.destroy();
        procs.clear();
    }

    private void clearData(JFrame f) {
        for (Topology.Entry e : topo.all()) {
            if (Net.call(e, "PING").ok) {
                JOptionPane.showMessageDialog(f, "Stop all processes first.");
                return;
            }
        }
        File[] files = new File("data").listFiles();
        if (files != null) for (File x : files) x.delete();
        JOptionPane.showMessageDialog(f, "Saved data deleted.");
    }

    private void showLog(Topology.Entry e) {
        String text;
        try {
            File lf = new File("logs", e.name + ".log");
            List<String> lines = lf.exists() ? Files.readAllLines(lf.toPath(), Charset.defaultCharset())
                                             : Collections.singletonList("(no log yet)");
            StringBuilder sb = new StringBuilder();
            for (int i = Math.max(0, lines.size() - 200); i < lines.size(); i++) sb.append(lines.get(i)).append('\n');
            text = sb.toString();
        } catch (IOException ex) { text = "cannot read log: " + ex.getMessage(); }
        JTextArea a = new JTextArea(text, 22, 80);
        a.setEditable(false);
        a.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        a.setCaretPosition(a.getDocument().getLength());
        JOptionPane.showMessageDialog(null, new JScrollPane(a), "Log of " + e.name, JOptionPane.PLAIN_MESSAGE);
    }
}
