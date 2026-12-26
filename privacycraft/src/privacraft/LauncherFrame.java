package privacraft;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.io.InputStream;

/**
 * Главное окно лаунчера. Повторяет дизайн PCraft для macOS (окно 480×588):
 * шапка «PCraft / Minecraft» с шестерёнкой, поле ника, карточки версий
 * (обычная/Fabric с шевронами, «26.3 · Rust» с бейджем), зелёная «Играть»,
 * прогресс и оверлей выбора версии.
 */
public final class LauncherFrame extends JFrame {

    private final Config cfg;
    private String profile;

    private JLayeredPane layers;
    private JPanel main;
    private VersionOverlay overlay;
    private JTextField nickField;
    private OptionCard vanillaCard, fabricCard, rustCard;
    private RoundButton playButton;
    private final FlatProgress progress = new FlatProgress();
    private final JLabel statusLabel = Theme.label(" ", 12, Font.PLAIN, Theme.MUTED);
    private final JLabel javaLabel = Theme.label(" ", 11, Font.PLAIN, Theme.MUTED);

    private volatile Process gameProcess;
    private volatile boolean busy;

    private final Game.Ui gameUi = new Game.Ui() {
        @Override public void log(String text) {
            SwingUtilities.invokeLater(() -> statusLabel.setText(text));
        }

        @Override public void progress(int percent, String status) {
            SwingUtilities.invokeLater(() -> {
                progress.setValue(percent);
                if (status != null) statusLabel.setText(status);
            });
        }

        @Override public void gameLog(String line) {
            // журнал игры пишется движком в ~/.privacraft/logs
        }
    };

