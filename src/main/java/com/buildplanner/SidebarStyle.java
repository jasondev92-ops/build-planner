package com.buildplanner;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.Border;
import net.runelite.client.ui.FontManager;

/**
 * One place for the sidebar's colours, fonts and small building blocks, so every tab looks the same.
 * Colours match RuneLite's own panels and the on-screen checklist.
 */
final class SidebarStyle
{
    static final Color PANEL = new Color(40, 40, 40);
    static final Color CARD = new Color(30, 30, 30);
    static final Color ROW_SELECTED = new Color(51, 51, 51);
    static final Color LINE = new Color(60, 60, 60);
    static final Color ORANGE = new Color(220, 138, 0);
    static final Color WHITE = Color.WHITE;
    static final Color TEXT = new Color(198, 198, 198);
    static final Color MUTED = new Color(138, 138, 138);
    static final Color GOLD = new Color(224, 184, 74);
    static final Color CARRIED = ProjectChecklistOverlay.CARRIED;
    static final Color BANKED = ProjectChecklistOverlay.BANKED;
    static final Color SHORT = ProjectChecklistOverlay.SHORT;
    static final Color BAR = new Color(82, 161, 82);
    static final Color BAR_BACK = new Color(61, 54, 45);

    static Font regular() { return FontManager.getRunescapeFont(); }
    static Font small() { return FontManager.getRunescapeSmallFont(); }
    static Font bold() { return FontManager.getRunescapeBoldFont(); }

    static JLabel label(String text, Font font, Color color)
    {
        JLabel l = new JLabel(text);
        l.setFont(font); l.setForeground(color);
        return l;
    }

    /** A dark card with even padding. Children are stacked top to bottom and fill the width. */
    static JPanel card(int gap)
    {
        JPanel card = new Column(gap);
        card.setOpaque(true); card.setBackground(CARD);
        card.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        return card;
    }

