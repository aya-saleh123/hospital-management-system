package gui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleFunction;

/** One series as columns: zero baseline, few grid lines, the value of any column on hover. */
public class BarChart extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final int LEFT = 58, BOTTOM = 26, TOP = 20;

    private final transient DoubleFunction<String> format;
    private final boolean wholeNumbers;
    private transient Map<String, Double> data = new LinkedHashMap<>();
    private int hover = -1;

    public BarChart(String accessibleName, boolean wholeNumbers, DoubleFunction<String> format) {
        this.format = format;
        this.wholeNumbers = wholeNumbers;
        setOpaque(false);
        setPreferredSize(new Dimension(320, 190));
        getAccessibleContext().setAccessibleName(accessibleName);
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) { point(data.isEmpty() || e.getX() < LEFT ? -1 : (int) ((e.getX() - LEFT) / step())); }
            @Override public void mouseExited(MouseEvent e) { point(-1); }
        };
        addMouseMotionListener(mouse);
        addMouseListener(mouse);
    }

    public void setData(Map<String, Double> values) {
        data = new LinkedHashMap<>(values);
        StringBuilder text = new StringBuilder();
        data.forEach((k, v) -> text.append(k).append(' ').append(format.apply(v)).append("; "));
        getAccessibleContext().setAccessibleDescription(text.toString());
        repaint();
    }

    private double step() { return (getWidth() - LEFT) / (double) Math.max(1, data.size()); }

    private void point(int index) {
        int next = index >= data.size() ? -1 : index;
        if (next == hover) return;
        hover = next;
        setToolTipText(next < 0 ? null : label(next) + ": " + format.apply(value(next)));
        repaint();
    }
    private String label(int i) { return new ArrayList<>(data.keySet()).get(i); }
    private double value(int i) { return new ArrayList<>(data.values()).get(i); }

    /** 1, 2 or 5 times a power of ten, so the axis has round numbers. */
    private double tick(double max) {
        double raw = max / 3, power = Math.pow(10, Math.floor(Math.log10(raw)));
        double tick = raw / power <= 1 ? power : raw / power <= 2 ? 2 * power : raw / power <= 5 ? 5 * power : 10 * power;
        return wholeNumbers ? Math.max(1, tick) : tick;
    }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(Theme.font(11, false));
        FontMetrics fm = g.getFontMetrics();
        double max = data.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        int base = getHeight() - BOTTOM, height = base - TOP;
        if (max <= 0) {
            g.setColor(Theme.MUTED);
            g.drawString("Nothing recorded in this period.", LEFT, getHeight() / 2);
            g.dispose();
            return;
        }
        double tick = tick(max), top = Math.ceil(max / tick) * tick;
        for (double v = 0; v <= top + tick / 2; v += tick) {
            int y = (int) Math.round(base - v / top * height);
            g.setColor(Theme.BORDER);
            g.drawLine(LEFT, y, getWidth(), y);
            g.setColor(Theme.MUTED);
            String text = String.format(java.util.Locale.ENGLISH, "%,.0f", v);
            g.drawString(text, LEFT - 8 - fm.stringWidth(text), y + 4);
        }
        List<String> names = new ArrayList<>(data.keySet());
        double step = step();
        int widest = names.stream().mapToInt(fm::stringWidth).max().orElse(0);
        int every = Math.max(1, (int) Math.ceil((widest + 8) / step));
        double bar = Math.min(34, step * 0.62);
        boolean peakLabelled = false;
        for (int i = 0; i < names.size(); i++) {
            double v = value(i), h = v / top * height, x = LEFT + i * step + (step - bar) / 2;
            if (h > 0) {
                double r = Math.min(4, Math.min(h, bar / 2));
                Path2D shape = new Path2D.Double();        // rounded at the data end, square on the baseline
                shape.moveTo(x, base);
                shape.lineTo(x, base - h + r);
                shape.quadTo(x, base - h, x + r, base - h);
                shape.lineTo(x + bar - r, base - h);
                shape.quadTo(x + bar, base - h, x + bar, base - h + r);
                shape.lineTo(x + bar, base);
                shape.closePath();
                g.setColor(i == hover ? Theme.ROSE_DARK : Theme.ROSE);
                g.fill(shape);
            }
            g.setColor(Theme.MUTED);
            if (i % every == 0) g.drawString(names.get(i), (float) (LEFT + i * step + (step - fm.stringWidth(names.get(i))) / 2), base + 17);
            if (v == max && !peakLabelled) {
                peakLabelled = true;
                String text = format.apply(v);
                float tx = (float) Math.max(LEFT, Math.min(getWidth() - fm.stringWidth(text), x + (bar - fm.stringWidth(text)) / 2));
                g.setColor(Theme.NAVY);
                g.drawString(text, tx, (float) (base - h - 5));
            }
        }
        g.dispose();
    }
}
