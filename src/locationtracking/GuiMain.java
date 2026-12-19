package locationtracking;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.ComboPopup;
import javax.swing.text.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.io.*;
import java.util.*;
import java.util.List;

/**
 * Modern Swing GUI for the Distributed Location Tracking System.
 * Left: controls. Centre: network map. Bottom: colour-coded trace log.
 * Run this class (Shift+F6) for the graphical version.
 */
public class GuiMain {

    // ------------------------------------------------------------------ theme
    static final Color APP_BG = new Color(244, 245, 250);
    static final Color CARD = Color.WHITE;
    static final Color LINE = new Color(226, 229, 237);
    static final Color TEXT = new Color(31, 41, 55);
    static final Color MUTED = new Color(107, 114, 128);
    static final Color ACCENT = new Color(79, 70, 229);
    static final Color ACCENT_H = new Color(99, 91, 240);
    static final Color ACCENT_D = new Color(60, 52, 190);
    static final Color ACCENT_L = new Color(238, 237, 254);
    static final Color AMBER = new Color(245, 158, 11);
    static final Color AMBER_T = new Color(146, 64, 14);
    static final Color TEAL = new Color(16, 185, 129);
    static final Color TEAL_L = new Color(220, 252, 238);
    static final Color TEAL_T = new Color(6, 95, 70);
    static final Color CORAL = new Color(194, 65, 12);
    static final Color DARK = new Color(17, 24, 39);

    static Font font(int style, float size) {
        return new Font("Segoe UI", style, 12).deriveFont(size);
    }

    private static final String FWD = "Forwarding pointers";
    private static final String HOME = "Home agent";
    private static final String HIER = "Hierarchical";
    private static final String BCAST = "Broadcast";
    private static final String MCAST = "Multicast (group)";

    // ------------------------------------------------------------------ state
    private LocationApi sys = new LocationSystem();
    private JFrame frame;
    private JTextPane log;
    private MapPanel map;
    private JTextField nameF, addrF;
    private JComboBox<String> homeC, devMoveC, destC, devFindC, methodC, fromC;
    private JLabel fromLabel, statLabel;
    private JCheckBox shortcutBox;

    public static void main(String[] args) {
        final String mode = args.length > 0 ? args[0] : null;
        SwingUtilities.invokeLater(new Runnable() {
            public void run() { new GuiMain().show(mode); }
        });
    }

    /** Network mode talks to the node processes; local mode is the one-program simulation. */
    private void chooseMode(String arg) {
        String m = arg;
        if (m == null) {
            Object[] opts = {"Network mode", "Local simulation"};
            int c = JOptionPane.showOptionDialog(null,
                    "Network mode talks to the node processes over TCP and UDP.\nStart them first with NodeManager.\n\nLocal simulation runs everything inside this window.",
                    "Location tracking", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
            if (c == JOptionPane.CLOSED_OPTION) System.exit(0);
            m = c == 1 ? "local" : "network";
        }
        if ("network".equalsIgnoreCase(m)) sys = new RemoteSystem(Topology.loadOrCreate("topology.txt"));
    }

    // ------------------------------------------------------------------ window

    private void show(String mode) {
        chooseMode(mode);
        frame = new JFrame("Distributed Location Tracking System");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setContentPane(buildRoot());
        System.setOut(new PrintStream(new AreaStream(new java.util.function.Consumer<String>() {
            public void accept(String s) { appendLog(s); }
        }), true));
        refresh();
        Dimension sc = Toolkit.getDefaultToolkit().getScreenSize();
        frame.setSize(Math.min(1200, sc.width - 40), Math.min(900, sc.height - 70));
        frame.setMinimumSize(new Dimension(900, 600));
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        System.out.println("Ready. Click \"Load demo data\" for a quick start.");
    }

    JPanel buildRoot() {
        JPanel root = new JPanel(new BorderLayout(14, 14));
        root.setBackground(APP_BG);
        root.setBorder(new EmptyBorder(0, 0, 14, 14));

        map = new MapPanel();

        JPanel center = new JPanel(new BorderLayout(0, 14));
        center.setOpaque(false);
        center.add(map, BorderLayout.CENTER);
        center.add(buildLog(), BorderLayout.SOUTH);

        JScrollPane side = new JScrollPane(buildSidebar(),
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        side.setBorder(null);
        side.setOpaque(false);
        side.getViewport().setOpaque(false);
        side.getVerticalScrollBar().setUI(new ThinScrollBarUI());
        side.getVerticalScrollBar().setPreferredSize(new Dimension(10, 10));
        side.setPreferredSize(new Dimension(344, 100));

        root.add(buildHeader(), BorderLayout.NORTH);
        root.add(side, BorderLayout.WEST);
        root.add(center, BorderLayout.CENTER);
        return root;
    }

    private JComponent buildHeader() {
        JPanel h = new JPanel(new BorderLayout());
        h.setBackground(CARD);
        h.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, LINE), new EmptyBorder(10, 18, 10, 18)));

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel t = new JLabel("Location tracking");
        t.setFont(font(Font.BOLD, 20f));
        t.setForeground(TEXT);
        JLabel st = new JLabel("Forwarding pointers, home agent, hierarchical lookup, broadcast and multicast");
        st.setFont(font(Font.PLAIN, 12.5f));
        st.setForeground(MUTED);
        titles.add(t);
        titles.add(st);

