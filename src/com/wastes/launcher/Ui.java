package com.wastes.launcher;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;

/** Общий стиль окна: тёмные скруглённые панели и плоские кнопки с акцентным цветом. */
final class Ui {

    static final Color BG = new Color(0x0E0E12);
    static final Color CARD = new Color(0x17171D);
    static final Color CARD_HI = new Color(0x22222B);
    static final Color TEXT = Color.WHITE;
    static final Color MUTED = new Color(0x9A9AA6);
    /** Текущий цвет акцента (меняется кружками в шапке). */
    static Color accent = new Color(0xA855F7);

    private Ui() { }

    static Color mix(Color a, Color b, float t) {
        return new Color(
                (int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    static void smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    /** Панель-карточка со скруглёнными углами. */
    static class Card extends JPanel {
        private final int radius;

        Card(int radius) {
            this.radius = radius;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            smooth(g);
            g.setColor(CARD);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
            g.dispose();
            super.paintComponent(g0);
        }
    }

    /** Плоская кнопка: скруглённая, плавно светлеет при наведении. Главная заливается акцентом. */
    static class FlatButton extends JButton {
        private final boolean primary;
        private float hover;

        FlatButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setForeground(TEXT);
            setFont(getFont().deriveFont(Font.BOLD, 13f));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(primary ? 260 : 130, 34));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) { animate(1f); }

                @Override
                public void mouseExited(MouseEvent e) { animate(0f); }
            });
        }

        /** Простая анимация наведения: шагаем к цели таймером. */
        private void animate(float target) {
            javax.swing.Timer t = new javax.swing.Timer(15, null);
            t.addActionListener(ev -> {
                hover += (target - hover) * 0.35f;
                if (Math.abs(target - hover) < 0.02f) {
                    hover = target;
                    t.stop();
                }
                repaint();
            });
            t.start();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            smooth(g);
            Color base = primary ? accent : CARD_HI;
            Color over = primary ? mix(accent, Color.WHITE, 0.2f) : mix(CARD_HI, accent, 0.45f);
            g.setColor(isEnabled() ? mix(base, over, hover) : mix(base, BG, 0.5f));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            g.setColor(isEnabled() ? TEXT : MUTED);
            g.setFont(getFont());
            FontMetrics fm = g.getFontMetrics();
            int x = (getWidth() - fm.stringWidth(getText())) / 2;
            int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            g.drawString(getText(), x, y);
            g.dispose();
        }
    }

    /** Кружок выбора цвета акцента. */
    static class Swatch extends JComponent {
        private final Color color;

        Swatch(Color color, Runnable onPick) {
            this.color = color;
            setPreferredSize(new Dimension(20, 20));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    accent = color;
                    onPick.run();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            smooth(g);
            g.setColor(color);
            g.fillOval(2, 2, 16, 16);
            if (accent.equals(color)) {
                g.setColor(Color.WHITE);
                g.drawOval(0, 0, 19, 19);
            }
            g.dispose();
        }
    }
}
