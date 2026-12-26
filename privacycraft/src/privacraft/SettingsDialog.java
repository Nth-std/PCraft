package privacraft;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** Окно настроек: память, Java, дополнительные аргументы. */
final class SettingsDialog extends JDialog {

    private final Config cfg;
    private final Runnable onDone;

    private int memoryMb;
    private String javaPath;
    private boolean minimize;
    private String extraArgs;

    private final List<PillButton> pills = new ArrayList<>();
    private final int[] pillValues = {0, 2048, 3072, 4096, 6144, 8192, 12288, 16384};
    private final String[] pillLabels = {"Авто", "2", "3", "4", "6", "8", "12", "16"};

    private final JLabel javaStatus = new JLabel(" ");
    private final JLabel memoryHint = Theme.label(" ", 11, Font.PLAIN, Theme.MUTED);
    private final JTextField extraField;

    SettingsDialog(Window owner, Config cfg, Runnable onDone) {
        super(owner, "Настройки", Dialog.ModalityType.APPLICATION_MODAL);
        this.cfg = cfg;
        this.onDone = onDone;
        this.memoryMb = cfg.memoryMb;
        this.javaPath = cfg.javaPath;
        this.minimize = cfg.minimizeOnLaunch;
        this.extraArgs = cfg.extraArgs;

        JPanel root = new JPanel();
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBackground(Theme.PANEL);
        root.setBorder(new EmptyBorder(22, 26, 20, 26));

        JLabel title = Theme.label("Настройки", 19, Font.BOLD, Theme.TEXT);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(title);
        root.add(Box.createVerticalStrut(4));
        JLabel sub = Theme.label("Хранятся в ~/.privacraft/config.json", 11, Font.PLAIN, Theme.MUTED);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(sub);
        root.add(Box.createVerticalStrut(20));

        // ---- память
        root.add(section("Память для игры"));
        root.add(Box.createVerticalStrut(8));
        JPanel memory = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        memory.setOpaque(false);
        memory.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (int i = 0; i < pillValues.length; i++) {
            final int value = pillValues[i];
            PillButton pill = new PillButton(pillLabels[i]);
            pill.onClick(() -> {
                memoryMb = value;
                refreshPills();
            });
            pills.add(pill);
            memory.add(pill);
        }
        root.add(memory);
        root.add(Box.createVerticalStrut(6));
        memoryHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(memoryHint);
        root.add(Box.createVerticalStrut(20));

        // ---- Java
        root.add(section("Java для игры"));
        root.add(Box.createVerticalStrut(8));
        javaStatus.setFont(Theme.font(Font.PLAIN, 12));
        javaStatus.setForeground(Theme.MUTED);
        javaStatus.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(javaStatus);
        root.add(Box.createVerticalStrut(8));

        JPanel javaButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        javaButtons.setOpaque(false);
        javaButtons.setAlignmentX(Component.LEFT_ALIGNMENT);
        RoundButton auto = new RoundButton("Найти автоматически", false);
        auto.setPreferredSize(new Dimension(190, 36));
        auto.addActionListener(e -> {
            javaPath = "";
            refreshJava();
        });
        RoundButton choose = new RoundButton("Указать путь…", false);
        choose.setPreferredSize(new Dimension(150, 36));
        choose.addActionListener(e -> chooseJava());
        javaButtons.add(auto);
        javaButtons.add(choose);
        root.add(javaButtons);
        root.add(Box.createVerticalStrut(20));

        // ---- поведение
        root.add(section("Поведение"));
        root.add(Box.createVerticalStrut(6));
        ToggleRow minimizeRow = new ToggleRow("Сворачивать лаунчер после запуска игры");
        minimizeRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        minimizeRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        minimizeRow.setOn(minimize);
        minimizeRow.onClick(() -> {
            minimize = !minimize;
            minimizeRow.setOn(minimize);
        });
        root.add(minimizeRow);
        root.add(Box.createVerticalStrut(14));

        JLabel extraLabel = section("Дополнительные аргументы JVM (необязательно)");
        extraLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(extraLabel);
        root.add(Box.createVerticalStrut(8));
        extraField = LauncherFrame.textField(extraArgs);
        extraField.setToolTipText("Например: -XX:+UseG1GC или -Dfile.encoding=UTF-8");
        extraField.setAlignmentX(Component.LEFT_ALIGNMENT);
        extraField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        extraField.setPreferredSize(new Dimension(10, 38));
        root.add(extraField);
        root.add(Box.createVerticalStrut(8));
        JLabel extraHint = Theme.label("Эти аргументы добавляются к запуску игры. Ничего не обязательно.", 11, Font.PLAIN, Theme.MUTED);
        extraHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(extraHint);
        root.add(Box.createVerticalStrut(24));

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        bottom.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottom.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));

        LinkButton openFolder = new LinkButton("Открыть папку данных");
        openFolder.addActionListener(e -> {
            try {
                Files.createDirectories(Game.ROOT);
                Desktop.getDesktop().open(Game.ROOT.toFile());
            } catch (Exception ignored) {}
        });
        bottom.add(openFolder, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        RoundButton cancel = new RoundButton("Отмена", false);
        cancel.setPreferredSize(new Dimension(110, 40));
        cancel.addActionListener(e -> close());
        RoundButton done = new RoundButton("Сохранить", true);
        done.setPreferredSize(new Dimension(160, 40));
        done.addActionListener(e -> save());
        right.add(cancel);
        right.add(done);
        bottom.add(right, BorderLayout.EAST);
        root.add(bottom);

        setContentPane(root);
        refreshPills();
        refreshJava();
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
        setVisible(true);
    }

    private JLabel section(String text) {
        return Theme.label(text, 12, Font.BOLD, Theme.MUTED);
    }

    private void refreshPills() {
        for (int i = 0; i < pills.size(); i++) {
            pills.get(i).setSelected(pillValues[i] == memoryMb);
        }
        int auto = Game.defaultMemoryMb();
        if (memoryMb == 0) {
            memoryHint.setText("Автоматически: " + auto + " МБ — разумно для этой машины");
        } else if (memoryMb < 2048) {
            memoryHint.setText("Мало памяти: игра может не запуститься");
        } else if (memoryMb > 8192) {
            memoryHint.setText("Много памяти: имеет смысл только в тяжёлых сборках");
        } else {
            memoryHint.setText("Выделено: " + memoryMb + " МБ");
        }
    }

    private void refreshJava() {
        javaStatus.setForeground(Theme.MUTED);
        javaStatus.setText("Ищу Java 21+…");
        String hint = javaPath;
        new Thread(() -> {
            JavaFinder.Found found = JavaFinder.find(hint, 21);
            SwingUtilities.invokeLater(() -> {
                if (found == null) {
                    javaStatus.setForeground(Theme.DANGER);
                    javaStatus.setText("Java 21 не найдена — установите Temurin 21 с adoptium.net");
                } else {
                    javaStatus.setForeground(new Color(0xA5D6A7));
                    String shown = found.path;
                    if (shown.length() > 70) shown = "…" + shown.substring(shown.length() - 69);
                    javaStatus.setText("Java " + found.version + " · " + shown);
                    javaStatus.setToolTipText(found.path);
                }
            });
        }, "settings-java").start();
    }

    private void chooseJava() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Выберите исполняемый файл java");
        chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        try {
            Path dir = Paths.get("/Library/Java/JavaVirtualMachines");
            if (Files.isDirectory(dir)) chooser.setCurrentDirectory(dir.toFile());
        } catch (Exception ignored) {}
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        String path = chooser.getSelectedFile().getAbsolutePath();
        if (path.endsWith("java") || path.endsWith("java.exe")) {
            javaPath = path;
            refreshJava();
        } else {
            Dialogs.error(this, "Нужен файл java",
                    "Выберите файл java (или java.exe) из папки bin выбранной Java.\n\n"
                            + "Например: .../Contents/Home/bin/java");
        }
    }

    private void save() {
        cfg.memoryMb = memoryMb;
        cfg.javaPath = javaPath;
        cfg.minimizeOnLaunch = minimize;
        cfg.extraArgs = extraField.getText().trim();
        cfg.save();
        close();
        if (onDone != null) onDone.run();
    }

    /** Закрывает диалог и возвращает фокус окну лаунчера. */
    private void close() {
        dispose();
        Window w = getOwner();
        if (w != null) w.toFront();
    }
}
