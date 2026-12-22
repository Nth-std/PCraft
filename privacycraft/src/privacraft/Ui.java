package privacraft;

import javax.swing.*;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.io.InputStream;

/** Палитра, шрифты и собственные UI-компоненты лаунчера. */
final class Theme {
    // --- поверхности (от тёмного фона к светлым карточкам) ---
    static final Color BG = new Color(0x0B0E14);
    static final Color PANEL = new Color(0x10141B);
    static final Color CARD = new Color(0x151A23);
    static final Color CARD2 = new Color(0x1B212C);
    static final Color CARD_HOVER = new Color(0x232B38);
    static final Color BORDER = new Color(0x2B3444);
    static final Color BORDER_SOFT = new Color(0x212936);
    // --- акцент: зелёный Minecraft ---
    static final Color ACCENT = new Color(0x55C95A);
    static final Color ACCENT_LIGHT = new Color(0x6FE373);
    static final Color ACCENT_DARK = new Color(0x3FA94B);
    static final Color ACCENT_HOVER = new Color(0x67D96B);
    static final Color ACCENT_PRESS = new Color(0x47AE4D);
    static final Color ACCENT_SOFT = new Color(0x1D2F20);
    static final Color ON_ACCENT = new Color(0x07130A);
    // --- текст и состояния ---
    static final Color TEXT = new Color(0xEDF1F7);
    static final Color MUTED = new Color(0x8E99AE);
    static final Color DANGER = new Color(0xF27C7C);
    static final Color WARN = new Color(0xE7BC5E);
    // --- журнал ---
    static final Color LOG_BG = new Color(0x0A0D12);
    static final Color LOG_TEXT = new Color(0xAEB8C6);
    static final Color LOG_MUTED = new Color(0x78829A);
    static final Color LOG_ACCENT = new Color(0x7BDD80);

    private static final Font F_REG = load("/privacraft/fonts/Inter-Regular.ttf");
    private static final Font F_MED = load("/privacraft/fonts/Inter-Medium.ttf");
    private static final Font F_SEMI = load("/privacraft/fonts/Inter-SemiBold.ttf");
    private static final Font F_BOLD = load("/privacraft/fonts/Inter-Bold.ttf");
    private static final Font F_DISPLAY = load("/privacraft/fonts/InterDisplay-SemiBold.ttf");
    private static final boolean CUSTOM = F_REG != null && F_SEMI != null && F_BOLD != null;

    private Theme() {}

    private static Font load(String resource) {
        try (InputStream in = Theme.class.getResourceAsStream(resource)) {
            if (in == null) return null;
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception e) {
            return null;
        }
    }

    /** Обычный/жирный шрифт заданного размера (Inter, при неудаче — системный). */
    static Font font(int style, float size) {
        if (CUSTOM) {
            Font base = (style & Font.BOLD) != 0 ? F_BOLD : F_REG;
            return base.deriveFont(style & Font.ITALIC, size);
        }
        return new Font(Font.SANS_SERIF, style, Math.round(size));
    }

    /** Среднее начертание (подписи, хинты). */
    static Font fontMedium(float size) {
        return CUSTOM ? F_MED.deriveFont(size) : new Font(Font.SANS_SERIF, Font.PLAIN, Math.round(size));
    }

    /** Крупный заголовок (шапка лаунчера). */
    static Font fontDisplay(float size) {
        return CUSTOM ? F_DISPLAY.deriveFont(size) : new Font(Font.SANS_SERIF, Font.BOLD, Math.round(size));
    }

    static Font mono(float size) {
        return new Font(Font.MONOSPACED, Font.PLAIN, Math.round(size));
    }

    static void antialias(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    static JLabel label(String text, float size, int style, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font(style, size));
        l.setForeground(color);
        return l;
    }

    /** Плавное приближение значения к цели (для анимаций наведения). */
    static float approach(float current, float target) {
        if (Math.abs(target - current) < 0.01f) return target;
        return current + (target - current) * 0.22f;
    }

    static Color mix(Color a, Color b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round(a.getRed() + (b.getRed() - a.getRed()) * t);
        int gg = Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t);
        int bl = Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t);
        return new Color(r, gg, bl);
    }

    static Color alpha(Color c, int a) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), a); }
}

/** Тонкий драйвер анимации на Swing Timer (шаг возвращает «ещё идёт»). */
final class Anim {
    private final Timer timer;

