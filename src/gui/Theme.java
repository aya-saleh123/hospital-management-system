package gui;

import javax.swing.*;
import javax.swing.border.AbstractBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;
import java.awt.*;
import java.util.Set;

/**
 * The one place that decides how CareFlow looks. install() sets a cross-platform Look and Feel with
 * the navy / rose-gold / blush palette, so every button, field, combo and dialog follows it on
 * Windows, Mac and Linux (the Windows system Look and Feel ignores most of these colours).
 */
public final class Theme {
    private Theme() { }

    public static final Color NAVY = new ColorUIResource(0x081A2D);
    public static final Color BLUE = new ColorUIResource(0x163A5F);
    public static final Color ROSE = new ColorUIResource(0xB76E79);
    public static final Color ROSE_HOVER = new ColorUIResource(0xCB8F98);
    public static final Color ROSE_PRESSED = new ColorUIResource(0xC17E88);
    public static final Color ROSE_DARK = new ColorUIResource(0x9D5663);
    public static final Color PEACH = new ColorUIResource(0xF0D7CF);
    public static final Color TINT = new ColorUIResource(0xFBF3F0);
    public static final Color BG = new ColorUIResource(0xFFFFFF);
    public static final Color TEXT = NAVY;
    public static final Color MUTED = new ColorUIResource(0x4A6078);
    public static final Color BORDER = new ColorUIResource(0xE7C8C7);
    public static final Color FIELD_BORDER = new ColorUIResource(0xA9848A);
    public static final Color DANGER = new ColorUIResource(0xA23A48);
    private static final Color DISABLED = new ColorUIResource(0xEFE6E5);
    private static final Color DISABLED_TEXT = new ColorUIResource(0x5E6B78);

    /** What a button is for; the colours follow from it. */
    public enum Kind { PRIMARY, SECONDARY, DANGER, NAV, NAV_ACTIVE }

    private static final String KIND = "careflow.kind";
    private static final String FAMILY = chooseFamily();

    private static String chooseFamily() {
        Set<String> installed = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (String name : new String[]{"Segoe UI", "SF Pro Text", "Helvetica Neue", "Noto Sans", "DejaVu Sans"}) {
            if (installed.contains(name)) return name;
        }
        return Font.SANS_SERIF;
    }

    public static Font font(int size, boolean bold) {
        return new FontUIResource(FAMILY, bold ? Font.BOLD : Font.PLAIN, size);
    }

    public static void install() {
        try {
            MetalLookAndFeel.setCurrentTheme(new CareFlowMetalTheme());
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (UnsupportedLookAndFeelException e) {
            throw new IllegalStateException(e);             // Metal is part of every Java runtime
        }
        UIManager.put("ButtonUI", FlatButtonUI.class.getName());
        UIManager.put("ComboBoxUI", FlatComboUI.class.getName());
        UIManager.put("ScrollBarUI", FlatScrollBarUI.class.getName());
        UIManager.put("ScrollBar.width", 12);

        for (String field : new String[]{"TextField", "PasswordField", "FormattedTextField"}) {
            UIManager.put(field + ".border", new FieldBorder(7, 9));
            UIManager.put(field + ".inactiveForeground", TEXT);
            UIManager.put(field + ".inactiveBackground", TINT);
        }
        UIManager.put("TextField.disabledBackground", TINT);
        UIManager.put("TextArea.margin", new Insets(7, 9, 7, 9));
        UIManager.put("ComboBox.border", new FieldBorder(2, 4));
        UIManager.put("ComboBox.background", BG);
        UIManager.put("ComboBox.disabledBackground", TINT);
        UIManager.put("ComboBox.disabledForeground", DISABLED_TEXT);
        UIManager.put("ComboBox.selectionBackground", PEACH);
        UIManager.put("ComboBox.selectionForeground", NAVY);
        UIManager.put("List.selectionBackground", PEACH);
        UIManager.put("List.selectionForeground", NAVY);
        UIManager.put("List.focusCellHighlightBorder", new EmptyBorder(1, 1, 1, 1));
        UIManager.put("TextField.selectionBackground", PEACH);
        UIManager.put("ScrollPane.border", BorderFactory.createLineBorder(BORDER));
        UIManager.put("SplitPane.border", new EmptyBorder(0, 0, 0, 0));
        UIManager.put("SplitPaneDivider.border", new EmptyBorder(0, 0, 0, 0));
        UIManager.put("SplitPaneUI", FlatSplitPaneUI.class.getName());
        UIManager.put("SplitPane.dividerSize", 12);

        UIManager.put("Table.gridColor", BORDER);
        UIManager.put("Table.focusCellHighlightBorder", new EmptyBorder(0, 10, 0, 10));
        UIManager.put("Table.selectionBackground", PEACH);
        UIManager.put("Table.selectionForeground", NAVY);
        UIManager.put("TableHeader.background", TINT);
        UIManager.put("TableHeader.foreground", BLUE);
        UIManager.put("TableHeader.font", font(11, true));
        UIManager.put("TableHeader.cellBorder", BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER), new EmptyBorder(9, 10, 9, 10)));