        statLabel = new JLabel("0 devices");
        statLabel.setFont(font(Font.BOLD, 12f));
        statLabel.setForeground(ACCENT);
        RoundPanel pill = new RoundPanel(16, ACCENT_L, ACCENT_L);
        pill.setLayout(new BorderLayout());
        pill.setBorder(new EmptyBorder(5, 12, 5, 12));
        pill.add(statLabel);

        RoundButton demo = new RoundButton("Load demo data", true);
        demo.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { doDemo(); }
        });
        RoundButton reset = new RoundButton("Reset", false);
        reset.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { doReset(); }
        });

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 6));
        right.setOpaque(false);
        right.add(pill);
        right.add(reset);
        right.add(demo);

        h.add(titles, BorderLayout.WEST);
        h.add(right, BorderLayout.EAST);
        return h;
    }

    private JComponent buildSidebar() {
        JPanel col = new JPanel();
        col.setOpaque(false);
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setBorder(new EmptyBorder(12, 14, 0, 0));

        // Register
        nameF = field();
        addrF = field();
        homeC = combo();
        RoundButton reg = new RoundButton("Register device", true);
        reg.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { doRegister(); }
        });
        JPanel c1 = card("Register device");
        addRow(c1, "Name", nameF, "Address", addrF);
        addField(c1, "Home network", homeC);
        addButton(c1, reg);
        col.add(c1);
        col.add(Box.createVerticalStrut(10));

        // Move
        devMoveC = combo();
        destC = combo();
        RoundButton mv = new RoundButton("Move device", true);
        mv.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { doMove(); }
        });
        JPanel c2 = card("Move device");
        addRow(c2, "Device", devMoveC, "To network", destC);
        addButton(c2, mv);
        col.add(c2);
        col.add(Box.createVerticalStrut(10));

        // Find
        devFindC = combo();
        methodC = combo();
        for (String m : new String[]{FWD, HOME, HIER, BCAST, MCAST}) methodC.addItem(m);
        fromC = combo();
        fromLabel = new JLabel("Client network");
        methodC.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { updateFrom(); }
        });
        shortcutBox = new JCheckBox("Shorten forwarding chains", true);
        shortcutBox.setOpaque(false);
        shortcutBox.setFont(font(Font.PLAIN, 12.5f));
        shortcutBox.setForeground(TEXT);
        shortcutBox.setFocusPainted(false);
        shortcutBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        shortcutBox.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { sys.setShortcut(shortcutBox.isSelected()); }
        });
        RoundButton find = new RoundButton("Search", true);
        find.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { doSearch(); }
        });
        JPanel c3 = card("Find device");
        addField(c3, "Device", devFindC);
        addField(c3, "Method", methodC);
        addField(c3, fromLabel, fromC);
        c3.add(shortcutBox);
        c3.add(Box.createVerticalStrut(8));
        addButton(c3, find);
        col.add(c3);
        col.add(Box.createVerticalStrut(14));
        return wrapTop(col);
    }

    private JComponent wrapTop(JComponent c) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(c, BorderLayout.NORTH);
        return p;
    }

    private JComponent buildLog() {
        log = new JTextPane();
        log.setEditable(false);
        log.setBackground(DARK);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        log.setBorder(new EmptyBorder(2, 4, 2, 4));

        JScrollPane sp = new JScrollPane(log);
        sp.setBorder(null);
        sp.getViewport().setBackground(DARK);
        sp.getVerticalScrollBar().setUI(new ThinScrollBarUI());
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(10, 10));

        JLabel title = new JLabel("Trace log");
        title.setFont(font(Font.BOLD, 13f));
        title.setForeground(new Color(229, 231, 235));
        RoundButton clear = new RoundButton("Clear", false);
        clear.setFont(font(Font.BOLD, 12f));
        clear.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { log.setText(""); }
        });
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(title, BorderLayout.WEST);
        head.add(clear, BorderLayout.EAST);

        RoundPanel card = new RoundPanel(16, DARK, DARK);
        card.setLayout(new BorderLayout(0, 8));
        card.setBorder(new EmptyBorder(10, 16, 12, 12));
        card.add(head, BorderLayout.NORTH);
        card.add(sp, BorderLayout.CENTER);
        card.setPreferredSize(new Dimension(100, 160));
        return card;
    }

    // ------------------------------------------------------------------ component helpers

    private JPanel card(String title) {
        RoundPanel p = new RoundPanel(16, CARD, LINE);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(12, 14, 14, 14));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel t = new JLabel(title);
        t.setFont(font(Font.BOLD, 14f));
        t.setForeground(TEXT);
        t.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(t);
        p.add(Box.createVerticalStrut(8));
        return p;
    }

    private void addField(JPanel card, String label, JComponent comp) {
        addField(card, new JLabel(label), comp);
    }

    private void addField(JPanel card, JLabel label, JComponent comp) {
        card.add(cell(label, comp));
        card.add(Box.createVerticalStrut(7));
    }

    private void addRow(JPanel card, String l1, JComponent c1, String l2, JComponent c2) {
        JPanel row = new JPanel(new GridLayout(1, 2, 10, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(cell(new JLabel(l1), c1));
        row.add(cell(new JLabel(l2), c2));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
        card.add(row);
        card.add(Box.createVerticalStrut(7));
    }

    private JPanel cell(JLabel label, JComponent comp) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        label.setFont(font(Font.PLAIN, 12f));
        label.setForeground(MUTED);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        comp.setAlignmentX(Component.LEFT_ALIGNMENT);
        comp.setPreferredSize(new Dimension(100, 30));
        comp.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        p.add(label);
        p.add(Box.createVerticalStrut(2));
        p.add(comp);
        return p;
    }

    private void addButton(JPanel card, RoundButton b) {
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        card.add(b);
    }

    private JTextField field() {
        final JTextField f = new JTextField();
        f.setFont(font(Font.PLAIN, 13f));
        f.setForeground(TEXT);
        f.setCaretColor(ACCENT);
        f.setBorder(BorderFactory.createCompoundBorder(new RoundBorder(), new EmptyBorder(5, 10, 5, 10)));
        f.addFocusListener(new FocusAdapter() {
            public void focusGained(FocusEvent e) { f.repaint(); }
            public void focusLost(FocusEvent e) { f.repaint(); }
        });
        return f;
    }

    private JComboBox<String> combo() {
        final JComboBox<String> c = new JComboBox<String>();
        c.setUI(new FlatComboUI());
        c.setOpaque(false);
        c.setFont(font(Font.PLAIN, 13f));
        c.setForeground(TEXT);
        c.setBackground(CARD);
        c.setFocusable(true);
        c.setRenderer(new DefaultListCellRenderer() {
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean foc) {
                JLabel lab = (JLabel) super.getListCellRendererComponent(l, v, i, sel, foc);
                lab.setBorder(new EmptyBorder(6, 8, 6, 6));
                lab.setFont(font(Font.PLAIN, 13f));
                lab.setForeground(TEXT);
                lab.setBackground(CARD);
                if (sel && i >= 0) { lab.setBackground(ACCENT_L); lab.setForeground(ACCENT_D); }
                return lab;
            }
        });
        return c;
    }

    // ------------------------------------------------------------------ actions

    private void doRegister() {
        separator("Register");
        try {
            sys.register(nameF.getText(), addrF.getText(), (String) homeC.getSelectedItem());
            nameF.setText("");
            addrF.setText("");
            map.setHighlight(new ArrayList<String>());
        } catch (IllegalArgumentException ex) {
            System.out.println("Error: " + ex.getMessage());
        }
        refresh();
    }

    private void doMove() {
        separator("Move");
        String dev = (String) devMoveC.getSelectedItem();
        if (dev == null) { System.out.println("Error: register a device first."); return; }
        try {
            sys.move(dev, (String) destC.getSelectedItem());
            map.setHighlight(new ArrayList<String>());
        } catch (IllegalArgumentException ex) {
            System.out.println("Error: " + ex.getMessage());
        }
        refresh();
    }

    private void doSearch() {
        separator("Search");
        String dev = (String) devFindC.getSelectedItem();
        if (dev == null) { System.out.println("Error: register a device first."); return; }
        String method = (String) methodC.getSelectedItem();
        String from = (String) fromC.getSelectedItem();
        try {
            if (FWD.equals(method)) sys.lookupForwarding(dev, from);
            else if (HOME.equals(method)) sys.lookupHome(dev);
            else if (HIER.equals(method)) sys.lookupHierarchical(dev, from);
            else if (BCAST.equals(method)) sys.broadcast(dev);
            else sys.multicast(dev, from);
            map.setHighlight(sys.getLastPath());
        } catch (IllegalArgumentException ex) {
            System.out.println("Error: " + ex.getMessage());
        }
        refresh();
    }

    private void doDemo() {
        separator("Demo data");
        try {
            sys.register("laptop-abebe", "10.0.0.5", "Ambo-Net");
            sys.register("phone-sara", "10.0.0.9", "Nairobi-Net");
            sys.move("laptop-abebe", "Addis-Net");
            sys.move("laptop-abebe", "Berlin-Net");
            map.setHighlight(new ArrayList<String>());
        } catch (IllegalArgumentException ex) {
            System.out.println("Error: " + ex.getMessage() + " (reset the system first)");
        }
        refresh();
    }

    private void doReset() {
        sys = sys.reset();
        sys.setShortcut(shortcutBox.isSelected());
        log.setText("");
        map.setHighlight(new ArrayList<String>());
        System.out.println("System reset.");
        refresh();
    }

    private void separator(String what) {
        System.out.println("---- " + what + " ----");
    }

    // ------------------------------------------------------------------ combo handling

    private void fill(JComboBox<String> c, java.util.Collection<String> items) {
        Object keep = c.getSelectedItem();
        c.removeAllItems();
        for (String s : items) c.addItem(s);
        if (keep != null) c.setSelectedItem(keep);
    }

    void refresh() {
        sys.refreshState();
        List<String> nets = sys.networkNames();
        List<String> devs = new ArrayList<String>();
        for (Device d : sys.allDevices()) devs.add(d.name);
        fill(homeC, nets);
        fill(destC, nets);
        fill(devMoveC, devs);
        fill(devFindC, devs);
        updateFrom();
        String extra = sys.statusText();
        statLabel.setText(devs.size() + (devs.size() == 1 ? " device" : " devices") + "  \u00B7  " + nets.size() + " networks"
                + (extra == null ? "" : "  \u00B7  " + extra));
        map.repaint();
    }

    private void updateFrom() {
        String m = (String) methodC.getSelectedItem();
        Object keep = fromC.getSelectedItem();
        fromC.removeAllItems();
        if (MCAST.equals(m)) {
            fromLabel.setText("Group");
            for (String g : sys.groupNames()) fromC.addItem(g);
        } else {
            fromLabel.setText("Client network");
            for (String n : sys.networkNames()) fromC.addItem(n);
        }
        if (keep != null) fromC.setSelectedItem(keep);
        fromC.setEnabled(!(HOME.equals(m) || BCAST.equals(m)));
    }

    // ------------------------------------------------------------------ colour-coded log

    private void appendLog(String s) {
        StyledDocument d = log.getStyledDocument();
        for (String line : s.split("\n")) {
            SimpleAttributeSet a = new SimpleAttributeSet();
            StyleConstants.setForeground(a, colorFor(line));
            try { d.insertString(d.getLength(), line + "\n", a); } catch (BadLocationException ignored) { }
        }
        log.setCaretPosition(d.getLength());
    }

    private Color colorFor(String line) {
        String t = line.trim();
        if (t.startsWith("----")) return new Color(129, 140, 248);
        if (t.startsWith("Error") || t.contains("NOT FOUND")) return new Color(248, 113, 113);
        if (t.contains("FOUND")) return new Color(52, 211, 153);
        if (t.startsWith("Contacts") || t.startsWith("Shortcut")) return new Color(251, 191, 36);
        return new Color(209, 213, 219);
    }

    private static class AreaStream extends OutputStream {
        private final java.util.function.Consumer<String> sink;
        private final ByteArrayOutputStream buf = new ByteArrayOutputStream();

        AreaStream(java.util.function.Consumer<String> sink) { this.sink = sink; }

        @Override public void write(int b) {
            buf.write(b);
            if (b == '\n') flush();
        }

        @Override public void flush() {
            if (buf.size() == 0) return;
            final String s = new String(buf.toByteArray());
            buf.reset();
            SwingUtilities.invokeLater(new Runnable() {
                public void run() { sink.accept(s); }
            });
        }
    }

    // ------------------------------------------------------------------ custom components

    static class RoundPanel extends JPanel {
        private final int arc;
        private final Color fill, line;

        RoundPanel(int arc, Color fill, Color line) {
            this.arc = arc;
            this.fill = fill;
            this.line = line;
            setOpaque(false);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
            g.setColor(line);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
            g.dispose();
            super.paintComponent(g0);
        }
    }

    static class RoundButton extends JButton {
        private final boolean primary;

        RoundButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setFont(font(Font.BOLD, 13f));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(getText()) + 32, 34);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean down = getModel().isPressed(), over = getModel().isRollover();
            Color bg = primary ? (down ? ACCENT_D : over ? ACCENT_H : ACCENT)
                               : (down ? new Color(229, 231, 235) : over ? new Color(243, 244, 246) : Color.WHITE);
            g.setColor(bg);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            if (!primary) {
                g.setColor(new Color(209, 213, 219));
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            }
            g.setFont(getFont());
            g.setColor(primary ? Color.WHITE : TEXT);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(getText(), (getWidth() - fm.stringWidth(getText())) / 2,
                    (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            g.dispose();
        }
    }

    static class RoundBorder implements Border {
        public void paintBorder(Component c, Graphics g0, int x, int y, int w, int h) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(c.hasFocus() ? ACCENT : new Color(209, 213, 219));
            g.setStroke(new BasicStroke(c.hasFocus() ? 1.6f : 1f));
            g.drawRoundRect(x, y, w - 1, h - 1, 10, 10);
            g.dispose();
        }
        public Insets getBorderInsets(Component c) { return new Insets(1, 1, 1, 1); }
        public boolean isBorderOpaque() { return false; }
    }

    static class FlatComboUI extends BasicComboBoxUI {
        @Override protected JButton createArrowButton() {
            JButton b = new JButton() {
                @Override protected void paintComponent(Graphics g0) {
                    Graphics2D g = (Graphics2D) g0.create();
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(MUTED);
                    g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    int cx = getWidth() / 2, cy = getHeight() / 2;
                    g.draw(new Path2D.Double() {{ moveTo(cx - 4, cy - 2); lineTo(cx, cy + 2); lineTo(cx + 4, cy - 2); }});
                    g.dispose();
                }
            };
            b.setOpaque(false);
            b.setContentAreaFilled(false);
            b.setBorderPainted(false);
            b.setFocusable(false);
            b.setPreferredSize(new Dimension(24, 24));
            return b;
        }

        @Override public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) { }

        @Override public void paint(Graphics g0, JComponent c) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(c.isEnabled() ? Color.WHITE : new Color(249, 250, 251));
            g.fillRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, 10, 10);
            super.paint(g, c);
            g.setColor(comboBox.hasFocus() || comboBox.isPopupVisible() ? ACCENT : new Color(209, 213, 219));
            g.setStroke(new BasicStroke(comboBox.hasFocus() ? 1.6f : 1f));
            g.drawRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, 10, 10);
            g.dispose();
        }

        @Override protected ComboPopup createPopup() {
            BasicComboPopup p = new BasicComboPopup(comboBox);
            p.setBorder(BorderFactory.createLineBorder(new Color(209, 213, 219)));
            return p;
        }
    }

    static class ThinScrollBarUI extends BasicScrollBarUI {
        @Override protected void configureScrollBarColors() {
            thumbColor = new Color(203, 213, 225);
            trackColor = new Color(0, 0, 0, 0);
        }
        private JButton none() {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            return b;
        }
        @Override protected JButton createDecreaseButton(int o) { return none(); }
        @Override protected JButton createIncreaseButton(int o) { return none(); }
        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }
        @Override protected void paintThumb(Graphics g0, JComponent c, Rectangle r) {
            if (r.isEmpty() || !scrollbar.isEnabled()) return;
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(thumbColor);
            g.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 8, 8);
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ map drawing

    private class MapPanel extends JPanel {
        private List<String> highlight = new ArrayList<String>();

        MapPanel() {
            setPreferredSize(new Dimension(720, 440));
            setOpaque(false);
        }

        void setHighlight(List<String> l) {
            highlight = new ArrayList<String>(l);
            repaint();
        }

        private void collect(Zone z, List<Zone> leaves, List<Zone> all) {
            all.add(z);
            if (z.isLeaf()) leaves.add(z);
            else for (Zone c : z.children) collect(c, leaves, all);
        }

        private int layout(Zone z, int depth, List<Zone> leaves, Map<String, Point> pos) {
            int x;
            if (z.isLeaf()) {
                x = (int) ((leaves.indexOf(z) + 0.5) * getWidth() / leaves.size());
            } else {
                int a = Integer.MAX_VALUE, b = Integer.MIN_VALUE;
                for (Zone c : z.children) {
                    int cx = layout(c, depth + 1, leaves, pos);
                    a = Math.min(a, cx);
                    b = Math.max(b, cx);
                }
                x = (a + b) / 2;
            }
            int y = z.isLeaf() ? 232 : 78 + depth * 70;
            pos.put(z.name, new Point(x, y));
            return x;
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0;
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            g.setColor(CARD);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
            g.setColor(LINE);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
            g.setColor(TEXT);
            g.setFont(font(Font.BOLD, 14f));
            g.drawString("Network map", 20, 30);
            drawLegend(g);

            Zone root = sys.getRoot();
            List<Zone> leaves = new ArrayList<Zone>();
            List<Zone> all = new ArrayList<Zone>();
            collect(root, leaves, all);
            Map<String, Point> pos = new HashMap<String, Point>();
            layout(root, 0, leaves, pos);

            int leafW = Math.max(76, Math.min(128, getWidth() / leaves.size() - 14));
            int leafH = 70, innerW = 104, innerH = 32;

            g.setStroke(new BasicStroke(1.6f));
            g.setColor(new Color(203, 213, 225));
            for (Zone z : all) {
                if (z.parent == null) continue;
                Point a = pos.get(z.parent.name), b = pos.get(z.name);
                double ay = a.y + innerH / 2, by = b.y - (z.isLeaf() ? leafH / 2 : innerH / 2);
                g.draw(new CubicCurve2D.Double(a.x, ay, a.x, (ay + by) / 2, b.x, (ay + by) / 2, b.x, by));
            }

            drawPointers(g, leaves, pos, leafH);

            Map<String, Integer> order = new LinkedHashMap<String, Integer>();
            for (String n : highlight) if (!order.containsKey(n)) order.put(n, order.size() + 1);

            for (Zone z : all) drawNode(g, z, pos.get(z.name), leafW, leafH, innerW, innerH, order);

            if (sys.allDevices().isEmpty()) {
                g.setColor(MUTED);
                g.setFont(font(Font.PLAIN, 13f));
                String m = "No devices yet. Register one on the left, or click Load demo data.";
                g.drawString(m, (getWidth() - g.getFontMetrics().stringWidth(m)) / 2, 340);
            }
            drawFooter(g);
        }

        private void drawNode(Graphics2D g, Zone z, Point p, int leafW, int leafH, int innerW, int innerH,
                              Map<String, Integer> order) {
            boolean leaf = z.isLeaf();
            int w = leaf ? leafW : innerW, h = leaf ? leafH : innerH;
            int arc = leaf ? 16 : h;
            int x = p.x - w / 2, y = p.y - h / 2;

            g.setColor(new Color(15, 23, 42, 18));
            g.fillRoundRect(x, y + 3, w, h, arc, arc);

            Color fill, stroke, text;
            if (!z.online) { fill = new Color(254, 242, 242); stroke = new Color(248, 113, 113); text = new Color(153, 27, 27); }
            else if (!leaf) { fill = ACCENT_L; stroke = new Color(196, 192, 247); text = ACCENT_D; }
            else if (!z.devices.isEmpty()) { fill = new Color(236, 253, 245); stroke = new Color(110, 231, 183); text = TEAL_T; }
            else { fill = Color.WHITE; stroke = new Color(209, 213, 219); text = new Color(75, 85, 99); }
            g.setColor(fill);
            g.fillRoundRect(x, y, w, h, arc, arc);
            g.setStroke(new BasicStroke(1.2f));
            g.setColor(stroke);
            g.drawRoundRect(x, y, w, h, arc, arc);

            boolean hit = order.containsKey(z.name);
            if (hit) {
                g.setColor(new Color(79, 70, 229, 45));
                g.setStroke(new BasicStroke(8f));
                g.drawRoundRect(x, y, w, h, arc, arc);
                g.setColor(ACCENT);
                g.setStroke(new BasicStroke(2.5f));
                g.drawRoundRect(x, y, w, h, arc, arc);
            }

            g.setColor(text);
            g.setFont(font(Font.BOLD, 12.5f));
            FontMetrics fm = g.getFontMetrics();
            int ty = leaf ? y + 19 : y + (h - fm.getHeight()) / 2 + fm.getAscent();
            g.drawString(z.name, p.x - fm.stringWidth(z.name) / 2, ty);

            if (!z.online) {
                g.setFont(font(Font.BOLD, 11f));
                g.drawString("offline", p.x - g.getFontMetrics().stringWidth("offline") / 2, leaf ? y + 40 : y + h + 14);
            } else if (leaf) {
                g.setFont(font(Font.BOLD, 11f));
                FontMetrics f2 = g.getFontMetrics();
                int line = 0;
                for (String k : z.devices) {
                    int py = y + 29 + line * 18;
                    String nm = line == 2 ? "+" + (z.devices.size() - 2) + " more" : sys.displayName(k);
                    int pw = Math.min(w - 16, f2.stringWidth(nm) + 22);
                    g.setColor(TEAL_L);
                    g.fillRoundRect(x + 8, py, pw, 16, 16, 16);
                    g.setColor(TEAL);
                    g.fillOval(x + 14, py + 5, 6, 6);
                    g.setColor(TEAL_T);
                    g.setClip(x + 8, py, pw, 16);
                    g.drawString(nm, x + 24, py + 12);
                    g.setClip(null);
                    line++;
                    if (line == 2 && z.devices.size() <= 2) break;
                    if (line == 3) break;
                }
            }

            if (hit) {
                int bx = x + w - 2, by = y - 2;
                g.setColor(ACCENT);
                g.fillOval(bx - 10, by - 10, 20, 20);
                g.setColor(Color.WHITE);
                g.setFont(font(Font.BOLD, 11f));
                String num = String.valueOf(order.get(z.name));
                FontMetrics f3 = g.getFontMetrics();
                g.drawString(num, bx - f3.stringWidth(num) / 2, by + 4);
            }
        }

        private void drawPointers(Graphics2D g, List<Zone> leaves, Map<String, Point> pos, int leafH) {
            Stroke dashed = new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{7f, 5f}, 0f);
            Map<String, Integer> pairCount = new HashMap<String, Integer>();
            List<Rectangle> placed = new ArrayList<Rectangle>();
            for (Zone z : leaves) {
                for (Map.Entry<String, String> e : z.forwarding.entrySet()) {
                    Point a = pos.get(z.name), b = pos.get(e.getValue());
                    if (b == null) continue;
                    String pk = z.name + ">" + e.getValue();
                    int idx = pairCount.containsKey(pk) ? pairCount.get(pk) : 0;
                    pairCount.put(pk, idx + 1);
                    double x1 = a.x, y1 = a.y + leafH / 2 + 3, x2 = b.x, y2 = b.y + leafH / 2 + 3;
                    double cx = (x1 + x2) / 2, cy = y1 + 30 + 0.10 * Math.abs(x2 - x1) + idx * 14;
                    g.setColor(AMBER);
                    g.setStroke(dashed);
                    g.draw(new QuadCurve2D.Double(x1, y1, cx, cy, x2, y2));
                    g.setStroke(new BasicStroke(1f));
                    arrowHead(g, cx, cy, x2, y2);

                    double mx = 0.25 * x1 + 0.5 * cx + 0.25 * x2, my = 0.25 * y1 + 0.5 * cy + 0.25 * y2;
                    String label = sys.displayName(e.getKey());
                    g.setFont(font(Font.BOLD, 11f));
                    int tw = g.getFontMetrics().stringWidth(label);
                    int cxp = (int) (mx - tw / 2.0) - 7, cyp = (int) my + 4;
                    Rectangle box = new Rectangle(cxp, cyp, tw + 14, 18);
                    for (Rectangle r : new ArrayList<Rectangle>(placed)) {
                        if (box.intersects(r)) { box.y = r.y + 22; }
                    }
                    cyp = box.y;
                    placed.add(box);
                    g.setColor(new Color(255, 251, 235));
                    g.fillRoundRect(cxp, cyp, tw + 14, 18, 12, 12);
                    g.setColor(new Color(253, 230, 138));
                    g.drawRoundRect(cxp, cyp, tw + 14, 18, 12, 12);
                    g.setColor(AMBER_T);
                    g.drawString(label, cxp + 7, cyp + 13);
                }
            }
        }

        private void arrowHead(Graphics2D g, double fx, double fy, double x2, double y2) {
            double a = Math.atan2(y2 - fy, x2 - fx);
            int len = 11;
            Path2D.Double p = new Path2D.Double();
            p.moveTo(x2, y2);
            p.lineTo(x2 - len * Math.cos(a - 0.4), y2 - len * Math.sin(a - 0.4));
            p.lineTo(x2 - len * Math.cos(a + 0.4), y2 - len * Math.sin(a + 0.4));
            p.closePath();
            g.fill(p);
        }

        private void drawLegend(Graphics2D g) {
            g.setFont(font(Font.PLAIN, 11.5f));
            FontMetrics fm = g.getFontMetrics();
            String[] t = {"Device here", "Forwarding pointer", "Lookup path"};
            int total = 0;
            for (String s : t) total += 24 + fm.stringWidth(s);
            total += 2 * 18;
            int x = getWidth() - total - 18, y = 26;
            g.setColor(TEAL);
            g.fillOval(x + 1, y - 8, 9, 9);
            g.setColor(MUTED);
            g.drawString(t[0], x + 18, y);
            x += 24 + fm.stringWidth(t[0]) + 18;
            g.setColor(AMBER);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{4f, 3f}, 0f));
            g.drawLine(x, y - 4, x + 12, y - 4);
            g.setStroke(new BasicStroke(1f));
            g.setColor(MUTED);
            g.drawString(t[1], x + 18, y);
            x += 24 + fm.stringWidth(t[1]) + 18;
            g.setColor(ACCENT);
            g.setStroke(new BasicStroke(2f));
            g.drawOval(x + 1, y - 9, 10, 10);
            g.setStroke(new BasicStroke(1f));
            g.setColor(MUTED);
            g.drawString(t[2], x + 18, y);
        }

        private void drawFooter(Graphics2D g) {
            g.setFont(font(Font.PLAIN, 12f));
            List<String> lines = new ArrayList<String>();
            for (Device d : sys.allDevices()) {
                Zone home = sys.network(d.homeNetwork);
                String cur = home == null ? null : home.homeRecords.get(d.name.trim().toLowerCase());
                lines.add("Home agent: " + d.name + " is in " + (cur == null ? "unknown" : cur));
            }
            int y = getHeight() - 16 - 17 * (lines.size() - 1);
            for (String s : lines) {
                g.setColor(CORAL);
                g.fillOval(20, y - 8, 7, 7);
                g.setColor(MUTED);
                g.drawString(s, 34, y);
                y += 17;
            }
        }
    }
}