    Anim(java.util.function.BooleanSupplier step) {
        timer = new Timer(16, null);
        timer.addActionListener(e -> { if (!step.getAsBoolean()) timer.stop(); });
        timer.setRepeats(true);
    }

    void kick() { if (!timer.isRunning()) timer.start(); }

    void stop() { timer.stop(); }
}

/** Кнопка с полностью собственной отрисовкой: градиент, подсветка, мягкое нажатие. */
class RoundButton extends JButton {
    private final boolean primary;
    private float hoverV, pressV;
    private final Anim anim;

    RoundButton(String text, boolean primary) {
        super(text);
        this.primary = primary;
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setFont(Theme.font(Font.BOLD, 14));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setRolloverEnabled(true);
        anim = new Anim(() -> {
            float target = getModel().isPressed() ? 1f : getModel().isRollover() ? 0.55f : 0f;
            hoverV = Theme.approach(hoverV, target);
            pressV = Theme.approach(pressV, getModel().isPressed() ? 1f : 0f);
            repaint();
            return hoverV != target || pressV != (getModel().isPressed() ? 1f : 0f);
        });
        addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { anim.kick(); }
            @Override public void mouseExited(MouseEvent e) { anim.kick(); }
            @Override public void mousePressed(MouseEvent e) { anim.kick(); }
            @Override public void mouseReleased(MouseEvent e) { anim.kick(); }
        });
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        Theme.antialias(g);
        int w = getWidth(), h = getHeight(), r = 14;
        boolean hot = getModel().isRollover() && isEnabled();

        if (primary && isEnabled()) {
            g.setPaint(new GradientPaint(0, 0, Theme.ACCENT_LIGHT, 0, h, Theme.ACCENT_DARK));
        } else if (primary) {
            g.setColor(new Color(0x2A3140));
        } else {
            g.setColor(Theme.mix(Theme.CARD2, Theme.CARD_HOVER, hoverV));
        }
        g.fillRoundRect(0, 0, w, h, r, r);

        if (primary && isEnabled()) {
            // верхняя светлая кромка и лёгкое свечение по контуру
            g.setColor(new Color(255, 255, 255, 42));
            g.drawRoundRect(1, 1, w - 3, h / 2, r - 2, r - 2);
            g.setColor(Theme.alpha(new Color(0x000000), 34));
            g.drawRoundRect(0, 0, w - 1, h - 1, r, r);
        } else if (!primary) {
            g.setColor(Theme.mix(Theme.BORDER, Theme.ACCENT, hot ? 0.25f : 0f));
            g.drawRoundRect(0, 0, w - 1, h - 1, r, r);
        }

        // слои наведения/нажатия
        if (hoverV > 0 && isEnabled()) {
            g.setColor(hot ? Theme.alpha(new Color(0xFFFFFF), Math.round(hoverV * 46)) : Theme.alpha(new Color(0xFFFFFF), 0));
            g.fillRoundRect(0, 0, w, h, r, r);
        }
        if (pressV > 0 && isEnabled()) {
            g.setColor(Theme.alpha(new Color(0x000000), Math.round(pressV * 52)));
            g.fillRoundRect(0, 0, w, h, r, r);
        }

        String text = getText();
        FontMetrics fm = g.getFontMetrics(getFont());
        int tw = fm.stringWidth(text);
        int iconW = primary && isEnabled() ? 19 : 0;
        int x = (w - (tw + iconW)) / 2;
        int y = (h + fm.getAscent() - fm.getDescent()) / 2;
        g.setColor(!isEnabled() ? Theme.MUTED : primary ? Theme.ON_ACCENT : Theme.TEXT);

        if (iconW > 0) {
            int cy = h / 2;
            Path2D.Double tri = new Path2D.Double();
            tri.moveTo(x, cy - 6.5);
            tri.lineTo(x + 11, cy);
            tri.lineTo(x, cy + 6.5);
            tri.closePath();
            g.fill(tri);
        }
        g.drawString(text, x + iconW, y);
        g.dispose();
    }
}

/** Карточка выбора версии: плавное наведение, аккуратная галочка вместо «радио». */
class OptionCard extends JComponent {
    private final String title, subtitle;
    private boolean selected;
    private float hoverV, checkV;
    private final Anim anim;
    private Runnable action;

