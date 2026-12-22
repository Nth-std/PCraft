package privacraft;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.*;
import java.awt.event.*;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;

/** Главное окно лаунчера. */
public final class LauncherFrame extends JFrame {

    private final Config cfg;
    private String profile;

    private final JTextField nickField = new JTextField();
    private final JLabel nickHint = new JLabel(" ");
    private OptionCard vanillaCard, fabricCard;
    private RoundButton playButton;
    private final FlatProgress progress = new FlatProgress();
    private final JLabel statusLabel = Theme.label("Готов к запуску", 12, Font.PLAIN, Theme.MUTED);
    private final JTextPane logArea = new JTextPane();
    private final JLabel javaLabel = Theme.label("Java: поиск…", 11, Font.PLAIN, Theme.MUTED);

    private volatile Process gameProcess;
    private volatile boolean busy;

    private final Game.Ui gameUi = new Game.Ui() {
        @Override public void log(String text) { appendLog(text, false); }

        @Override public void progress(int percent, String status) {
            SwingUtilities.invokeLater(() -> {
                progress.setValue(percent);
                if (status != null) statusLabel.setText(status);
            });
        }

        @Override public void gameLog(String line) { appendLog(line, true); }
    };

    public LauncherFrame() {
        super("PrivacyCraft — лаунчер Minecraft " + Game.MC_VERSION);
        cfg = Config.load();
        profile = Game.PROFILE_FABRIC.equals(cfg.profile) ? Game.PROFILE_FABRIC : Game.PROFILE_VANILLA;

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
        setSize(1020, 762);
        setMinimumSize(new Dimension(940, 720));
        setLocationRelativeTo(null);
        setVisible(true);

        nickField.setText(cfg.nickname);
        validateNickSilently();
        nickField.requestFocusInWindow();
        appendLog("Добро пожаловать! Это открытый лаунчер без телеметрии.", false);
        appendLog("Все файлы качаются только с официальных серверов Mojang и Fabric и проверяются по SHA-1.", false);
        appendLog("При первом запуске будет скачано около 800–900 МБ (клиент, библиотеки, ресурсы).", false);
        detectJavaAsync();
    }

