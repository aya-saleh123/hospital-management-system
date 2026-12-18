package gui;

import backend.consultation.Prescription;
import backend.consultation.PrescriptionItem;
import backend.consultation.PrescriptionStatus;
import backend.pharmacy.DispensingRecord;
import backend.pharmacy.RejectionReason;
import exceptions.ValidationException;

import javax.swing.*;
import java.util.Comparator;
import java.util.List;

/** Pharmacy work: choose a prescription, then dispense or reject each medication. */
public class PrescriptionsPage extends Page {
    private static final long serialVersionUID = 1L;

    private final JTextField search = searchField("Search patient or prescription ID");
    private final JComboBox<String> filter = Ui.combo(List.of("To do", "All"), t -> t, null);
    private final DataTable<Prescription> table;
    private final DataTable<PrescriptionItem> items;

    public PrescriptionsPage(MainFrame app) {
        super(app, "Prescriptions", "Oldest first. The visit can only be invoiced after the pharmacy has started on its prescription.");
        filter.addActionListener(e -> refresh());
        table = new DataTable<Prescription>(Prescription::getId)
                .column("ID", 80, Prescription::getId)
                .column("Written", 160, Prescription::getCreatedAt)
                .column("Patient", 170, p -> c.patientName(p.getPatientId()))
                .column("Doctor", 160, p -> c.doctorName(p.getDoctorId()))
                .column("Medications", 90, p -> p.getItems().size())
                .badge("Status", 130, Prescription::getStatus)
                .filter(search, filter)
                .empty("No prescriptions are waiting.");
        items = new DataTable<PrescriptionItem>(PrescriptionItem::getItemId)
                .column("Medication", 170, i -> c.medicationName(i.getMedicationId()))
                .column("Directions", 220, i -> i.getDosage() + ", " + i.getFrequency() + ", " + i.getDurationDays() + " days"
                        + (i.getInstructions().isEmpty() ? "" : ". " + i.getInstructions()))
                .column("Prescribed", 80, PrescriptionItem::getQuantity)
                .column("Remaining", 80, PrescriptionItem::getRemainingQuantity)
                .column("In stock", 70, this::stock)
                .badge("Status", 100, i -> i.getDispenseStatus() == null ? "PENDING" : i.getDispenseStatus())
                .empty("Select a prescription to see its medications.");
        items.action("Dispense", Theme.Kind.PRIMARY, i -> !i.isFinished() && stock(i) > 0, this::dispense);
        items.action("Reject", Theme.Kind.DANGER, PrescriptionItem::isPending, this::reject);
        items.onOpen(i -> { if (!i.isFinished() && stock(i) > 0) dispense(i); });
        table.onSelect(this::showItems);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, table.build("Prescriptions"),
                Ui.section("Medications of the selected prescription", items.build("Medications")));
        split.setOpaque(false);
        split.setResizeWeight(0.5);
        body(split);
    }

    private int stock(PrescriptionItem i) { return c.inventoryService.getStock(i.getMedicationId()).getQuantity(); }

    private void showItems() {
        Prescription p = table.selected();
        items.setRows(p == null ? List.of() : p.getItems());
    }

    private void dispense(PrescriptionItem i) {
        Prescription p = table.selected();
        int most = Math.min(i.getRemainingQuantity(), stock(i));
        FormDialog f = new FormDialog(this, "Dispense medication", c.medicationName(i.getMedicationId()) + " for "
                + c.patientName(p.getPatientId()) + ". " + i.getRemainingQuantity() + " still to dispense, " + stock(i) + " in stock.", "Dispense");
        JTextField quantity = f.text("Quantity", "1 to " + most + ". Less than the remaining amount is a partial dispense.",
                String.valueOf(most), t -> {
            int q = Fmt.parseInt(t, "Quantity");
            if (q < 1 || q > most) throw new ValidationException("Enter a quantity from 1 to " + most + ".");
        });
        f.onSubmit(() -> {
            DispensingRecord r = c.dispensingFacade.dispense(p.getId(), i.getItemId(), Fmt.parseInt(quantity.getText(), "Quantity"));
            toast(r.getDispensedQty() + " dispensed, " + stock(i) + " left in stock");
        });
        f.open();
    }

    private void reject(PrescriptionItem i) {
        Prescription p = table.selected();
        FormDialog f = new FormDialog(this, "Reject medication", c.medicationName(i.getMedicationId()) + " for "
                + c.patientName(p.getPatientId()) + ". This cannot be undone.", "Reject medication");
        JComboBox<RejectionReason> reason = Ui.combo(List.of(RejectionReason.values()), Fmt::words, "Choose a reason");
        f.add("Reason", reason, null).check(() -> Dialogs.require(reason, "Choose a reason."));
        f.onSubmit(() -> c.dispensingFacade.reject(p.getId(), i.getItemId(), Ui.chosen(reason)));
        f.open();
    }

    @Override public void refresh() {
        boolean all = filter.getSelectedIndex() == 1;
        String text = search.getText().trim().toLowerCase();
        Prescription keep = table.selected();
        table.setRows(c.prescriptions.findAll().stream()
                // A prescription that was just finished stays visible while it is selected.
                .filter(p -> all || p.getStatus() == PrescriptionStatus.PENDING || p.getStatus() == PrescriptionStatus.PARTIALLY_DISPENSED
                        || (keep != null && keep.getId().equals(p.getId())))
                .filter(p -> p.getId().toLowerCase().contains(text) || c.patientName(p.getPatientId()).toLowerCase().contains(text))
                .sorted(Comparator.comparing(Prescription::getCreatedAt)).toList());
    }
}