    OptionCard(String title, String subtitle) {
        this.title = title;
        this.subtitle = subtitle;
        setPreferredSize(new Dimension(10, 70));
        setMinimumSize(new Dimension(10, 70));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        anim = new Anim(() -> {
            boolean busy = false;
            float th = selected ? 1f : 0f;
            checkV = Theme.approach(checkV, th);
            if (checkV != th) busy = true;
            java.awt.Point mp = getMousePosition();
            hoverV = Theme.approach(hoverV, mp != null && contains(mp) ? 1f : 0f);
            if (hoverV != 0f && hoverV != 1f) busy = true;
            repaint();
            return busy;
        });
        addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (action != null && SwingUtilities.isLeftMouseButton(e)) action.run();
            }
            @Override public void mouseEntered(MouseEvent e) { anim.kick(); }
            @Override public void mouseExited(MouseEvent e) { anim.kick(); }
        });
    }

    void onClick(Runnable r) { action = r; }

    void setSelected(boolean s) {
        if (selected != s) { selected = s; anim.kick(); }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        Theme.antialias(g);
        int w = getWidth(), h = getHeight(), r = 16;

        if (selected) {
            g.setPaint(new GradientPaint(0, 0, Theme.ACCENT_SOFT, 0, h, Theme.mix(Theme.ACCENT_SOFT, Theme.CARD, 0.45f)));
        } else {
            g.setColor(Theme.mix(Theme.CARD, Theme.CARD_HOVER, hoverV));
        }
        g.fillRoundRect(0, 0, w, h, r, r);

        if (selected) {
            g.setColor(Theme.ACCENT);
            g.setStroke(new BasicStroke(1.6f));
        } else {
            g.setColor(Theme.mix(Theme.BORDER_SOFT, Theme.BORDER, hoverV));
            g.setStroke(new BasicStroke(1f));
        }
        g.drawRoundRect(1, 1, w - 3, h - 3, r - 1, r - 1);

        g.setColor(selected ? Theme.TEXT : Theme.mix(Theme.TEXT, Theme.MUTED, hoverV * 0.3f));
        g.setFont(Theme.font(Font.BOLD, 15));
        g.drawString(title, 18, h / 2 - 4);

        g.setColor(selected ? Theme.mix(Theme.MUTED, Theme.LOG_ACCENT, 0.35f) : Theme.MUTED);
        g.setFont(Theme.font(Font.PLAIN, 12));
        g.drawString(subtitle, 18, h / 2 + 16);

        // галочка в кружке справа
        float cx = w - 28f, cy = h / 2f;
        float cr = 10f + 2f * checkV;
        if (checkV > 0.02f) {
            g.setColor(Theme.ACCENT);
            g.fillOval(Math.round(cx - cr), Math.round(cy - cr), Math.round(cr * 2), Math.round(cr * 2));
            g.setColor(Theme.ON_ACCENT);
            g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D.Double check = new Path2D.Double();
            check.moveTo(cx - 4.6, cy + 0.2);
            check.lineTo(cx - 1.4, cy + 3.6);
            check.lineTo(cx + 4.8, cy - 3.2);
            g.draw(check);
        } else {
            g.setColor(Theme.mix(new Color(0x4A5264), Theme.BORDER, hoverV));
            g.setStroke(new BasicStroke(1.6f));
            g.drawOval(Math.round(cx - 9), Math.round(cy - 9), 18, 18);
        }
        g.dispose();
    }
}

/** Тонкий индикатор прогресса с плавным ходом и бегущим блеском. */
class FlatProgress extends JComponent {
    private int value;          // цель
    private float shown;        // анимируемое значение
    private float phase;        // фаза блеска
    private final Anim anim;

    FlatProgress() {
        setPreferredSize(new Dimension(10, 6));
        setMinimumSize(new Dimension(10, 6));
        anim = new Anim(() -> {
            boolean busy = false;
            shown = Theme.approach(shown, value);
            if (shown != value) busy = true;
            if (value > 0 && value < 100) { phase += 0.035f; busy = true; }
            else if (phase != 0f) { phase = 0f; }
            repaint();
            return busy;
        });
    }

    void setValue(int v) {
        int nv = Math.max(0, Math.min(100, v));
        if (nv != value) { value = nv; anim.kick(); }
    }

