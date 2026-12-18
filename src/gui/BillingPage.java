package gui;

import backend.billing.*;
import backend.billing.BillingService.Billable;
import backend.consultation.ClinicalValidation;
import exceptions.ValidationException;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Completed visits become invoices here; an invoice shows its items, discount, payments and balance. */
public class BillingPage extends Page {
    private static final long serialVersionUID = 1L;

    private final JTextField search = searchField("Search patient or invoice ID");
    private final JComboBox<InvoiceStatus> status = Ui.combo(List.of(InvoiceStatus.values()), Fmt::words, "All statuses");
    private final DataTable<Invoice> invoices;
    private final DataTable<Billable> ready;
    private final JPanel detail = new JPanel(new BorderLayout());
    private final JTabbedPane tabs = new JTabbedPane();

    public BillingPage(MainFrame app) {
        super(app, "Billing", "Invoices are created from completed visits.");
        status.addActionListener(e -> refresh());
        invoices = new DataTable<Invoice>(Invoice::getId)
                .column("ID", 80, Invoice::getId)
                .column("Patient", 140, i -> c.patientName(i.getPatientId()))
                .column("Total", 100, Invoice::getTotal)
                .column("Remaining", 100, Invoice::getRemaining)
                .badge("Status", 110, Invoice::getStatus)
                .filter(search, status)
                .empty("No invoices match.")
                .onSelect(this::showDetail)
                .onOpen(i -> { if (i.getStatus() != InvoiceStatus.PAID) pay(i); });
        invoices.action("Record payment", Theme.Kind.PRIMARY, i -> i.getStatus() != InvoiceStatus.PAID, this::pay);
        invoices.action("Discount", Theme.Kind.SECONDARY, i -> i.getStatus() == InvoiceStatus.UNPAID, this::discount);
        invoices.action("Add service", Theme.Kind.SECONDARY, i -> i.getStatus() == InvoiceStatus.UNPAID, this::addService);

        ready = new DataTable<Billable>(b -> b.consultation().getId())
                .column("Visit", 80, b -> b.consultation().getId())
                .column("Completed", 170, b -> b.consultation().getCompletedAt())
                .column("Patient", 170, b -> c.patientName(b.consultation().getPatientId()))
                .column("Doctor", 170, b -> c.doctorName(b.consultation().getDoctorId()))
                .badge("Status", 160, b -> b.waitingForPharmacy() ? "WAITING_FOR_PHARMACY" : "READY")
                .empty("Every completed visit has an invoice.")
                .onOpen(b -> { if (!b.waitingForPharmacy()) generate(b); });
        ready.action("Create invoice", Theme.Kind.PRIMARY, b -> !b.waitingForPharmacy(), this::generate);

        detail.setOpaque(false);
        detail.setMinimumSize(new Dimension(270, 100));
        JScrollPane detailScroll = Ui.scroll(new Ui.WidthTracking(detail));
        detailScroll.setBorder(null);
        detailScroll.setPreferredSize(new Dimension(330, 300));
        detailScroll.setMinimumSize(new Dimension(290, 100));
        invoices.build("Invoices").setMinimumSize(new Dimension(360, 100));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, invoices, detailScroll);
        split.setOpaque(false);
        split.setResizeWeight(1);

