package gui;

import backend.consultation.ClinicalValidation;
import backend.pharmacy.InventoryItem;
import backend.pharmacy.InventoryRow;
import backend.pharmacy.StockStatus;
import exceptions.ValidationException;

import javax.swing.*;
import java.util.List;

/** Medication catalogue and stock. Adding a medication and receiving stock are separate forms. */
public class InventoryPage extends Page {
    private static final long serialVersionUID = 1L;

    private final JTextField search = searchField("Search medication");
    private final JComboBox<StockStatus> status = Ui.combo(List.of(StockStatus.values()), Fmt::words, "All stock levels");
    private final DataTable<InventoryRow> table;

    public InventoryPage(MainFrame app) {
        super(app, "Pharmacy & Inventory", "Medication catalogue, prices and stock levels.");
        status.addActionListener(e -> refresh());
        table = new DataTable<InventoryRow>(InventoryRow::medicationId)
                .column("ID", 90, InventoryRow::medicationId)
                .column("Medication", 190, InventoryRow::name)
                .column("Category", 120, InventoryRow::category)
                .column("Unit price", 100, InventoryRow::unitPrice)
                .column("Quantity", 80, InventoryRow::quantity)
                .column("Reorder at", 80, InventoryRow::reorderLevel)
                .badge("Stock", 110, InventoryRow::status)
                .badge("Catalogue", 90, r -> r.medication().isActive() ? "ACTIVE" : "INACTIVE")
                .filter(search, status)
                .empty("No medication matches.")
                .onOpen(this::edit);
        table.action("Add stock", Theme.Kind.PRIMARY, r -> true, this::addStock);
        table.action("Edit", Theme.Kind.SECONDARY, r -> true, this::edit);
        table.action("Activate", Theme.Kind.SECONDARY, r -> !r.medication().isActive(),
                r -> run(() -> c.inventoryService.activateMedication(r.medicationId())));
        table.action("Deactivate", Theme.Kind.DANGER, r -> r.medication().isActive(), r -> {
            if (Ui.confirm(this, "Deactivate medication", r.name() + " can no longer be prescribed or dispensed.", "Deactivate"))
                run(() -> c.inventoryService.deactivateMedication(r.medicationId()));
        });
        body(table.build("Medications"));
        headerButton("New medication", Theme.Kind.PRIMARY, this::newMedication);
    }

    private static void count(String text, String label, int min) {
        ClinicalValidation.requireInRange(Fmt.parseInt(text, label), label, min, InventoryItem.MAX_QUANTITY);
    }

    private static void price(String text) {
        if (Fmt.parseMoney(text, "Unit price") < 0) throw new ValidationException("The price cannot be negative.");
    }

    private void newMedication() {
        FormDialog f = new FormDialog(this, "New medication", null, "Add medication");
        JTextField name = f.text("Name and strength", "For example Paracetamol 500mg.", "", t -> ClinicalValidation.requireText(t, "Name", 60));
        JTextField category = f.text("Category", "For example Antibiotic.", "", t -> ClinicalValidation.requireText(t, "Category", 60));
        JTextField price = f.text("Unit price (EGP)", null, "", InventoryPage::price);
        JTextField quantity = f.text("Quantity in stock", null, "0", t -> count(t, "Quantity", 0));
        JTextField reorder = f.text("Reorder level", "At or below this quantity the medication is shown as low stock.", "10",
                t -> count(t, "Reorder level", 0));
        f.onSubmit(() -> c.inventoryService.addMedication(name.getText(), category.getText(), Fmt.parseMoney(price.getText(), "Price"),
                Fmt.parseInt(quantity.getText(), "Quantity"), Fmt.parseInt(reorder.getText(), "Reorder level")));
        if (f.open()) toast("Medication added");
    }

    private void addStock(InventoryRow r) {
        FormDialog f = new FormDialog(this, "Add stock", r.name() + ". " + r.quantity() + " in stock now.", "Add stock");
        JTextField quantity = f.text("Quantity received", null, "", t -> count(t, "Quantity", 1));
        f.onSubmit(() -> toast(r.name() + ": " + c.inventoryService.addStock(r.medicationId(),
                Fmt.parseInt(quantity.getText(), "Quantity")).getQuantity() + " in stock"));
        f.open();
    }

    private void edit(InventoryRow r) {
        FormDialog f = new FormDialog(this, "Edit medication", r.medicationId() + ". A new price applies to what is dispensed from now on.", "Save changes");
        JTextField name = f.text("Name and strength", null, r.name(), t -> ClinicalValidation.requireText(t, "Name", 60));
        JTextField category = f.text("Category", null, r.category(), t -> ClinicalValidation.requireText(t, "Category", 60));
        JTextField price = f.text("Unit price (EGP)", null, Dialogs.plain(r.unitPrice()), InventoryPage::price);
        JTextField reorder = f.text("Reorder level", null, String.valueOf(r.reorderLevel()), t -> count(t, "Reorder level", 0));
        f.onSubmit(() -> {
            c.inventoryService.updateMedication(r.medicationId(), name.getText(), category.getText(), Fmt.parseMoney(price.getText(), "Price"));
            c.inventoryService.setReorderLevel(r.medicationId(), Fmt.parseInt(reorder.getText(), "Reorder level"));
        });
        if (f.open()) toast("Changes saved");
    }

    @Override public void refresh() {
        StockStatus wanted = Ui.chosen(status);
        table.setRows(c.inventoryService.list(search.getText()).stream().filter(r -> wanted == null || r.status() == wanted).toList());
    }
}