    int getValue() { return value; }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        Theme.antialias(g);
        int w = getWidth(), h = getHeight();
        g.setColor(new Color(0x1F2531));
        g.fillRoundRect(0, 0, w, h, h, h);
        int fw = Math.round(w * shown / 100f);
        if (fw > 0) {
            fw = Math.max(h, fw);
            g.setPaint(new GradientPaint(0, 0, Theme.ACCENT_DARK, fw, 0, Theme.ACCENT_LIGHT));
            g.fillRoundRect(0, 0, fw, h, h, h);
            // бегущий блик
            if (phase > 0) {
                float stripe = h * 2.2f;
                float pos = (phase % 1f) * (fw + stripe) - stripe;
                g.setClip(0, 0, fw, h);
                g.setPaint(new GradientPaint(new Point2D.Float(pos, 0), Theme.alpha(new Color(0xFFFFFF), 0),
                        new Point2D.Float(pos + stripe / 2, 0), Theme.alpha(new Color(0xFFFFFF), 70), true));
                g.fillRoundRect(0, 0, fw, h, h, h);
                g.setClip(null);
            }
        }
        g.dispose();
    }
}

/** Мини-кнопка-«пилюля» для памяти в настройках. */
class PillButton extends JComponent {
    private final String text;
    private boolean selected, hover;
    private Runnable action;

    PillButton(String text) {
        this.text = text;
        setFont(Theme.font(Font.BOLD, 12));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setPreferredSize(new Dimension(52, 32));
        addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (action != null && SwingUtilities.isLeftMouseButton(e)) action.run();
            }
            @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
            @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
        });
    }

    void onClick(Runnable r) { action = r; }

    void setSelected(boolean s) {
        if (selected != s) { selected = s; repaint(); }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        Theme.antialias(g);
        int w = getWidth(), h = getHeight();
        if (selected) {
            g.setPaint(new GradientPaint(0, 0, Theme.ACCENT_LIGHT, 0, h, Theme.ACCENT_DARK));
        } else {
            g.setColor(hover ? Theme.CARD_HOVER : Theme.CARD2);
        }
        g.fillRoundRect(0, 0, w, h, h, h);
        if (!selected) {
            g.setColor(hover ? Theme.BORDER : Theme.BORDER_SOFT);
            g.drawRoundRect(0, 0, w - 1, h - 1, h, h);
        }
        g.setFont(getFont());
        FontMetrics fm = g.getFontMetrics();
        g.setColor(selected ? Theme.ON_ACCENT : Theme.TEXT);
        g.drawString(text, (w - fm.stringWidth(text)) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
        g.dispose();
    }
}

/** Строка-переключатель (настройка «сворачивать после запуска»). */
class ToggleRow extends JComponent {
    private final String text;
    private boolean on, hover;
    private float knobV;
    private final Anim anim;
    private Runnable action;

    ToggleRow(String text) {
        this.text = text;
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setPreferredSize(new Dimension(10, 34));
        anim = new Anim(() -> {
            float target = on ? 1f : 0f;
            knobV = Theme.approach(knobV, target);
            repaint();
            return knobV != target;
        });
        addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (action != null && SwingUtilities.isLeftMouseButton(e)) action.run();
            }
            @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
            @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
        });
    }

    void onClick(Runnable r) { action = r; }

    void setOn(boolean v) {
        if (on != v) { on = v; anim.kick(); }
    }

    boolean isOn() { return on; }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        Theme.antialias(g);
        int h = getHeight();
        g.setColor(hover ? Theme.TEXT : new Color(0xD8DDE6));
        g.setFont(Theme.font(Font.PLAIN, 13));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(text, 0, (h + fm.getAscent() - fm.getDescent()) / 2);

        int tw = 40, th = 22, tx = getWidth() - tw, ty = (h - th) / 2;
        if (knobV > 0.02f) {
            g.setPaint(new GradientPaint(tx, 0, Theme.ACCENT_LIGHT, tx + tw, 0, Theme.ACCENT_DARK));
        } else {
            g.setColor(hover ? new Color(0x3D4554) : new Color(0x333A48));
        }
        g.fillRoundRect(tx, ty, tw, th, th, th);
        float kx = tx + 2 + (tw - th) * knobV;
        g.setColor(Theme.alpha(new Color(0x000000), 40));
        g.fillOval(Math.round(kx), ty + 4, th - 4, th - 4);
        g.setColor(new Color(0xF4F7FB));
        g.fillOval(Math.round(kx), ty + 2, th - 4, th - 4);
        g.dispose();
    }
}

/** Кнопка-ссылка в нижней панели: тихая, с пилюлей при наведении. */
class LinkButton extends JButton {
    private float hoverV;
    private final Anim anim;