    /** Plain dark button with a thin border. */
    static JButton button(String text)
    {
        JButton b = new JButton(text);
        b.setFont(small()); b.setForeground(TEXT); b.setBackground(PANEL);
        b.setFocusPainted(false);
        b.setMargin(new Insets(2, 4, 2, 4));
        b.setBorder(lined(2, 6));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }
    /** The one orange button on a screen: the main action. */
    static JButton primary(String text)
    {
        JButton b = button(text);
        b.setFont(bold()); b.setBackground(ORANGE); b.setForeground(new Color(27, 27, 27));
        b.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        return b;
    }
    /** Square button for a symbol (+, ⋯, ▾). The accessible name says what it does. */
    static JButton square(String symbol, String purpose, Color color)
    {
        JButton b = button(symbol);
        b.setFont(regular()); b.setForeground(color);
        b.setToolTipText(purpose); b.getAccessibleContext().setAccessibleName(purpose);
        Dimension size = new Dimension(26, 26);
        b.setPreferredSize(size); b.setMinimumSize(size); b.setMaximumSize(size);
        b.setBorder(lined(0, 0));
        return b;
    }
    static Border lined(int v, int h)
    {
        return BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),
            BorderFactory.createEmptyBorder(v, h, v, h));
    }

    /** Wrapping text that sizes itself to the sidebar width. */
    static JTextArea text(String s, Font font, Color color)
    {
        JTextArea a = new WrappedText(s);
        a.setEditable(false); a.setLineWrap(true); a.setWrapStyleWord(true);
        a.setOpaque(false); a.setFont(font); a.setForeground(color); a.setFocusable(false);
        a.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
        return a;
    }

    /** A row of equal choices where exactly one is chosen, like the All / Construction / Sailing switch. */
    static final class Segmented extends JPanel
    {
        private static final long serialVersionUID = 1L;
        private final List<JLabel> options = new ArrayList<>();
        private final List<Consumer<String>> listeners = new ArrayList<>();
        private String value;
        Segmented(String... labels)
        {
            super(new GridLayout(1, labels.length, 0, 0));
            setBorder(BorderFactory.createLineBorder(LINE));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
            setPreferredSize(new Dimension(100, 24));
            for (String label : labels) {
                JLabel option = new JLabel(label, SwingConstants.CENTER);
                option.setName("segment:" + label);
                option.setFont(small()); option.setOpaque(true);
                option.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                option.addMouseListener(new MouseAdapter() {
                    @Override public void mousePressed(MouseEvent e) { select(label); Segmented.this.requestFocusInWindow(); }
                });
                options.add(option); add(option);
            }
            select(labels[0]);
            arrowKeys(this, () -> step(-1), () -> step(1));
            focusOutline(this, LINE);
        }
        private void step(int by)
        {
            int at = 0;
            for (int i = 0; i < options.size(); i++) if (options.get(i).getText().equals(value)) at = i;
            int next = Math.max(0, Math.min(options.size() - 1, at + by));
            select(options.get(next).getText());
        }
        void onChange(Consumer<String> listener) { listeners.add(listener); }
        String value() { return value; }
        void select(String label)
        {
            boolean changed = !label.equals(value);
            value = label;
            for (JLabel option : options) {
                boolean on = option.getText().equals(label);
                option.setBackground(on ? LINE : CARD);
                option.setForeground(on ? WHITE : TEXT);
                option.getAccessibleContext().setAccessibleDescription(on ? "selected" : null);
            }
            if (changed) listeners.forEach(l -> l.accept(label));
        }
    }

    /**
     * Keyboard use for mouse-style controls: the component takes Tab focus, and Left/Right
     * (or Up/Down) run the given actions. A click also gives it focus.
     */
    static void arrowKeys(JComponent c, Runnable previous, Runnable next)
    {
        c.setFocusable(true);
        InputMap keys = c.getInputMap(JComponent.WHEN_FOCUSED);
        keys.put(KeyStroke.getKeyStroke("LEFT"), "previous"); keys.put(KeyStroke.getKeyStroke("UP"), "previous");
        keys.put(KeyStroke.getKeyStroke("RIGHT"), "next"); keys.put(KeyStroke.getKeyStroke("DOWN"), "next");
        c.getActionMap().put("previous", new AbstractAction() {
            private static final long serialVersionUID = 1L;
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { previous.run(); }
        });
        c.getActionMap().put("next", new AbstractAction() {
            private static final long serialVersionUID = 1L;
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { next.run(); }
        });
        c.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { c.requestFocusInWindow(); }
        });
    }
    /** An orange outline while the component has keyboard focus, so you can see where you are. */
    static void focusOutline(JComponent c, Color normal)
    {
        c.setBorder(BorderFactory.createLineBorder(normal));
        c.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { c.setBorder(BorderFactory.createLineBorder(ORANGE)); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { c.setBorder(BorderFactory.createLineBorder(normal)); }
        });
    }

    /** − value + control. The middle shows the number; the caller decides what typing a number does. */
    static final class Stepper extends JPanel
    {
        private static final long serialVersionUID = 1L;
        final JButton minus = square("−", "One fewer", TEXT), plus = square("+", "One more", TEXT);
        final JButton value = button("1");
        Stepper(String name)
        {
            super(new BorderLayout());
            setName(name); setOpaque(false);
            value.setName(name + ":value"); value.setForeground(WHITE); value.setFont(regular());
            value.setToolTipText("Type a number");
            value.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 1, 0, LINE),
                BorderFactory.createEmptyBorder(0, 6, 0, 6)));
            add(minus, BorderLayout.WEST); add(value, BorderLayout.CENTER); add(plus, BorderLayout.EAST);
            Dimension size = new Dimension(86, 26);
            setPreferredSize(size); setMaximumSize(size); setMinimumSize(size);
        }
        void show(int n) { value.setText(Integer.toString(n)); }
    }

    /** A clickable header line that folds a section open and shut (Info topics, earlier versions). */
    static JPanel foldout(String title, Component body, boolean open, Color titleColor)
    {
        JPanel box = new Column(0);
        box.setOpaque(true); box.setBackground(CARD);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createEmptyBorder(7, 8, 7, 8));
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        JLabel name = label(title, small(), titleColor);
        JLabel arrow = label(open ? "▾" : "›", small(), TEXT);
        head.add(name, BorderLayout.CENTER); head.add(arrow, BorderLayout.EAST);
        head.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        head.setName("foldout:" + title);
        JPanel inner = new Column(0); inner.setOpaque(false);
        inner.setBorder(BorderFactory.createEmptyBorder(0, 8, 8, 8));
        inner.add(body); inner.setVisible(open);
        head.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { toggle(); }
            private void toggle()
            {
                inner.setVisible(!inner.isVisible());
                arrow.setText(inner.isVisible() ? "▾" : "›");
                box.revalidate(); box.repaint();
            }
        });
        box.add(head); box.add(inner);
        return box;
    }

    /** Vertical stack whose children fill the width; tracks the viewport width inside scroll panes. */
    static class Column extends JPanel implements Scrollable
    {
        private static final long serialVersionUID = 1L;
        private final int gap;
        Column(int gap) { this.gap = gap; setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setOpaque(false); }
        @Override protected void addImpl(Component c, Object constraints, int index)
        {
            if (c instanceof JComponent) ((JComponent) c).setAlignmentX(Component.LEFT_ALIGNMENT);
            if (gap > 0 && getComponentCount() > 0 && !(c instanceof Box.Filler) && index < 0)
                super.addImpl(Box.createVerticalStrut(gap), null, -1);
            super.addImpl(c, constraints, index);
        }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) { return 16; }
        public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) { return Math.max(16, r.height - 16); }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }

    static final class WrappedText extends JTextArea
    {
        private static final long serialVersionUID = 1L;
        WrappedText(String text) { super(text); }
        @Override public Dimension getPreferredSize()
        {
            int width = 190;
            java.awt.Container p = getParent();
            if (p != null && p.getWidth() > 0) {
                java.awt.Insets in = p.getInsets();
                width = p.getWidth() - in.left - in.right;
                if (p.getLayout() instanceof BorderLayout) {
                    BorderLayout layout = (BorderLayout) p.getLayout();
                    for (String side : new String[]{BorderLayout.EAST, BorderLayout.WEST}) {
                        Component c = layout.getLayoutComponent(side);
                        if (c != null && c.isVisible()) width -= c.getPreferredSize().width + layout.getHgap();
                    }
                }
            }
            setSize(Math.max(40, width), Short.MAX_VALUE);
            Dimension size = super.getPreferredSize();
            return new Dimension(Math.max(40, width), size.height);
        }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    }

    private SidebarStyle() { }
}