    public LauncherFrame() {
        super("PCraft");
        cfg = Config.load();
        profile = Game.isValidProfile(cfg.profile) ? cfg.profile : Game.PROFILE_VANILLA;

        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { onClose(); }
        });

        Image icon = loadImage("/privacraft/icon.png");
        if (icon != null) {
            setIconImage(icon);
            try {
                if (Taskbar.isTaskbarSupported()) Taskbar.getTaskbar().setIconImage(icon);
            } catch (Throwable ignored) {}
        }

        buildUi();
        nickField.setText(cfg.nickname);
        String render = System.getenv("PCRAFT_RENDER");
        if (render != null && !render.isBlank()) {
            renderToPng(render.trim());
            return;
        }
        setSize(480, 592);
        setResizable(false);
        setLocationRelativeTo(null);
        setVisible(true);
        // контент ровно 592 px под строкой заголовка (macOS-версия: окно 480x620)
        try {
            int top = getInsets().top;
            if (top > 0 && getHeight() != 592 + top) setSize(480, 592 + top);
        } catch (Throwable ignored) {}

        nickField.requestFocusInWindow();
        detectJavaAsync();
    }

    // ------------------------------------------------------------------ разметка

    private void buildUi() {
        layers = new JLayeredPane();
        layers.setLayout(null);
        main = buildMain();
        main.setBounds(0, 0, 480, 592);
        layers.add(main, JLayeredPane.DEFAULT_LAYER);
        setContentPane(layers);
    }

    private JPanel buildMain() {
        JPanel p = new JPanel(null) {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                g.setColor(Theme.BG);
                g.fillRect(0, 0, getWidth(), getHeight());
                // мягкое зелёное свечение вокруг «Играть», как в macOS-версии
                if (playButton != null && playButton.isVisible()) {
                    Rectangle b = playButton.getBounds();
                    Theme.antialias(g);
                    for (int i = 10; i >= 1; i--) {
                        g.setColor(Theme.alpha(Theme.ACCENT, Math.max(2, 34 - i * 3)));
                        int ph = b.height + i * 2;
                        g.fillRoundRect(b.x - i, b.y - i, b.width + i * 2, ph, ph / 2, ph / 2);
                    }
                }
                g.dispose();
            }
        };

        // --- шапка: PCraft / Minecraft + шестерёнка ---
        JLabel app = new JLabel("PCraft");
        app.setFont(Theme.font(Font.BOLD, 33));
        app.setForeground(Theme.TEXT);
        app.setBounds(28, 36, 220, 32);
        p.add(app);

        JLabel sub = new JLabel("Minecraft");
        sub.setFont(Theme.font(Font.PLAIN, 12));
        sub.setForeground(new Color(0x7E7E7E));
        sub.setBounds(28, 72, 200, 15);
        p.add(sub);

        GearButton gear = new GearButton();
        gear.setToolTipText("Настройки");
        gear.addActionListener(e -> new SettingsDialog(this, cfg, this::afterSettings)); // конструктор сам показывает окно
        gear.setBounds(418, 41, 33, 34);
        p.add(gear);

        JLabel secNick = section("Имя игрока");
        secNick.setBounds(28, 117, 220, 14);
        p.add(secNick);

        nickField = new RoundedField("Steve", Theme.CARD, 12, 16, 10);
        nickField.setFont(Theme.font(Font.PLAIN, 16));
        nickField.setForeground(Theme.TEXT);
        nickField.setCaretColor(Theme.ACCENT);
        nickField.setSelectionColor(new Color(0x3A6B3C));
        nickField.setSelectedTextColor(Theme.TEXT);
        nickField.setBounds(28, 141, 422, 40);
        nickField.addActionListener(e -> play());
        nickField.getDocument().addDocumentListener(new SimpleDocListener(() -> {
            cfg.nickname = nickField.getText().trim();
            cfg.save();
        }));
        p.add(nickField);

        JLabel secVer = section("Версия игры");
        secVer.setBounds(28, 205, 220, 14);
        p.add(secVer);

        vanillaCard = new OptionCard("", "Официальная версия Mojang (release)", true, null);
        vanillaCard.onClick(() -> selectProfile(Game.PROFILE_VANILLA));
        vanillaCard.onPick(() -> openPicker(Game.PROFILE_VANILLA));
        vanillaCard.setBounds(28, 233, 422, 59);
        p.add(vanillaCard);

        fabricCard = new OptionCard("", "Загрузчик модов Fabric · папка mods", true, null);
        fabricCard.onClick(() -> selectProfile(Game.PROFILE_FABRIC));
        fabricCard.onPick(() -> openPicker(Game.PROFILE_FABRIC));
        fabricCard.setBounds(28, 308, 422, 59);
        p.add(fabricCard);

        rustCard = new OptionCard("26.3 · Rust", "Нативный Rust-клиент · без Java", false, "Rust • beta");
        rustCard.onClick(() -> selectProfile(Game.PROFILE_RUST));
        rustCard.setBounds(28, 383, 422, 59);
        p.add(rustCard);

        playButton = new RoundButton("Играть", true);
        playButton.setFont(Theme.font(Font.BOLD, 17));
        playButton.addActionListener(e -> play());
        playButton.setBounds(28, 480, 422, 49);
        p.add(playButton);

        progress.setBounds(28, 544, 422, 6);
        progress.setVisible(false);
        p.add(progress);
        statusLabel.setBounds(28, 554, 422, 16);
        p.add(statusLabel);
        javaLabel.setBounds(28, 572, 422, 14);
        p.add(javaLabel);

        refreshCards();
        selectProfile(profile, false);
        return p;
    }

    private void styleCard(JPanel p, OptionCard card) {
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        card.setPreferredSize(new Dimension(10, 64));
        p.add(card);
    }

    private Component strut(int h) { return Box.createVerticalStrut(h); }

    private JLabel section(String text) {
        JLabel l = new JLabel(text.toUpperCase(java.util.Locale.ROOT));
        java.util.Map<java.awt.font.TextAttribute, Object> at = new java.util.HashMap<>();
        at.put(java.awt.font.TextAttribute.TRACKING, 0.09);
        l.setFont(Theme.font(Font.BOLD, 12).deriveFont(at));
        l.setForeground(Theme.MUTED);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    // ------------------------------------------------------------------- логика

    private void selectProfile(String p) { selectProfile(p, true); }

    private void selectProfile(String p, boolean remember) {
        profile = Game.isValidProfile(p) ? p : Game.PROFILE_VANILLA;
        if (vanillaCard != null) vanillaCard.setSelected(Game.PROFILE_VANILLA.equals(profile));
        if (fabricCard != null) fabricCard.setSelected(Game.PROFILE_FABRIC.equals(profile));
        if (rustCard != null) rustCard.setSelected(Game.PROFILE_RUST.equals(profile));
        if (remember) {
            cfg.profile = profile;
            cfg.save();
        }
    }

    /** Подписи карточек под выбранные версии; «выберите версию» — пока пусто. */
    private void refreshCards() {
        String v = cfg.vanillaVersion == null ? "" : cfg.vanillaVersion;
        String fb = cfg.fabricVersion == null ? "" : cfg.fabricVersion;
        vanillaCard.setTexts((v.isEmpty() ? "выберите версию" : v) + " · обычная",
                "Официальная версия Mojang (release)");
        fabricCard.setTexts((fb.isEmpty() ? "выберите версию" : fb) + " · Fabric",
                "Загрузчик модов Fabric · папка mods");
    }

    /** Оверлей выбора версии для профиля. */
    private void openPicker(String profileId) {
        if (busy || overlay != null) return;
        boolean fab = Game.PROFILE_FABRIC.equals(profileId);
        String current = fab ? cfg.fabricVersion : cfg.vanillaVersion;
        overlay = new VersionOverlay(fab, current == null ? "" : current, v -> {
            if (v == null || v.isBlank()) return;
            if (fab) cfg.fabricVersion = v; else cfg.vanillaVersion = v;
            cfg.save();
            refreshCards();
            statusLabel.setText("Выбрана версия " + v + (fab ? " (Fabric)" : "") + ".");
            hidePicker();
        }, this::hidePicker);
        overlay.setBounds(0, 0, layers.getWidth(), layers.getHeight());
        layers.add(overlay, JLayeredPane.PALETTE_LAYER);
        layers.moveToFront(overlay);
        overlay.revalidate();
        overlay.repaint();
    }

    private void hidePicker() {
        if (overlay != null) {
            layers.remove(overlay);
            overlay = null;
            main.repaint();
        }
    }

    private void play() {
        if (busy) return;
        String nick = nickField.getText().trim();
        if (!Game.isValidNickname(nick)) {
            Dialogs.error(this, "Проверьте ник",
                    "Ник должен состоять из 3–16 символов: латинские буквы, цифры и «_».\n\n"
                            + "Например: Steve, Craft_2012, Alex77.");
            nickField.requestFocusInWindow();
            return;
        }
        // Версия скачивается только после выбора: не выбрана — открываем каталог.
        if (!Game.PROFILE_RUST.equals(profile)) {
            String v = Game.PROFILE_FABRIC.equals(profile) ? cfg.fabricVersion : cfg.vanillaVersion;
            if (v == null || v.isBlank()) {
                openPicker(profile);
                return;
            }
        }
        Game.MC_VERSION = Game.PROFILE_FABRIC.equals(profile) ? cfg.fabricVersion : cfg.vanillaVersion;
        cfg.nickname = nick;
        cfg.profile = profile;
        cfg.save();

        busy = true;
        setControlsEnabled(false);
        progress.setValue(0);
        statusLabel.setText("Подготовка…");

        new Thread(() -> {
            try {
                Process p;
                if (Game.PROFILE_RUST.equals(profile)) {
                    Horizon.prepare(gameUi, cfg);
                    p = Horizon.launch(nick);
                    pumpNative(p);
                } else {
                    Game.Plan plan = Game.prepare(profile, cfg, gameUi);
                    p = Game.launch(plan, gameUi);
                }
                gameProcess = p;

                SwingUtilities.invokeLater(() -> {
                    progress.setValue(100);
                    statusLabel.setText("Игра запущена");
                    if (cfg.minimizeOnLaunch) setState(Frame.ICONIFIED);
                });

                int code = p.waitFor();
                gameProcess = null;
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    setControlsEnabled(true);
                    progress.setValue(0);
                    statusLabel.setText(code == 0 ? "Игра закрыта" : "Игра завершилась с кодом " + code);
                });
            } catch (Exception ex) {
                String msg = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    setControlsEnabled(true);
                    progress.setValue(0);
                    statusLabel.setText("Ошибка запуска");
                    Dialogs.error(LauncherFrame.this, "Не удалось запустить игру", msg);
                });
            }
        }, "launch").start();
    }

    private void setControlsEnabled(boolean enabled) {
        playButton.setEnabled(enabled);
        playButton.setText(enabled ? "Играть" : "Подождите…");
        vanillaCard.setEnabled(enabled);
        fabricCard.setEnabled(enabled);
        rustCard.setEnabled(enabled);
        nickField.setEnabled(enabled);
        progress.setVisible(!enabled);
    }

    /** Вывод нативного клиента (Horizon) — чтобы процесс не заблокировал вывод. */
    private void pumpNative(Process p) {
        Thread t = new Thread(() -> {
            try (var rd = new java.io.BufferedReader(new java.io.InputStreamReader(
                    p.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = rd.readLine()) != null) gameUi.gameLog(line);
            } catch (Exception ignored) {}
        }, "horizon-log");
        t.setDaemon(true);
        t.start();
    }

    private void afterSettings() {
        statusLabel.setText("Настройки сохранены.");
        detectJavaAsync();
    }

    private void detectJavaAsync() {
        new Thread(() -> {
            JavaFinder.Found f = JavaFinder.find(cfg.javaPath, 21);
            SwingUtilities.invokeLater(() -> {
                if (f == null) {
                    javaLabel.setForeground(Theme.DANGER);
                    javaLabel.setText("Java 21 не найдена — установите Temurin 21 (adoptium.net)");
                } else {
                    javaLabel.setForeground(Theme.MUTED);
                    javaLabel.setText(" ");
                    javaLabel.setToolTipText("Java " + f.version + " — " + f.path);
                }
            });
        }, "java-detect").start();
    }

    private void onClose() {
        if (gameProcess != null && gameProcess.isAlive()) {
            boolean ok = Dialogs.confirm(this, "Закрыть лаунчер?",
                    "Игра всё ещё работает.\n\nЗакрыть лаунчер? Игра продолжит работать.");
            if (!ok) return;
        }
        dispose();
        System.exit(0);
    }

    private static Image loadImage(String res) {
        try (InputStream in = LauncherFrame.class.getResourceAsStream(res)) {
            return in == null ? null : javax.imageio.ImageIO.read(in);
        } catch (Exception e) {
            return null;
        }
    }

    /** Оффскрин-рендер окна в PNG (тесты верстки без показа окна): PCRAFT_RENDER=/path/out.png */
    private void renderToPng(String path) {
        try {
            layers.setSize(480, 588);
            layers.setBounds(0, 0, 480, 588);
            main.setBounds(0, 0, 480, 592);
            layoutAll(layers);
            for (Component c : main.getComponents()) if (c instanceof OptionCard o) o.snap();
            if (System.getenv("PCRAFT_RENDER_OVERLAY") != null) {
                openPicker(Game.PROFILE_VANILLA);
                overlay.setBounds(0, 0, 480, 592);
                layoutAll(overlay);
            }
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(
                    480, 592, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            String w = System.getenv("PCRAFT_RENDER_WAIT");
            try { Thread.sleep(w == null ? 0 : Math.max(0, Long.parseLong(w))); } catch (Exception ignored) {}
            if (overlay != null) { overlay.renderRefresh(); layoutAll(overlay); }
            Graphics2D g = img.createGraphics();
            main.paint(g);
            if (overlay != null) overlay.paint(g);
            g.dispose();
            javax.imageio.ImageIO.write(img, "png", new java.io.File(path));
            System.out.println("RENDER_OK " + path);
        } catch (Exception e) {
            System.err.println("RENDER_FAIL " + e);
        }
        System.exit(0);
    }

    /** Рекурсивная раскладка дерева без peer (нужна для оффскрин-рендера). */
    private static void layoutAll(Component c) {
        if (c instanceof Container cont) {
            cont.doLayout();
            for (Component ch : cont.getComponents()) layoutAll(ch);
        }
    }

    // ------------------------------------------------------------------ мелочи

    /** Слушатель изменений текстового поля. */
    static final class SimpleDocListener implements javax.swing.event.DocumentListener {
        private final Runnable onChange;

        SimpleDocListener(Runnable onChange) { this.onChange = onChange; }

        @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { onChange.run(); }
        @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { onChange.run(); }
        @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { onChange.run(); }
    }

    /** Тёмное текстовое поле в стиле лаунчера (используется и в настройках). */
    static JTextField textField(String initial) {
        JTextField f = new JTextField(initial == null ? "" : initial);
        f.setFont(Theme.font(Font.PLAIN, 13));
        f.setBackground(Theme.CARD2);
        f.setForeground(Theme.TEXT);
        f.setCaretColor(Theme.ACCENT);
        f.setSelectionColor(new Color(0x3A6B3C));
        f.setSelectedTextColor(Theme.TEXT);
        f.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER, 1, true),
                new EmptyBorder(8, 10, 8, 10)));
        return f;
    }

    /** Кнопка-шестерёнка в шапке (как на macOS). */
    private static final class GearButton extends JButton {
        GearButton() {
            setPreferredSize(new Dimension(33, 33));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setContentAreaFilled(false);
            setFocusPainted(false);
            setBorderPainted(false);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.antialias(g);
            int w = getWidth(), h = getHeight();
            g.setColor(new Color(0x5D5D5D));
            g.fillOval(0, 0, w - 1, h - 1);
            g.setColor(new Color(0xB1B1B1));
            double cx = w / 2.0, cy = h / 2.0, ro = 7.5, ri = 5.7;
            java.awt.geom.Path2D.Double gear = new java.awt.geom.Path2D.Double();
            int teeth = 8;
            for (int i = 0; i < teeth; i++) {
                double step = Math.PI * 2 / teeth;
                double t0 = i * step, t1 = (i + 1) * step;
                double mid = (t0 + t1) / 2;
                double x0 = cx + Math.cos(t0) * ri, y0 = cy + Math.sin(t0) * ri;
                double x1 = cx + Math.cos(t0) * ro, y1 = cy + Math.sin(t0) * ro;
                double x2 = cx + Math.cos(t1) * ro, y2 = cy + Math.sin(t1) * ro;
                double x3 = cx + Math.cos(t1) * ri, y3 = cy + Math.sin(t1) * ri;
                gear.moveTo(x0, y0);
                gear.lineTo(x1, y1);
                gear.quadTo(cx + Math.cos(mid) * (ro + 1.3), cy + Math.sin(mid) * (ro + 1.3), x2, y2);
                gear.lineTo(x3, y3);
                gear.closePath();
            }
            g.fill(gear);
            g.fill(new java.awt.geom.Ellipse2D.Double(cx - ri, cy - ri, ri * 2, ri * 2));
            g.setColor(Theme.BG);
            g.fill(new java.awt.geom.Ellipse2D.Double(cx - 3.6, cy - 3.6, 7.2, 7.2));
            g.dispose();
        }
    }
}