    LinkButton(String text) {
        super(text);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setFont(Theme.fontMedium(12));
        setForeground(Theme.MUTED);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setRolloverEnabled(true);
        setMargin(new Insets(4, 10, 4, 10));
        anim = new Anim(() -> {
            float target = getModel().isRollover() ? 1f : 0f;
            hoverV = Theme.approach(hoverV, target);
            setForeground(Theme.mix(Theme.MUTED, Theme.TEXT, hoverV));
            repaint();
            return hoverV != target;
        });
        addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { anim.kick(); }
            @Override public void mouseExited(MouseEvent e) { anim.kick(); }
        });
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        Theme.antialias(g);
        if (hoverV > 0.02f) {
            g.setColor(Theme.alpha(Theme.CARD_HOVER, Math.round(hoverV * 200)));
            g.fillRoundRect(2, 0, getWidth() - 4, getHeight(), 10, 10);
        }
        g.setFont(getFont());
        FontMetrics fm = g.getFontMetrics();
        int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
        g.setColor(getForeground());
        g.drawString(getText(), 10, y);
        g.dispose();
    }
}

/** Минималистичный скроллбар с реакцией на наведение. */
class ThinScrollBarUI extends BasicScrollBarUI {
    @Override
    protected void configureScrollBarColors() {
        thumbColor = new Color(0x3A4252);
        trackColor = Theme.LOG_BG;
    }

    @Override
    protected JButton createDecreaseButton(int orientation) { return zeroButton(); }

    @Override
    protected JButton createIncreaseButton(int orientation) { return zeroButton(); }

    private JButton zeroButton() {
        JButton b = new JButton();
        b.setPreferredSize(new Dimension(0, 0));
        b.setMinimumSize(new Dimension(0, 0));
        b.setMaximumSize(new Dimension(0, 0));
        return b;
    }

    @Override
    protected void paintTrack(Graphics g, JComponent c, Rectangle r) {}

    @Override
    protected void paintThumb(Graphics g0, JComponent c, Rectangle r) {
        if (r.isEmpty() || !c.isEnabled()) return;
        Graphics2D g = (Graphics2D) g0.create();
        Theme.antialias(g);
        Color base = isThumbRollover() ? new Color(0x4B5568) : new Color(0x333B4A);
        if (isDragging) base = new Color(0x5B677D);
        g.setColor(base);
        g.fillRoundRect(r.x + 2, r.y + 2, Math.max(2, r.width - 4), Math.max(2, r.height - 4), 6, 6);
        g.dispose();
    }
}

/** Тёмные диалоги. */
final class Dialogs {
    private Dialogs() {}

    static void info(Component parent, String title, String message) {
        show(parent, title, message, "Понятно", null, false);
    }

    static void error(Component parent, String title, String message) {
        show(parent, title, message, "Понятно", null, true);
    }

    static boolean confirm(Component parent, String title, String message) {
        return show(parent, title, message, "Да", "Отмена", false);
    }

    private static boolean show(Component parent, String title, String message, String ok, String cancel, boolean error) {
        final boolean[] result = {false};
        Window owner = parent instanceof Window ? (Window) parent : SwingUtilities.getWindowAncestor(parent);
        JDialog d = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        JPanel root = new JPanel(new BorderLayout(0, 18));
        root.setBackground(Theme.PANEL);
        root.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));

        JTextArea ta = new JTextArea(message);
        ta.setEditable(false);
        ta.setOpaque(false);
        ta.setForeground(error ? new Color(0xFFA3A3) : Theme.TEXT);
        ta.setFont(Theme.font(Font.PLAIN, 13));
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        ta.setColumns(42);
        ta.setRows(Math.min(14, Math.max(1, message.split("\n").length + message.length() / 45)));
        ta.setBorder(null);
        root.add(ta, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        if (cancel != null) {
            RoundButton c = new RoundButton(cancel, false);
            c.setPreferredSize(new Dimension(116, 38));
            c.addActionListener(e -> d.dispose());
            buttons.add(c);
        }
        RoundButton okb = new RoundButton(ok, true);
        okb.setPreferredSize(new Dimension(150, 38));
        okb.addActionListener(e -> { result[0] = true; d.dispose(); });
        buttons.add(okb);
        root.add(buttons, BorderLayout.SOUTH);

        d.setContentPane(root);
        d.pack();
        d.setResizable(false);
        d.setLocationRelativeTo(parent);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.getRootPane().setDefaultButton(okb);
        d.setVisible(true);
        return result[0];
    }
}
