package privacraft;

import javax.swing.*;
import java.util.List;

/** Точка входа. */
public final class Main {

    private Main() {}

    public static void main(String[] args) {
        try {
            System.setOut(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out),
                    true, java.nio.charset.StandardCharsets.UTF_8));
            System.setErr(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err),
                    true, java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ignored) {}

        System.setProperty("apple.awt.application.name", "PrivacyCraft");
        System.setProperty("apple.laf.useScreenMenuBar", "false");

        // Выбор версии из UI: --version <id> действует во всех режимах.
        for (int i = 0; i + 1 < args.length; i++) {
            if ("--version".equals(args[i]) && !args[i + 1].isBlank()) {
                Game.MC_VERSION = args[i + 1].trim();
                break;
            }
        }

        if (args.length > 0 && "--selftest".equals(args[0])) {
            selftest(args.length > 1 ? args[1] : Game.PROFILE_VANILLA);
            return;
        }
        if (args.length > 0 && "--launchtest".equals(args[0])) {
            launchtest(args.length > 1 ? args[1] : Game.PROFILE_VANILLA);
            return;
        }
        if (args.length > 0 && "--print-plan".equals(args[0])) {
            printPlan(args.length > 1 ? args[1] : Game.PROFILE_VANILLA);
            return;
        }

        if (args.length > 0 && "--headless".equals(args[0])) {
            headless(args.length > 1 ? args[1] : Game.PROFILE_FABRIC);
            return;
        }
        if (System.getenv("PCRAFT_RENDER") != null) {
            // Оффскрин-рендер окна в PNG: без показа окна и без EDT-очереди.
            new LauncherFrame();
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            } catch (Exception ignored) {}
            new LauncherFrame();
        });
    }

    private static Game.Ui consoleUi() {
        return new Game.Ui() {
            @Override public void log(String text) { System.out.println(text); }
            @Override public void progress(int percent, String status) {
                System.out.println("[" + percent + "%] " + status);
            }
            @Override public void gameLog(String line) { System.out.println("GAME | " + line); }
        };
    }

    /** Headless-режим для нативной Swift-оболочки PCraft: маш.читаемый прогресс в stdout. */
    private static void headless(String profile) {
        Config cfg = Config.load();
        if (!Game.isValidNickname(cfg.nickname)) {
            System.out.println("PC_ERROR Некорректный ник (3–16 символов: A–Z, 0–9, _)");
            System.exit(2);
            return;
        }
        Game.Ui ui = new Game.Ui() {
            @Override public void log(String text) {}
            @Override public void gameLog(String line) {}
            @Override public void progress(int percent, String status) {
                System.out.println("PC_PROGRESS " + percent + " " + (status == null ? "" : status));
            }
        };
        try {
            if ("rust-prepare".equals(profile)) {
                Horizon.prepare(ui, cfg);
                System.out.println("PC_PREPARED");
                return;
            }
            Game.Plan plan = Game.prepare(profile, cfg, ui);
            Process p = Game.launch(plan, ui);
            System.out.println("PC_LAUNCHED");
            int code = p.waitFor();
            System.out.println("PC_EXIT " + code);
            System.exit(code == 0 ? 0 : code);
        } catch (Exception e) {
            String msg = e.getMessage() == null ? e.toString() : e.getMessage();
            System.out.println("PC_ERROR " + msg.replaceAll("[\\r\\n]+", " "));
            System.exit(1);
        }
    }

    /** Проверка загрузки без запуска игры. */
    private static void selftest(String profile) {
        Config cfg = Config.load();
        if (!Game.isValidNickname(cfg.nickname)) cfg.nickname = "TestPlayer";
        try {
            long t0 = System.currentTimeMillis();
            Game.Plan plan = Game.prepare(profile, cfg, consoleUi());
            System.out.println("PREPARE_OK " + profile + " in " + (System.currentTimeMillis() - t0) + " ms");
            System.out.println("COMMAND: " + String.join(" ", plan.command));
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void printPlan(String profile) {
        try {
            Config cfg = Config.load();
            if (!Game.isValidNickname(cfg.nickname)) cfg.nickname = "TestPlayer";
            Game.Plan plan = Game.prepare(profile, cfg, new Game.Ui() {
                @Override public void log(String text) {}
            });
            for (String a : plan.command) System.out.println(a);
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    /** Запуск игры для интеграционного теста (используется под Xvfb в песочнице). */
    private static void launchtest(String profile) {
        Config cfg = Config.load();
        if (!Game.isValidNickname(cfg.nickname)) cfg.nickname = "TestPlayer";
        try {
            Game.Plan plan = Game.prepare(profile, cfg, consoleUi());
            Process p = Game.launch(plan, consoleUi());
            long deadline = System.currentTimeMillis() + 180_000;
            while (p.isAlive() && System.currentTimeMillis() < deadline) {
                Thread.sleep(1000);
            }
            if (p.isAlive()) {
                System.out.println("LAUNCHTEST_TIMEOUT — процесс жив после 180 с");
                p.destroyForcibly();
                System.exit(2);
            }
            System.out.println("LAUNCHTEST_EXIT_CODE=" + p.exitValue());
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }
}