        JPanel readyTab = new JPanel(new BorderLayout(0, 4));
        readyTab.setOpaque(false);
        readyTab.add(Ui.paragraph("A visit that is waiting for the pharmacy can be invoiced after its prescription was dispensed or rejected, "
                + "so that only handed-over medication is charged.", 12, Theme.MUTED), BorderLayout.NORTH);
        readyTab.add(ready.build("Visits without an invoice"), BorderLayout.CENTER);
        tabs.addTab("Invoices", split);
        tabs.addTab("Ready to invoice", readyTab);
        body(tabs);
    }

    private void generate(Billable b) {
        run(() -> {
            Invoice i = c.billingService.generateForConsultation(b.consultation().getId());
            tabs.setSelectedIndex(0);
            search.setText("");
            status.setSelectedIndex(0);
            invoices.select(i.getId());
            toast(i.getId() + " created, " + Fmt.money(i.getTotal()));
        });
    }

    private void pay(Invoice i) {
        FormDialog f = new FormDialog(this, "Record payment", i.getId() + ", " + c.patientName(i.getPatientId()) + ". "
                + Fmt.money(i.getRemaining()) + " remaining.", "Record payment");
        JTextField amount = f.text("Amount (EGP)", "The full balance, or less for a partial payment.", Dialogs.plain(i.getRemaining()), t -> {
            double value = Fmt.parseMoney(t, "Amount");
            if (value < 0.01) throw new ValidationException("The amount must be more than zero.");
            if (value > i.getRemaining()) throw new ValidationException("Only " + Fmt.money(i.getRemaining()) + " is remaining.");
        });
        JComboBox<PaymentMethod> method = Ui.combo(List.of(PaymentMethod.values()), Fmt::words, "Choose");
        f.add("Payment method", method, null).check(() -> Dialogs.require(method, "Choose how the patient paid."));
        f.onSubmit(() -> {
            Invoice after = c.billingService.recordPayment(i.getId(), Fmt.parseMoney(amount.getText(), "Amount"), Ui.chosen(method));
            toast(after.getStatus() == InvoiceStatus.PAID ? "Paid in full" : Fmt.money(after.getRemaining()) + " still to pay");
        });
        f.open();
    }

    private void discount(Invoice i) {
        FormDialog f = new FormDialog(this, "Discount", i.getId() + ", subtotal " + Fmt.money(i.getSubtotal())
                + ". Replaces the current discount (" + i.getDiscount().describe() + ").", "Apply");
        JComboBox<String> kind = Ui.combo(List.of("Percentage", "Fixed amount", "No discount"), t -> t, null);
        f.add("Kind", kind, null);
        JTextField value = new JTextField();
        FormDialog.Row row = f.add("Value", value, "A percentage, or an amount in EGP. It cannot cover the whole invoice.")
                .check(() -> strategy(kind, value));
        kind.addActionListener(e -> row.setVisible(kind.getSelectedIndex() != 2));
        f.onSubmit(() -> c.billingService.applyDiscount(i.getId(), strategy(kind, value)));
        if (f.open()) toast("Discount updated");
    }

    /** Strategy pattern: the form only chooses which strategy the invoice uses. */
    private static DiscountStrategy strategy(JComboBox<String> kind, JTextField value) {
        return switch (kind.getSelectedIndex()) {
            case 0 -> new PercentageDiscount(Fmt.parseDecimal(value.getText(), "Percentage", "for example 10"));
            case 1 -> new FixedDiscount(Fmt.parseMoney(value.getText(), "Amount"));
            default -> new NoDiscount();
        };
    }

    private void addService(Invoice i) {
        FormDialog f = new FormDialog(this, "Add service", i.getId() + ", " + c.patientName(i.getPatientId()), "Add to invoice");
        JTextField text = f.text("Description", "For example Wound dressing.", "", t -> ClinicalValidation.requireText(t, "Description", 100));
        JTextField quantity = f.text("Quantity", null, "1", t -> ClinicalValidation.requireInRange(Fmt.parseInt(t, "Quantity"), "Quantity", 1, 1000));
        JTextField price = f.text("Unit price (EGP)", null, "",
                t -> ClinicalValidation.requireInRange(Fmt.parseMoney(t, "Unit price"), "Unit price", 0, 99999.99));
        f.onSubmit(() -> c.billingService.addService(i.getId(), text.getText(), Fmt.parseInt(quantity.getText(), "Quantity"),
                Fmt.parseMoney(price.getText(), "Unit price")));
        if (f.open()) toast("Service added");
    }

    private void showDetail() {
        detail.removeAll();
        Invoice i = invoices.selected();
        if (i == null) {
            detail.add(Ui.card(Ui.paragraph("Select an invoice to see its items and payments.", 13, Theme.MUTED)));
        } else {
            List<Component> parts = new ArrayList<>(List.of(Ui.heading(i.getId()),
                    Ui.paragraph(c.patientName(i.getPatientId()) + ", " + Fmt.date(i.getCreatedAt().toLocalDate()), 12, Theme.MUTED)));
            for (InvoiceItem item : i.getItems()) {
                parts.add(line(item.getQuantity() == 1 ? item.getDescription() : item.getQuantity() + " x " + item.getDescription(),
                        item.getAmount(), false));
            }
            parts.add(new JSeparator());
            parts.add(line("Subtotal", i.getSubtotal(), false));
            if (i.getDiscountAmount() > 0) parts.add(line("Discount (" + i.getDiscount().describe() + ")", -i.getDiscountAmount(), false));
            parts.add(line("Total", i.getTotal(), true));
            parts.add(line("Paid", i.getPaidAmount(), false));
            parts.add(line("Remaining", i.getRemaining(), true));
            parts.add(new JSeparator());
            parts.add(Ui.label("Payments", 13, true, Theme.NAVY));
            if (i.getPayments().isEmpty()) parts.add(Ui.muted("None yet."));
            for (Payment p : i.getPayments()) parts.add(line(Fmt.dateTime(p.getPaidAt()) + ", " + Fmt.words(p.getMethod()).toLowerCase(), p.getAmount(), false));
            detail.add(Ui.card(parts.toArray(Component[]::new)));
        }
        detail.revalidate();
        detail.repaint();
    }

    private static JPanel line(String text, double amount, boolean strong) {
        JPanel p = new JPanel(new BorderLayout(10, 0));
        p.setOpaque(false);
        JTextArea left = Ui.paragraph(text, 12, Theme.TEXT);
        left.setFont(Theme.font(12, strong));
        p.add(left, BorderLayout.CENTER);
        p.add(Ui.label(Fmt.money(amount), 12, strong, Theme.TEXT), BorderLayout.EAST);
        return p;
    }

    @Override public void refresh() {
        InvoiceStatus wanted = Ui.chosen(status);
        String text = search.getText().trim().toLowerCase();
        invoices.setRows(c.invoices.findAll().stream()
                .filter(i -> wanted == null || i.getStatus() == wanted)
                .filter(i -> i.getId().toLowerCase().contains(text) || c.patientName(i.getPatientId()).toLowerCase().contains(text))
                .sorted(Comparator.comparing(Invoice::getCreatedAt).reversed()).toList());
        List<Billable> billable = c.billingService.getBillable();
        ready.setRows(billable);
        tabs.setTitleAt(1, billable.isEmpty() ? "Ready to invoice" : "Ready to invoice (" + billable.size() + ")");
    }
}
