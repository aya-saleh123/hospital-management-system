package gui;

import backend.hospital.Patient;
import exceptions.ValidationException;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.List;

/** Finds an active patient by name, phone or ID. Nothing is selected until the user selects it. */
public class PatientPicker extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final int LIMIT = 50;

    private final transient AppContext c;
    private final DefaultListModel<Patient> found = new DefaultListModel<>();
    private final JList<Patient> list = new JList<>(found);
    private final JTextField search = Ui.search("Name, phone or ID", this::fill);
    private final JLabel chosen = Ui.label("No patient selected", 12, true, Theme.MUTED);

    public PatientPicker(AppContext context, Patient preset) {
        super(new BorderLayout(0, 6));
        this.c = context;
        setOpaque(false);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(4);
        list.setFixedCellHeight(28);
        list.getAccessibleContext().setAccessibleName("Matching patients");
        DefaultListCellRenderer base = new DefaultListCellRenderer();
        base.putClientProperty("html.disable", Boolean.TRUE);
        list.setCellRenderer((l, p, i, selected, focus) -> {
            JLabel line = (JLabel) base.getListCellRendererComponent(l, describe(p), i, selected, focus);
            line.setBorder(new EmptyBorder(4, 8, 4, 8));
            return line;
        });
        list.addListSelectionListener(e -> {
            Patient p = list.getSelectedValue();
            chosen.setText(p == null ? "No patient selected" : "Selected: " + p.getName() + ", " + p.getId());
            chosen.setForeground(p == null ? Theme.MUTED : Theme.NAVY);
        });
        search.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DOWN && !found.isEmpty()) {
                    list.setSelectedIndex(Math.max(0, list.getSelectedIndex()));
                    list.requestFocusInWindow();
                }
            }
        });
        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setOpaque(false);
        top.add(search, BorderLayout.CENTER);
        top.add(Ui.button("New patient", Theme.Kind.SECONDARY, () -> {
            Patient created = Dialogs.patient(this, c, null);
            if (created != null) choose(created);
        }), BorderLayout.EAST);
        add(top, BorderLayout.NORTH);
        add(Ui.scroll(list), BorderLayout.CENTER);
        add(chosen, BorderLayout.SOUTH);
        fill();
        if (preset != null) choose(preset);
    }

    public Patient getPatient() {
        if (list.getSelectedValue() == null) throw new ValidationException("Select a patient from the list.");
        return list.getSelectedValue();
    }

    public void choose(Patient patient) {
        search.setText(patient.getId());
        for (int i = 0; i < found.size(); i++) {
            if (found.get(i).getId().equals(patient.getId())) list.setSelectedIndex(i);
        }
    }

    @Override public boolean requestFocusInWindow() { return search.requestFocusInWindow(); }

    private void fill() {
        Patient before = list.getSelectedValue();
        List<Patient> matches = c.patientService.search(search.getText()).stream()
                .filter(Patient::isActive).limit(LIMIT).toList();
        found.clear();
        matches.forEach(found::addElement);
        if (before != null) {
            for (int i = 0; i < found.size(); i++) {
                if (found.get(i).getId().equals(before.getId())) list.setSelectedIndex(i);
            }
        }
    }

    private static String describe(Patient p) { return p.getName() + "   " + p.getPhone() + "   " + p.getId(); }
}
