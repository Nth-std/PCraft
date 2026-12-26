package privacraft;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Оверлей выбора версии внутри окна — как в macOS-версии PCraft:
 * затемнение фона, панель с поиском, фильтром «Релизы/Снапшоты/Архив» и списком.
 * Клик по строке сразу выбирает версию; Esc/клик мимо панели/✕ — закрыть.
 */
final class VersionOverlay extends JComponent {

    private final boolean fabric;
    private final String current;
    private final Consumer<String> onSelect;
    private final Runnable onClose;

    private final JTextField search = new RoundedField("Поиск версии…", Theme.PANEL, 12, 12, 9);
    private final JToggleButton[] segs = new JToggleButton[3];
    private final JPanel rows = new JPanel(null) {
        @Override public Dimension getPreferredSize() {
            return new Dimension(10, Row.HEIGHT * shownRows);
        }
    };
    { rows.setOpaque(false); }
    private final JScrollPane scroll = new JScrollPane(rows,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    private final JLabel status = Theme.label("", 12, Font.PLAIN, Theme.MUTED);
    private final LinkButton retry = new LinkButton("Повторить");
    private final JLabel title = new JLabel("Выбор версии");
    private final JLabel hint = Theme.label("Версии с поддержкой Fabric", 11, Font.PLAIN, Theme.MUTED);
    private final XButton close = new XButton();
    private final JPanel panel = new JPanel(null) {
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.antialias(g);
            g.setColor(Theme.CARD2);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 24, 24);
            g.setColor(new Color(255, 255, 255, 20));
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 24, 24);
            g.dispose();
        }
    };

    private List<Versions.Entry> all = List.of();
    private String newestId = "";
    private boolean loading = true;
    private boolean failed;
    private int shownRows;

    VersionOverlay(boolean fabric, String current, Consumer<String> onSelect, Runnable onClose) {
        this.fabric = fabric;
        this.current = current;
        this.onSelect = onSelect;
        this.onClose = onClose;

        setLayout(null);
        panel.setOpaque(false);
        add(panel);

        title.setFont(Theme.fontDisplay(21));
        title.setForeground(Theme.TEXT);
        hint.setVisible(fabric);

        close.setToolTipText("Закрыть");
        close.onClick(onClose);

        for (int i = 0; i < 3; i++) {
            SegButton b = new SegButton(new String[]{"Релизы", "Снапшоты", "Архив"}[i]);
            styleSeg(b);
            final int idx = i;
            b.addActionListener(e -> {
                segs[0].setSelected(idx == 0);
                segs[1].setSelected(idx == 1);
                segs[2].setSelected(idx == 2);
                applyFilter();
            });
            segs[i] = b;
            panel.add(b);
        }
        segs[0].setSelected(true);

        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setViewportBorder(null);
        scroll.setBorder(BorderFactory.createLineBorder(new Color(255, 255, 255, 14), 1, true));
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.getVerticalScrollBar().setUI(new ThinScrollBarUI());
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(10, 10));
        scroll.getVerticalScrollBar().setUnitIncrement(28);

        status.setText("Загружаю список версий…");
        retry.addActionListener(e -> reload());
        retry.setVisible(false);

        panel.add(title);
        panel.add(hint);
        panel.add(close);
        panel.add(search);
        panel.add(scroll);
        panel.add(status);
        panel.add(retry);

        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                Point p = SwingUtilities.convertPoint(VersionOverlay.this, e.getPoint(), panel);
                if (!panel.contains(p)) onClose.run();
            }
        });
        getInputMap(WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "pcraft.close");
        getActionMap().put("pcraft.close", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { onClose.run(); }
        });

        reload();
    }

    private void styleSeg(SegButton b) {
        b.setFont(Theme.font(Font.PLAIN, 12.5f));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    /** Загружает каталог из официального источника в фоне. */
    private void reload() {
        loading = true;
        failed = false;
        retry.setVisible(false);
        status.setForeground(Theme.MUTED);
        status.setText("Загружаю список версий…");
        relayout();
        new Thread(() -> {
            try {
                List<Versions.Entry> res = fabric ? Versions.fabric() : Versions.mojang(new Game.Ui() {
                    @Override public void log(String text) {}
                    @Override public void progress(int percent, String s) {}
                    @Override public void gameLog(String line) {}
                });
                Runnable ui = () -> {
                    all = res;
                    newestId = "";
                    for (Versions.Entry en : all) if (en.isRelease()) { newestId = en.id(); break; }
                    loading = false;
                    applyFilter();
                };
                if (System.getenv("PCRAFT_RENDER") != null) ui.run(); else SwingUtilities.invokeLater(ui);
            } catch (Exception ex) {
                Runnable ui = () -> {
                    loading = false;
                    failed = true;
                    status.setForeground(Theme.DANGER);
                    status.setText("Не удалось загрузить список версий");
                    retry.setVisible(true);
                    relayout();
                };
                if (System.getenv("PCRAFT_RENDER") != null) ui.run(); else SwingUtilities.invokeLater(ui);
            }
        }, "versions-load").start();
    }

    /** Применяет фильтр сегмента и поисковый запрос, пересобирает строки. */
    private void applyFilter() {
        if (loading) return;
        String q = search.getText().trim().toLowerCase(Locale.ROOT);
        List<Versions.Entry> out = new ArrayList<>();
        for (Versions.Entry en : all) {
            if (!fabric) {
                boolean rel = segs[0].isSelected(), snap = segs[1].isSelected(), old = segs[2].isSelected();
                if (!(rel && en.isRelease()) && !(snap && en.isSnapshot()) && !(old && en.isOld())) continue;
            }
            if (!q.isEmpty() && !en.id().toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(en);
        }
        rows.removeAll();
        shownRows = out.size();
        int i = 0;
        for (Versions.Entry en : out) {
            Row r = new Row(en, en.id().equals(current), !fabric && en.id().equals(newestId));
            r.setBounds(0, i * Row.HEIGHT, 10, Row.HEIGHT);
            rows.add(r);
            i++;
        }
        status.setForeground(Theme.MUTED);
        status.setText(q.isEmpty() ? "Версий: " + out.size() : "Найдено: " + out.size());
        relayout();
    }

    // ---------------------------------------------------------------- разметка

    @Override public Dimension getPreferredSize() { return new Dimension(480, 588); }

    @Override public void doLayout() {
        Dimension sz = getSize();
        panel.setBounds(14, 16, Math.max(120, sz.width - 28), Math.max(120, sz.height - 32));
        relayout();
        super.doLayout();
    }

    /** Раскладывает содержимое панели (панель — null-layout). */
    /** Принудительное обновление списка (для оффскрин-рендера). */
    void renderRefresh() {
        applyFilter();
        relayout();
    }

    private void relayout() {
        if (panel.getWidth() <= 0) return;
        int w = panel.getWidth(), h = panel.getHeight(), pad = 18;

        close.setBounds(w - pad - 30, 14, 30, 30);
        title.setBounds(pad, 16, w - pad * 2 - 36, 26);
        int y = 48;
        if (fabric) {
            hint.setBounds(pad, y, w - pad * 2, 14);
            y += 22;
        }
        search.setBounds(pad, y, w - pad * 2, 38);
        y += 48;
        if (!fabric) {
            int x = pad;
            for (JToggleButton b : segs) {
                Dimension d = b.getPreferredSize();
                b.setBounds(x, y, d.width, 30);
                x += d.width + 8;
            }
            y += 42;
        }
        int listH = h - y - pad;
        if (loading || failed) {
            scroll.setVisible(false);
            status.setBounds(pad, y + Math.max(20, listH / 2 - 20), w - pad * 2, 20);
            status.setHorizontalAlignment(SwingConstants.CENTER);
            retry.setVisible(failed);
            if (failed) retry.setBounds((w - 100) / 2, y + listH / 2 + 8, 100, 24);
        } else {
            retry.setVisible(false);
            scroll.setVisible(true);
            scroll.setBounds(pad - 4, y, w - pad * 2 + 8, Math.max(120, listH));
            status.setBounds(pad, h - pad - 16, w - pad * 2, 16);
            status.setHorizontalAlignment(SwingConstants.LEFT);
        }
        // ширина строкам — по ширине rows, высота уже выставлена при сборке
        for (Component c : rows.getComponents()) c.setSize(rows.getWidth(), Row.HEIGHT);
        rows.setBounds(scroll.getBounds());
        layoutTree(rows);
        panel.revalidate();
        panel.repaint();
    }

    /** Рекурсивная раскладка дерева без peer (нужна для оффскрин-рендера). */
    static void layoutTree(Component c) {
        if (c instanceof Container cont) {
            cont.doLayout();
            for (Component ch : cont.getComponents()) layoutTree(ch);
        }
    }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setColor(new Color(0, 0, 0, 72)); // ~28% затемнение
        g.fillRect(0, 0, getWidth(), getHeight());
        g.dispose();
    }

    // ---------------------------------------------------------------- строка списка

    /** Одна строка каталога: id + чип + «новейшая» + дата + отметка текущей версии. */
    final class Row extends JComponent {
        static final int HEIGHT = 36;
        private final Versions.Entry en;
        private final boolean isCurrent, isNewest;

        Row(Versions.Entry en, boolean isCurrent, boolean isNewest) {
            this.en = en;
            this.isCurrent = isCurrent;
            this.isNewest = isNewest;
            setOpaque(false);
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { setOpaque(true); repaint(); }
                @Override public void mouseExited(MouseEvent e) { setOpaque(false); repaint(); }
                @Override public void mouseClicked(MouseEvent e) {
                    if (!loading && !failed) onSelect.accept(en.id());
                }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.antialias(g);
            int w = getWidth(), h = getHeight();
            if (isOpaque()) {
                g.setColor(Theme.CARD_HOVER);
                g.fillRect(0, 0, w, h);
            }
            g.setFont(Theme.font(Font.BOLD, 14));
            FontMetrics tm = g.getFontMetrics();
            g.setColor(Theme.mix(Theme.TEXT, Theme.MUTED, 0.25f));
            int x = 14;
            g.drawString(en.id(), x, h / 2 + 5);
            x += tm.stringWidth(en.id()) + 10;

            String chip = fabric ? "Fabric" : en.isSnapshot() ? "снапшот" : en.isOld() ? "архив" : null;
            if (chip != null) {
                g.setFont(Theme.font(Font.PLAIN, 10.5f));
                FontMetrics fm = g.getFontMetrics();
                Color base = fabric ? Theme.ACCENT : en.isSnapshot() ? new Color(0x8F6AF5) : new Color(0xE7BC5E);
                g.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), 36));
                g.fillRoundRect(x, h / 2 - 9, fm.stringWidth(chip) + 14, 18, 9, 9);
                g.setColor(base);
                g.drawRoundRect(x, h / 2 - 9, fm.stringWidth(chip) + 14, 18, 9, 9);
                g.drawString(chip, x + 7, h / 2 + 4);
                x += fm.stringWidth(chip) + 24;
            }
            if (isNewest) {
                g.setFont(Theme.font(Font.BOLD, 10.5f));
                FontMetrics fm = g.getFontMetrics();
                g.setColor(Theme.ACCENT);
                g.drawString("новейшая", x, h / 2 + 4);
                x += fm.stringWidth("новейшая") + 10;
            }

            if (!en.date().isEmpty()) {
                g.setFont(Theme.font(Font.PLAIN, 11));
                FontMetrics fm = g.getFontMetrics();
                g.setColor(Theme.MUTED);
                g.drawString(en.date(), w - fm.stringWidth(en.date()) - 44, h / 2 + 4);
            }
            if (isCurrent) {
                g.setColor(Theme.ACCENT);
                g.fillOval(w - 30, h / 2 - 5, 10, 10);
            }
            g.dispose();
        }
    }

    /** Круглая кнопка-крестик. */
    private static final class XButton extends JComponent {
        private Runnable action;

        XButton() {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (action != null) action.run();
                }
            });
        }

        void onClick(Runnable r) { action = r; }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.antialias(g);
            int w = getWidth(), h = getHeight();
            g.setColor(new Color(255, 255, 255, 18));
            g.fillOval(0, 0, w - 1, h - 1);
            g.setColor(Theme.alpha(Theme.TEXT, 200));
            g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int m = w / 2 - 5;
            g.drawLine(w / 2 - m, h / 2 - m, w / 2 + m, h / 2 + m);
            g.drawLine(w / 2 - m, h / 2 + m, w / 2 + m, h / 2 - m);
            g.dispose();
        }
    }
}

/** Сегмент «Релизы / Снапшоты / Архив» — плоская кнопка со скруглением. */
final class SegButton extends JToggleButton {
    SegButton(String text) {
        super(text);
        setForeground(Theme.MUTED);
        setOpaque(false);
        setContentAreaFilled(false);
        setFocusPainted(false);
        setBorderPainted(false);
    }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        Theme.antialias(g);
        g.setColor(isSelected() ? Theme.ACCENT_SOFT : Theme.PANEL);
        g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
        g.setColor(isSelected() ? Theme.mix(Theme.ACCENT, Theme.ACCENT_SOFT, 0.4f) : Theme.BORDER_SOFT);
        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
        g.dispose();
        super.paintComponent(g0);
    }
}