    // ------------------------------------------------------------------ разметка

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BG);
        root.add(new Header(), BorderLayout.NORTH);
        root.add(buildContent(), BorderLayout.CENTER);
        root.add(buildFooter(), BorderLayout.SOUTH);
        setContentPane(root);

        getRootPane().registerKeyboardAction(e -> play(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    private JPanel buildContent() {
        JPanel content = new JPanel(new BorderLayout(20, 0));
        content.setBackground(Theme.BG);
        content.setBorder(new EmptyBorder(20, 24, 12, 24));

        // --- левая колонка: ник, версии, кнопка
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.setPreferredSize(new Dimension(400, 10));

        left.add(sectionLabel("Имя игрока"));
        left.add(Box.createVerticalStrut(8));
        nickField.setFont(Theme.font(Font.PLAIN, 16));
        nickField.setBackground(Theme.CARD2);
        nickField.setForeground(Theme.TEXT);
        nickField.setCaretColor(Theme.ACCENT);
        nickField.setSelectionColor(new Color(0x3A6B3C));
        nickField.setSelectedTextColor(Theme.TEXT);
        nickField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER, 1, true),
                new EmptyBorder(9, 12, 9, 12)));
        nickField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        nickField.setPreferredSize(new Dimension(10, 42));
        nickField.addActionListener(e -> play());
        nickField.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) {
                nickField.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(Theme.ACCENT, 1, true),
                        new EmptyBorder(9, 12, 9, 12)));
            }
            @Override public void focusLost(FocusEvent e) {
                nickField.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(Theme.BORDER, 1, true),
                        new EmptyBorder(9, 12, 9, 12)));
            }
        });
        nickField.getDocument().addDocumentListener(new SimpleDocListener(() -> {
            cfg.nickname = nickField.getText().trim();
            cfg.save();
            validateNickSilently();
        }));
        left.add(nickField);
        left.add(Box.createVerticalStrut(6));
        nickHint.setFont(Theme.font(Font.PLAIN, 11));
        nickHint.setForeground(Theme.MUTED);
        nickHint.setText("Так вас увидят на сервере · 3–16 символов: A–Z, 0–9, _");
        left.add(nickHint);
        left.add(Box.createVerticalStrut(20));

        left.add(sectionLabel("Версия игры"));
        left.add(Box.createVerticalStrut(8));

        vanillaCard = new OptionCard(Game.MC_VERSION + " · обычная", "Официальная версия Mojang (release)");
        vanillaCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        vanillaCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 70));
        vanillaCard.onClick(() -> selectProfile(Game.PROFILE_VANILLA));
        left.add(vanillaCard);
        left.add(Box.createVerticalStrut(10));

        fabricCard = new OptionCard(Game.MC_VERSION + " · Fabric", "Загрузчик модов Fabric · папка mods");
        fabricCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        fabricCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 70));
        fabricCard.onClick(() -> selectProfile(Game.PROFILE_FABRIC));
        left.add(fabricCard);
        left.add(Box.createVerticalStrut(20));

        playButton = new RoundButton("Играть", true);
        playButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        playButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        playButton.setPreferredSize(new Dimension(10, 54));
        playButton.setFont(Theme.font(Font.BOLD, 17));
        playButton.addActionListener(e -> play());
        left.add(playButton);
        left.add(Box.createVerticalStrut(12));

        progress.setAlignmentX(Component.LEFT_ALIGNMENT);
        progress.setMaximumSize(new Dimension(Integer.MAX_VALUE, 6));
        left.add(progress);
        left.add(Box.createVerticalStrut(8));
        statusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        left.add(statusLabel);
        left.add(Box.createVerticalGlue());

        JLabel mode = Theme.label("Режим входа: офлайн-ник (серверы с online-mode=false)", 11, Font.PLAIN, Theme.MUTED);
        mode.setAlignmentX(Component.LEFT_ALIGNMENT);
        left.add(mode);

        content.add(left, BorderLayout.WEST);
        content.add(buildLogPanel(), BorderLayout.CENTER);
        selectProfile(profile, false);
        return content;
    }

    private JPanel buildLogPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel title = Theme.label("Журнал", 14, Font.BOLD, Theme.TEXT);
        header.add(title, BorderLayout.WEST);

        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        tools.setOpaque(false);
        LinkButton openLogs = new LinkButton("Открыть логи");
        openLogs.addActionListener(e -> openFolder(Game.LOGS_DIR));
        LinkButton clear = new LinkButton("Очистить");
        clear.addActionListener(e -> { logArea.setText(""); appendLog("Журнал очищен.", false); });
        tools.add(openLogs);
        tools.add(clear);
        header.add(tools, BorderLayout.EAST);
        panel.add(header, BorderLayout.NORTH);

        logArea.setEditable(false);
        logArea.setBackground(Theme.LOG_BG);
        logArea.setForeground(Theme.LOG_TEXT);
        logArea.setFont(Theme.mono(11.5f));
        logArea.setBorder(new EmptyBorder(12, 14, 12, 10));
        logArea.setCaretColor(Theme.ACCENT);

        JScrollPane scroll = new JScrollPane(logArea,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER_SOFT, 1, true));
        scroll.getViewport().setBackground(Theme.LOG_BG);
        scroll.setBackground(Theme.LOG_BG);
        scroll.getVerticalScrollBar().setUI(new ThinScrollBarUI());
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(10, 10));
        scroll.getVerticalScrollBar().setUnitIncrement(28);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Theme.PANEL);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER_SOFT),
                new EmptyBorder(8, 16, 8, 20)));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        left.setOpaque(false);
        LinkButton settings = new LinkButton("Настройки");
        settings.addActionListener(e -> new SettingsDialog(this, cfg, this::afterSettings));
        LinkButton folder = new LinkButton("Папка игры");
        folder.addActionListener(e -> openFolder(Game.GAME_DIR));
        LinkButton privacy = new LinkButton("Приватность");
        privacy.addActionListener(e -> showPrivacy());
        LinkButton about = new LinkButton("О лаунчере");
        about.addActionListener(e -> showAbout());
        left.add(settings);
        left.add(folder);
        left.add(privacy);
        left.add(about);
        footer.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        right.add(javaLabel);
        JLabel version = Theme.label("v" + Game.LAUNCHER_VERSION, 11, Font.PLAIN, new Color(0x6A7385));
        right.add(version);
        footer.add(right, BorderLayout.EAST);
        return footer;
    }

    private JLabel sectionLabel(String text) {
        JLabel l = Theme.label(text, 12, Font.BOLD, Theme.MUTED);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    // ------------------------------------------------------------------- логика

    private void selectProfile(String p) {
        selectProfile(p, true);
    }

    private void selectProfile(String p, boolean remember) {
        profile = Game.PROFILE_FABRIC.equals(p) ? Game.PROFILE_FABRIC : Game.PROFILE_VANILLA;
        if (vanillaCard != null) vanillaCard.setSelected(Game.PROFILE_VANILLA.equals(profile));
        if (fabricCard != null) fabricCard.setSelected(Game.PROFILE_FABRIC.equals(profile));
        if (remember) {
            cfg.profile = profile;
            cfg.save();
        }
    }

    private void validateNickSilently() {
        String n = nickField.getText().trim();
        if (n.isEmpty()) {
            nickHint.setForeground(Theme.MUTED);
            nickHint.setText("Так вас увидят на сервере · 3–16 символов: A–Z, 0–9, _");
        } else if (!Game.isValidNickname(n)) {
            nickHint.setForeground(Theme.DANGER);
            nickHint.setText("Недопустимый ник: 3–16 символов, только A–Z, 0–9 и _");
        } else {
            nickHint.setForeground(Theme.MUTED);
            nickHint.setText("Так вас увидят на сервере · офлайн-режим");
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
        cfg.nickname = nick;
        cfg.profile = profile;
        cfg.save();

        busy = true;
        setControlsEnabled(false);
        progress.setValue(0);
        logArea.setText("");
        appendLog("=== Запуск " + Game.profileName(profile) + " · игрок " + nick + " ===", false);

        new Thread(() -> {
            try {
                Game.Plan plan = Game.prepare(profile, cfg, gameUi);
                Process p = Game.launch(plan, gameUi);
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
                    appendLog("=== Игра завершилась (код " + code + ") ===", false);
                    if (code != 0) {
                        appendLog("Если игра не запустилась, посмотрите подробности в ~/.privacraft/logs", false);
                    }
                });
            } catch (Exception ex) {
                String msg = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    setControlsEnabled(true);
                    progress.setValue(0);
                    statusLabel.setText("Ошибка запуска");
                    appendLog("ОШИБКА: " + msg, false);
                    Dialogs.error(LauncherFrame.this, "Не удалось запустить игру",
                            msg + "\n\nПодробный журнал: ~/.privacraft/logs");
                });
            }
        }, "launch").start();
    }

    private void setControlsEnabled(boolean enabled) {
        playButton.setEnabled(enabled);
        playButton.setText(enabled ? "Играть" : "Запуск…");
        vanillaCard.setEnabled(enabled);
        fabricCard.setEnabled(enabled);
        nickField.setEnabled(enabled);
    }

    private void afterSettings() {
        appendLog("Настройки сохранены.", false);
        detectJavaAsync();
    }

    private void detectJavaAsync() {
        new Thread(() -> {
            JavaFinder.Found f = JavaFinder.find(cfg.javaPath, 21);
            SwingUtilities.invokeLater(() -> {
                if (f == null) {
                    javaLabel.setForeground(Theme.DANGER);
                    javaLabel.setText("Java 21 не найдена");
                    javaLabel.setToolTipText("Установите Temurin 21 с adoptium.net или укажите путь в настройках");
                } else {
                    javaLabel.setForeground(Theme.MUTED);
                    javaLabel.setText("Java " + f.version);
                    javaLabel.setToolTipText(f.path);
                }
            });
        }, "java-detect").start();
    }

    private void appendLog(String text, boolean game) {
        SwingUtilities.invokeLater(() -> {
            StyledDocument doc = logArea.getStyledDocument();
            String line = game ? text : "[" + time() + "] " + text;
            SimpleAttributeSet st = new SimpleAttributeSet();
            StyleConstants.setForeground(st, lineColor(line, game));
            if (line.startsWith("===")) StyleConstants.setBold(st, true);
            try {
                doc.insertString(doc.getLength(), line + "\n", st);
            } catch (Exception ignored) {}
            if (doc.getLength() > 300_000) {
                try {
                    doc.remove(0, 150_000);
                } catch (Exception ignored) {}
            }
            logArea.setCaretPosition(doc.getLength());
        });
    }

    /** Цвет строки журнала: ошибки — красным, предупреждения — янтарным, шапки — акцентом. */
    private static Color lineColor(String line, boolean game) {
        if (line.startsWith("===")) return Theme.LOG_ACCENT;
        if (!game) return Theme.LOG_MUTED;
        if (line.contains("ERROR") || line.contains("FATAL")) return Theme.DANGER;
        if (line.contains("WARN")) return Theme.WARN;
        return Theme.LOG_TEXT;
    }

    private static String time() {
        return new java.text.SimpleDateFormat("HH:mm:ss").format(new java.util.Date());
    }

    private void openFolder(java.nio.file.Path path) {
        try {
            Files.createDirectories(path);
            Desktop.getDesktop().open(path.toFile());
        } catch (Exception e) {
            Dialogs.error(this, "Папка", "Не удалось открыть папку:\n" + path);
        }
    }

    private void onClose() {
        if (gameProcess != null && gameProcess.isAlive()) {
            boolean ok = Dialogs.confirm(this, "Закрыть лаунчер?",
                    "Игра всё ещё работает.\n\nЗакрыть лаунчер? Игра продолжит работать, но лаунчер больше не будет получать её журнал.");
            if (!ok) return;
        }
        dispose();
        System.exit(0);
    }

    private void showPrivacy() {
        Dialogs.info(this, "Приватность",
                "Лаунчер обращается только к официальным серверам и только обычными HTTPS-запросами:\n\n"
                        + "• piston-meta.mojang.com — описание версии 1.21.1\n"
                        + "• piston-data.mojang.com, libraries.minecraft.net — клиент и библиотеки\n"
                        + "• resources.download.minecraft.net — ресурсы игры\n"
                        + "• meta.fabricmc.net, maven.fabricmc.net — только для профиля Fabric\n"
                        + "• api.adoptium.net — только если вы сами решите скачать Java\n\n"
                        + "Все скачанные файлы сверяются по SHA-1 из этих же официальных манифестов.\n\n"
                        + "Лаунчер не отправляет никакой статистики, не содержит рекламы, не читает ваши файлы "
                        + "за пределами ~/.privacraft и не требует аккаунта: вход по нику (офлайн-режим).\n\n"
                        + "Подходит для серверов с online-mode=false, например Aternos с включённым "
                        + "«Пиратским режимом». Для серверов с online-mode=true нужен лицензионный вход Microsoft, "
                        + "которого здесь нет.");
    }

    private void showAbout() {
        Dialogs.info(this, "О лаунчере",
                "PrivacyCraft " + Game.LAUNCHER_VERSION + "\n"
                        + "Открытый лаунчер для Minecraft " + Game.MC_VERSION + " и " + Game.MC_VERSION + " Fabric.\n\n"
                        + "Собран на Java, без сторонних сервисов и телеметрии.\n"
                        + "Игровые файлы принадлежат Mojang/Microsoft и FabricMC.\n"
                        + "Лаунчер не связан с Mojang, Microsoft, Aternos или Legacy Launcher.\n\n"
                        + "Данные хранятся в ~/.privacraft\n"
                        + "Играть в офлайн-режиме можно только там, где это разрешает владелец сервера.");
    }

    /** Тёмное текстовое поле в стиле лаунчера. */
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

    static Image loadImage(String resource) {
        try (InputStream in = LauncherFrame.class.getResourceAsStream(resource)) {
            if (in == null) return null;
            byte[] data = in.readAllBytes();
            return new ImageIcon(data).getImage();
        } catch (Exception e) {
            return null;
        }
    }

    /** Слушатель изменений текста без лишнего кода. */
    static final class SimpleDocListener implements javax.swing.event.DocumentListener {
        private final Runnable onChange;

        SimpleDocListener(Runnable onChange) { this.onChange = onChange; }

        @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { onChange.run(); }
        @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { onChange.run(); }
        @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { onChange.run(); }
    }

    // -------------------------------------------------------------------- шапка

    private final class Header extends JComponent {
        private final Image logo = loadImage("/privacraft/icon.png");
        private float pulse;
        private final javax.swing.Timer pulseTimer = new javax.swing.Timer(50, e -> {
            pulse += 0.07f;
            if (pulse > Math.PI * 2) pulse -= Math.PI * 2;
            repaint();
        });

        Header() {
            setPreferredSize(new Dimension(10, 96));
            pulseTimer.start();
        }

        @Override
        public void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.antialias(g);
            int w = getWidth(), h = getHeight();

            g.setPaint(new GradientPaint(0, 0, Theme.PANEL, 0, h, Theme.BG));
            g.fillRect(0, 0, w, h);

            // мягкие зелёные свечения по краям
            g.setPaint(new RadialGradientPaint(new java.awt.geom.Point2D.Float(w * 0.92f, -30f), 300f,
                    new float[]{0f, 1f},
                    new Color[]{Theme.alpha(Theme.ACCENT, 36), Theme.alpha(Theme.ACCENT, 0)}));
            g.fillRect(0, 0, w, h);
            g.setPaint(new RadialGradientPaint(new java.awt.geom.Point2D.Float(-40f, h + 20f), 260f,
                    new float[]{0f, 1f},
                    new Color[]{Theme.alpha(Theme.ACCENT, 24), Theme.alpha(Theme.ACCENT, 0)}));
            g.fillRect(0, 0, w, h);

            // логотип со свечением и тонким акцентным кольцом
            int s = 56, lx = 26, ly = (h - s) / 2 - 2;
            int glow = s / 3;
            g.setPaint(new RadialGradientPaint(new java.awt.geom.Point2D.Float(lx + s / 2f, ly + s / 2f), s * 1.15f,
                    new float[]{0f, 1f},
                    new Color[]{Theme.alpha(Theme.ACCENT, 44), Theme.alpha(Theme.ACCENT, 0)}));
            g.fillOval(lx - glow, ly - glow, s + glow * 2, s + glow * 2);
            java.awt.Shape oldClip = g.getClip();
            g.setClip(new java.awt.geom.RoundRectangle2D.Double(lx, ly, s, s, 18, 18));
            if (logo != null) {
                g.drawImage(logo, lx, ly, s, s, null);
            } else {
                g.setColor(new Color(0x1F3A22));
                g.fillRoundRect(lx, ly, s, s, 18, 18);
                g.setColor(Theme.ACCENT);
                g.setFont(Theme.font(Font.BOLD, 22));
                g.drawString("PC", lx + 11, ly + 36);
            }
            g.setClip(oldClip);
            g.setColor(Theme.alpha(Theme.ACCENT, 90));
            g.drawRoundRect(lx, ly, s, s, 18, 18);

            g.setColor(Theme.TEXT);
            g.setFont(Theme.fontDisplay(26));
            g.drawString("PrivacyCraft", lx + s + 18, ly + 26);

            g.setColor(Theme.MUTED);
            g.setFont(Theme.fontMedium(12));
            g.drawString("Minecraft " + Game.MC_VERSION + "  ·  " + Game.MC_VERSION
                    + " Fabric  ·  без телеметрии и рекламы", lx + s + 19, ly + 46);

            // правый бейдж с пульсирующей точкой
            String badge = "офлайн · открытый код";
            g.setFont(Theme.fontMedium(11));
            FontMetrics fm = g.getFontMetrics();
            int bw = fm.stringWidth(badge) + 26, bh = 24;
            int bx = w - bw - 26, by = (h - bh) / 2;
            g.setColor(new Color(0x16261A));
            g.fillRoundRect(bx, by, bw, bh, bh, bh);
            g.setColor(Theme.alpha(Theme.ACCENT, 70));
            g.drawRoundRect(bx, by, bw, bh, bh, bh);
            int dotR = 2 + Math.round((float) Math.abs(Math.sin(pulse)));
            g.setColor(Theme.ACCENT);
            g.fillOval(bx + 10 - dotR, by + bh / 2 - dotR, dotR * 2, dotR * 2);
            g.setColor(new Color(0x9FD8A0));
            g.drawString(badge, bx + 19, by + bh / 2 + fm.getAscent() / 2 - 2);

            // акцентная линия снизу: тает к краям
            g.setPaint(new GradientPaint(0, h - 2, Theme.alpha(Theme.ACCENT, 0),
                    w * 0.45f, h - 2, Theme.alpha(Theme.ACCENT, 130), true));
            g.fillRect(0, h - 2, w, 2);

            g.dispose();
        }
    }
}
