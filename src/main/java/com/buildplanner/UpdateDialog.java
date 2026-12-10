package com.buildplanner;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Dialog;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.*;

/** A short, one-time "what changed" window. Built from Announcement so the wording stays in one text file. */
final class UpdateDialog
{
    static final Color HEADING = new Color(255, 152, 31);
    // Wide enough for short lines on large, high-resolution screens; RuneLite's fonts at their own sizes.
    static final int TEXT_WIDTH = 480;
    /** Text width grows with the Text size setting so lines stay a comfortable length. */
    static int textWidth() { return Math.round(TEXT_WIDTH * SidebarStyle.type().dialogText.getSize2D() / 18f); }

    /**
     * Panel content, separate from the window so it can be rendered and tested headless.
     * turnOn is null when the checklist is already on; the button then says so instead.
     */
    static JPanel content(String title, Announcement announcement, Runnable turnOn, Runnable done)
    {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        JLabel heading = new JLabel(title);
        heading.setFont(SidebarStyle.type().dialogTitle);
        heading.setForeground(HEADING);
        root.add(heading, BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        for (Announcement.Section s : announcement.sections) {
            if (!s.heading.isEmpty()) {
                JLabel h = new JLabel(s.heading.toUpperCase(java.util.Locale.ROOT));
                h.setFont(SidebarStyle.type().dialogTitle.deriveFont(SidebarStyle.type().dialogText.getSize2D()));
                h.setForeground(HEADING);
                h.setBorder(BorderFactory.createEmptyBorder(10, 0, 4, 0));
                left(body, h);
            }
            // A bullet starting with "!" is the one thing players must not miss; it is shown in bold.
            for (String b : s.bullets) {
                boolean key = b.startsWith("!");
                JLabel line = text("• " + (key ? b.substring(1).strip() : b), true);
                if (key) line.setFont(SidebarStyle.type().dialogTitle.deriveFont(SidebarStyle.type().dialogText.getSize2D()));
                left(body, line);
            }
            for (String l : s.lines) left(body, text(l, false));
        }
        root.add(body, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton on = new JButton(turnOn == null ? "Checklist is on" : "Turn on checklist");
        on.setName("updateTurnOn");
        on.setEnabled(turnOn != null);
        if (turnOn != null) on.addActionListener(e -> turnOn.run());
        JButton ok = new JButton("Got it");
        ok.setName("updateGotIt");
        ok.addActionListener(e -> done.run());
        for (JButton b : new JButton[]{on, ok}) {
            b.setFont(SidebarStyle.type().dialogText);
            b.setMargin(new java.awt.Insets(6, 14, 6, 14));
        }
        buttons.add(on); buttons.add(ok);
        root.add(buttons, BorderLayout.SOUTH);
        return root;
    }

    /**
     * Shows the window beside the client. Any way of closing it counts as the player having seen it,
     * and acknowledge runs exactly once. Not modal, so the game keeps running behind it.
     */
    static JDialog show(Component near, String title, Announcement announcement, Runnable turnOnChecklist, Runnable acknowledge)
    {
        Window owner = near == null ? null : SwingUtilities.getWindowAncestor(near);
        JDialog dialog = new JDialog(owner, "Build Planner update", Dialog.ModalityType.MODELESS);
        boolean[] closed = {false};
        Runnable close = () -> {
            if (closed[0]) return;
            closed[0] = true; acknowledge.run(); dialog.dispose();
        };
        Runnable turnOn = turnOnChecklist == null ? null : () -> { turnOnChecklist.run(); close.run(); };
        dialog.setContentPane(content(title, announcement, turnOn, close));
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent e) { close.run(); } });
        dialog.getRootPane().registerKeyboardAction(e -> close.run(),
            KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setResizable(false);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return dialog;
    }

    private static JLabel text(String s, boolean bullet)
    {
        String html = "<html><div style='width:" + textWidth() + "px'>" + escape(s) + "</div></html>";
        JLabel l = new JLabel(html);
        l.setFont(SidebarStyle.type().dialogText);
        l.setBorder(BorderFactory.createEmptyBorder(2, bullet ? 2 : 0, 3, 0));
        return l;
    }
    private static void left(JPanel p, JComponent c) { c.setAlignmentX(Component.LEFT_ALIGNMENT); p.add(c); }
    static String escape(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
    private UpdateDialog() { }
}