        UIManager.put("TabbedPane.selected", PEACH);
        UIManager.put("TabbedPane.background", BG);
        UIManager.put("TabbedPane.unselectedBackground", BG);
        UIManager.put("TabbedPane.contentAreaColor", BG);
        UIManager.put("TabbedPane.focus", ROSE);
        UIManager.put("TabbedPane.borderHightlightColor", BORDER);
        UIManager.put("TabbedPane.light", BORDER);
        UIManager.put("TabbedPane.darkShadow", BORDER);
        UIManager.put("TabbedPane.selectHighlight", BORDER);
        UIManager.put("TabbedPane.tabInsets", new Insets(8, 16, 8, 16));
        UIManager.put("TabbedPane.contentBorderInsets", new Insets(10, 0, 0, 0));

        UIManager.put("ToolTip.background", NAVY);
        UIManager.put("ToolTip.foreground", Color.WHITE);
        UIManager.put("ToolTip.border", new EmptyBorder(6, 9, 6, 9));
        UIManager.put("PopupMenu.border", BorderFactory.createLineBorder(FIELD_BORDER));
        UIManager.put("OptionPane.background", BG);
        UIManager.put("OptionPane.messageForeground", TEXT);

        // Fields draw their border in rose while focused, so they must repaint when focus moves.
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("focusOwner", e -> {
            for (Object o : new Object[]{e.getOldValue(), e.getNewValue()}) {
                if (o instanceof JComponent field) {
                    field.repaint();
                    if (field.getParent() instanceof JComponent parent) parent.repaint();
                }
            }
        });
    }

    public static JButton style(JButton button, Kind kind) {
        button.putClientProperty(KIND, kind);
        boolean nav = kind == Kind.NAV || kind == Kind.NAV_ACTIVE;
        button.setHorizontalAlignment(nav ? SwingConstants.LEFT : SwingConstants.CENTER);
        button.setFont(font(kind == Kind.PRIMARY ? 13 : 12, true));
        button.setBorder(nav ? new EmptyBorder(7, 14, 7, 14) : kind == Kind.PRIMARY ? new EmptyBorder(10, 16, 10, 16)
                : new EmptyBorder(8, 13, 8, 13));
        button.repaint();
        return button;
    }

    /** Flat, rounded buttons. Colours come from the Kind and the button state, so hover can never hide the text. */
    public static final class FlatButtonUI extends BasicButtonUI {
        private static final FlatButtonUI SHARED = new FlatButtonUI();

        public static ComponentUI createUI(JComponent c) { return SHARED; }

        @Override public void installDefaults(AbstractButton b) {
            super.installDefaults(b);
            b.setOpaque(false);
            b.setRolloverEnabled(true);
            b.setBorder(new EmptyBorder(8, 14, 8, 14));
            b.setFont(font(12, true));
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        private static Kind kind(JComponent c) {
            return c.getClientProperty(KIND) instanceof Kind k ? k : Kind.PRIMARY;
        }

        private static Color fill(AbstractButton b) {
            ButtonModel m = b.getModel();
            boolean hover = m.isRollover(), pressed = m.isArmed() && m.isPressed();
            Kind kind = kind(b);
            if (!b.isEnabled()) return DISABLED;
            return switch (kind) {
                case PRIMARY, NAV_ACTIVE -> pressed ? ROSE_PRESSED : hover ? ROSE_HOVER : ROSE;
                case SECONDARY -> pressed ? ROSE_HOVER : hover ? BORDER : PEACH;
                case DANGER -> pressed || hover ? new Color(0x8C2F3B) : Theme.DANGER;
                case NAV -> hover || pressed ? BLUE : null;
            };
        }

        private static Color ink(AbstractButton b) {
            if (!b.isEnabled()) return DISABLED_TEXT;
            return switch (kind(b)) {
                case DANGER -> Color.WHITE;
                case NAV -> b.getModel().isRollover() ? Color.WHITE : new Color(0xD5DEE8);
                default -> NAVY;
            };
        }

        @Override public void paint(Graphics g, JComponent c) {
            AbstractButton b = (AbstractButton) c;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = fill(b);
            if (fill != null) {
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, c.getWidth(), c.getHeight(), 12, 12);
            }
            if (b.isFocusOwner()) {
                g2.setColor(ink(b));
                g2.drawRoundRect(3, 3, c.getWidth() - 7, c.getHeight() - 7, 8, 8);
            }
            g2.dispose();
            super.paint(g, c);
        }

        @Override protected void paintButtonPressed(Graphics g, AbstractButton b) { }
        @Override protected void paintFocus(Graphics g, AbstractButton b, Rectangle v, Rectangle t, Rectangle i) { }

        @Override protected void paintText(Graphics g, AbstractButton b, Rectangle area, String text) {
            FontMetrics metrics = b.getFontMetrics(b.getFont());
            g.setColor(ink(b));
            javax.swing.plaf.basic.BasicGraphicsUtils.drawStringUnderlineCharAt(b, (Graphics2D) g, text,
                    b.getDisplayedMnemonicIndex(), area.x, area.y + metrics.getAscent());
        }
    }

    public static final class FlatComboUI extends BasicComboBoxUI {
        public static ComponentUI createUI(JComponent c) { return new FlatComboUI(); }

        @Override protected JButton createArrowButton() {
            JButton arrow = new JButton() {
                @Override public void paint(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(comboBox.isEnabled() ? BG : TINT);
                    g2.fillRect(0, 0, getWidth(), getHeight());
                    g2.setColor(comboBox.isEnabled() ? ROSE_DARK : DISABLED_TEXT);
                    g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    int x = getWidth() / 2, y = getHeight() / 2;
                    g2.drawPolyline(new int[]{x - 4, x, x + 4}, new int[]{y - 2, y + 2, y - 2}, 3);
                    g2.dispose();
                }
            };
            arrow.setBorder(new EmptyBorder(0, 0, 0, 0));
            arrow.setFocusable(false);
            return arrow;
        }

        @Override public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {
            g.setColor(comboBox.isEnabled() ? BG : TINT);
            g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
        }

        @Override public void paintCurrentValue(Graphics g, Rectangle bounds, boolean hasFocus) {
            super.paintCurrentValue(g, bounds, false);      // focus is shown by the border, not by a filled value
        }

        @Override protected Dimension getDisplaySize() {
            Dimension size = super.getDisplaySize();
            return new Dimension(Math.min(size.width + 16, 420), Math.max(size.height, 28));
        }
    }

    /** The divider is an empty gap; it can still be dragged. */
    public static final class FlatSplitPaneUI extends BasicSplitPaneUI {
        public static ComponentUI createUI(JComponent c) { return new FlatSplitPaneUI(); }
        @Override public BasicSplitPaneDivider createDefaultDivider() {
            return new BasicSplitPaneDivider(this) {
                private static final long serialVersionUID = 1L;
                @Override public void paint(Graphics g) {
                    g.setColor(BG);
                    g.fillRect(0, 0, getWidth(), getHeight());
                }
            };
        }
    }

    public static final class FlatScrollBarUI extends BasicScrollBarUI {
        public static ComponentUI createUI(JComponent c) { return new FlatScrollBarUI(); }

        private static JButton none() {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            b.setMinimumSize(new Dimension(0, 0));
            b.setMaximumSize(new Dimension(0, 0));
            return b;
        }
        @Override protected JButton createDecreaseButton(int orientation) { return none(); }
        @Override protected JButton createIncreaseButton(int orientation) { return none(); }
        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
            g.setColor(TINT);
            g.fillRect(r.x, r.y, r.width, r.height);
        }
        @Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            if (r.isEmpty()) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(isDragging || isThumbRollover() ? ROSE_DARK : FIELD_BORDER);
            g2.fillRoundRect(r.x + 3, r.y + 3, r.width - 6, r.height - 6, 6, 6);
            g2.dispose();
        }
    }

    /** One-pixel field outline that turns into a two-pixel rose outline while the field has focus. */
    public static final class FieldBorder extends AbstractBorder implements javax.swing.plaf.UIResource {
        private static final long serialVersionUID = 1L;
        private final int vertical, horizontal;

        FieldBorder(int vertical, int horizontal) { this.vertical = vertical; this.horizontal = horizontal; }

        @Override public Insets getBorderInsets(Component c, Insets i) {
            i.set(vertical, horizontal, vertical, horizontal);
            return i;
        }

        @Override public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
            boolean focused = c.isFocusOwner();
            if (c instanceof Container box && !focused) {
                Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
                focused = owner != null && SwingUtilities.isDescendingFrom(owner, box);
            }
            g.setColor(focused ? ROSE_DARK : FIELD_BORDER);
            g.drawRect(x, y, w - 1, h - 1);
            if (focused) g.drawRect(x + 1, y + 1, w - 3, h - 3);
        }
    }

    private static final class CareFlowMetalTheme extends DefaultMetalTheme {
        private static final ColorUIResource LINE = new ColorUIResource(0xE7C8C7);
        @Override public String getName() { return "CareFlow"; }
        @Override protected ColorUIResource getPrimary1() { return new ColorUIResource(0x9D5663); }
        @Override protected ColorUIResource getPrimary2() { return new ColorUIResource(0xCB8F98); }
        @Override protected ColorUIResource getPrimary3() { return new ColorUIResource(0xF0D7CF); }
        @Override protected ColorUIResource getSecondary1() { return new ColorUIResource(0xA9848A); }
        @Override protected ColorUIResource getSecondary2() { return LINE; }
        @Override protected ColorUIResource getSecondary3() { return new ColorUIResource(0xFFFFFF); }
        @Override protected ColorUIResource getBlack() { return new ColorUIResource(0x081A2D); }
        @Override public ColorUIResource getSystemTextColor() { return getBlack(); }
        @Override public FontUIResource getControlTextFont() { return (FontUIResource) font(13, false); }
        @Override public FontUIResource getSystemTextFont() { return (FontUIResource) font(13, false); }
        @Override public FontUIResource getUserTextFont() { return (FontUIResource) font(13, false); }
        @Override public FontUIResource getMenuTextFont() { return (FontUIResource) font(13, false); }
        @Override public FontUIResource getWindowTitleFont() { return (FontUIResource) font(13, true); }
        @Override public FontUIResource getSubTextFont() { return (FontUIResource) font(11, false); }
    }
}
