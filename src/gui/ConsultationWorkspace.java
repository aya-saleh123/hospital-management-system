package gui;

import backend.consultation.*;
import backend.hospital.Patient;
import backend.hospital.Role;
import backend.pharmacy.InventoryRow;
import backend.pharmacy.StockStatus;
import backend.services.PrescriptionService.ItemRequest;
import exceptions.ValidationException;

import javax.swing.*;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** One visit: patient summary, symptoms, vital signs, diagnosis, notes, tests, prescription, completion. */
public class ConsultationWorkspace extends Page {
    private static final long serialVersionUID = 1L;

    private final String id;
    private final JTextArea symptoms = Ui.textArea(3, "Symptoms");
    private final JTextArea diagnosis = Ui.textArea(2, "Diagnosis");
    private final JTextArea notes = Ui.textArea(3, "Notes");
    private final JTextField systolic = new JTextField(4), diastolic = new JTextField(4), heart = new JTextField(4),
            temperature = new JTextField(4), oxygen = new JTextField(4);
    private final List<JTextField> vitals = List.of(systolic, diastolic, heart, temperature, oxygen);
    /** What is stored, in the order of fields(). Text that differs from it is not saved yet. */
    private List<String> saved = List.of("", "", "", "", "", "", "", "");

    private final JTextArea problem = Ui.paragraph("", 13, Theme.DANGER);
    private final JLabel state = Ui.label("", 13, true, Theme.BLUE);
    private final JPanel summary = new JPanel(new BorderLayout());
    private final JPanel prescription = new JPanel(new BorderLayout());
    private final DataTable<MedicalTest> tests;
    private final JButton save, complete, prescribe, requestTest;

    public ConsultationWorkspace(MainFrame app, String consultationId) {
        super(app, "Consultation " + consultationId, "Everything is kept when you save. Completing the visit frees the queue for the next patient.");
        this.id = consultationId;
        save = headerButton("Save", Theme.Kind.SECONDARY, () -> { if (saveText()) toast("Saved"); });
        complete = headerButton("Complete visit", Theme.Kind.PRIMARY, this::completeVisit);

        tests = new DataTable<MedicalTest>(MedicalTest::getTestId)
                .column("Test", 130, MedicalTest::getName)
                .column("Type", 70, t -> Fmt.words(t.getType()))
                .column("Price", 90, MedicalTest::getPrice)
                .column("Result", 160, MedicalTest::getResult)
                .badge("Status", 110, MedicalTest::getStatus)
                .empty("No tests requested.");
        tests.action("Record result", Theme.Kind.SECONDARY, t -> t.getStatus() == TestStatus.REQUESTED, this::recordResult);
        tests.action("Cancel test", Theme.Kind.DANGER, t -> t.getStatus() == TestStatus.REQUESTED && !finished(), t -> {
            if (Ui.confirm(this, "Cancel test", "Cancel " + t.getName() + "? It will not be billed.", "Cancel test"))
                run(() -> c.consultationService.cancelTest(id, t.getTestId()));
        });
        tests.build("Tests").setPreferredSize(new Dimension(300, 190));
        requestTest = Ui.button("Request a test", Theme.Kind.SECONDARY, this::requestTest);
        prescribe = Ui.button("Write prescription", Theme.Kind.SECONDARY, this::writePrescription);

        JPanel vitalFields = new JPanel(new GridLayout(1, 5, 10, 0));
        vitalFields.setOpaque(false);
        vitalFields.add(vital("Systolic", "50-260 mmHg", systolic));
        vitalFields.add(vital("Diastolic", "30-160 mmHg", diastolic));
        vitalFields.add(vital("Heart rate", "20-250 bpm", heart));
        vitalFields.add(vital("Temperature", "30-45 °C", temperature));
        vitalFields.add(vital("Oxygen", "50-100 %", oxygen));

        problem.setVisible(false);
        summary.setOpaque(false);
        prescription.setOpaque(false);
        JPanel work = Ui.stack(12, state, problem,
                Ui.card(Ui.heading("Symptoms"), Ui.scroll(symptoms)),
                Ui.card(Ui.heading("Vital signs"), vitalFields),
                Ui.card(Ui.heading("Diagnosis (required to complete the visit)"), Ui.scroll(diagnosis)),
                Ui.card(Ui.heading("Notes"), Ui.scroll(notes)),
                Ui.card(Ui.heading("Tests"), Ui.row(requestTest), tests),
                Ui.card(Ui.heading("Prescription"), prescription, Ui.row(prescribe)));
        JScrollPane main = Ui.scroll(new Ui.WidthTracking(work));
        main.setBorder(null);
        JScrollPane side = Ui.scroll(new Ui.WidthTracking(summary));
        side.setBorder(null);
        side.setPreferredSize(new Dimension(240, 100));
        JPanel both = new JPanel(new BorderLayout(14, 0));
        both.setOpaque(false);
        both.add(side, BorderLayout.WEST);
        both.add(main, BorderLayout.CENTER);
        body(both);
    }

    private static JPanel vital(String name, String range, JTextField field) {
        JLabel label = Ui.label(name, 12, true, Theme.NAVY);
        label.setLabelFor(field);
        return Ui.stack(3, label, field, Ui.label(range, 11, false, Theme.MUTED));
    }

    private Consultation visit() { return c.consultationService.get(id); }
    private boolean finished() { return visit().getStatus().isFinished(); }

    // ---------------- text fields ----------------

    private List<JTextComponent> fields() {
        List<JTextComponent> all = new ArrayList<>(List.of(symptoms, diagnosis, notes));
        all.addAll(vitals);
        return all;
    }

    private static List<String> stored(Consultation x) {
        VitalSigns v = x.getVitals();
        return List.of(x.getSymptoms(), x.getDiagnosis(), x.getNotes(),
                v == null ? "" : String.valueOf(v.getSystolic()), v == null ? "" : String.valueOf(v.getDiastolic()),
                v == null ? "" : String.valueOf(v.getHeartRate()), v == null ? "" : Dialogs.plain(v.getTemperature()),
                v == null ? "" : String.valueOf(v.getOxygen()));
    }

    private boolean changed(int from, int to) {
        List<JTextComponent> all = fields();
        for (int i = from; i < to; i++) if (!all.get(i).getText().trim().equals(saved.get(i))) return true;
        return false;
    }

    /** Saves every changed part. A part with a mistake is reported and stays on the screen; the others are saved. */
    private boolean saveText() {
        List<String> errors = new ArrayList<>();
        if (changed(0, 1)) attempt(errors, () -> c.consultationService.saveSymptoms(id, symptoms.getText()));
        if (changed(3, 8)) attempt(errors, () -> c.consultationService.saveVitals(id, new VitalSigns(
                Fmt.parseInt(systolic.getText(), "Systolic pressure"), Fmt.parseInt(diastolic.getText(), "Diastolic pressure"),
                Fmt.parseInt(heart.getText(), "Heart rate"),
                Fmt.parseDecimal(temperature.getText(), "Temperature", "for example 36.8"),
                Fmt.parseInt(oxygen.getText(), "Oxygen saturation"))));
        if (changed(1, 2)) attempt(errors, () -> c.consultationService.saveDiagnosis(id, diagnosis.getText()));
        if (changed(2, 3)) attempt(errors, () -> c.consultationService.saveNotes(id, notes.getText()));
        problem.setText(String.join("\n", errors));
        problem.setVisible(!errors.isEmpty());
        if (!errors.isEmpty()) problem.scrollRectToVisible(new Rectangle(0, 0, 10, 10));
        refresh();
        revalidate();
        return errors.isEmpty();
    }

    private static void attempt(List<String> errors, Ui.Job job) {
        try { job.run(); } catch (Exception e) { errors.add(Ui.message(e)); }
    }

    @Override public boolean canLeave() {
        if (!changed(0, 8) || finished()) return true;
        Object[] options = {"Save", "Discard", "Stay here"};
        int answer = JOptionPane.showOptionDialog(this, "This consultation has text that is not saved yet.",
                "Unsaved changes", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
        return answer == 1 || (answer == 0 && saveText());
    }

    // ---------------- actions ----------------

    private void completeVisit() throws Exception {
        if (!saveText()) return;
        if (visit().getDiagnosis().isEmpty()) {
            diagnosis.requestFocusInWindow();
            throw new ValidationException("Write a diagnosis before completing the visit.");
        }
        boolean noPrescription = visit().getPrescriptionId() == null;
        if (!Ui.confirm(this, "Complete visit", "Complete this visit" + (noPrescription ? " without a prescription" : "")
                + "? The text can no longer be changed afterwards; test results can still be added.", "Complete visit")) return;
        c.visitService.completeVisit(id);
        app.show("Patient Queue");
        Ui.toast(app.getContentPane(), "Visit completed. You can call the next patient.");
    }

    private void requestTest() {
        FormDialog f = new FormDialog(this, "Request a test", null, "Request test");
        JComboBox<TestType> type = Ui.combo(List.of(TestType.values()), Fmt::words, "Choose a type");
        f.add("Type", type, null).check(() -> Dialogs.require(type, "Choose the type of test."));
        JTextField name = f.text("Test name", "For example CBC or chest X-ray.", "",
                t -> ClinicalValidation.requireText(t, "Test name", 60));
        f.onSubmit(() -> {
            MedicalTest t = c.consultationService.requestTest(id, Ui.chosen(type), name.getText());
            toast("Requested. " + t.getInstructions());
        });
        f.open();
    }

    private void recordResult(MedicalTest t) {
        FormDialog f = new FormDialog(this, "Record result", t.getName(), "Save result");
        JTextArea result = f.area("Result", "Up to 500 characters. It cannot be changed afterwards.", 4,
                text -> ClinicalValidation.requireText(text, "Result", 500));
        f.onSubmit(() -> c.consultationService.recordTestResult(id, t.getTestId(), result.getText()));
        f.open();
    }

    private void writePrescription() {
        FormDialog f = new FormDialog(this, "Write prescription", "Add one or more medications. It goes to the pharmacy at once.",
                "Send to pharmacy", 640);
        List<String> allergies = c.medicalRecordService.getRecord(visit().getPatientId()).getAllergies();
        if (!allergies.isEmpty()) {
            JTextArea warning = Ui.paragraph("Allergies: " + String.join(", ", allergies), 13, Theme.DANGER);
            warning.setFont(Theme.font(13, true));
            f.add(warning);
        }
        List<InventoryRow> catalogue = c.inventoryService.list("").stream().filter(r -> r.medication().isActive()).toList();
        List<ItemRequest> lines = new ArrayList<>();
        DataTable<ItemRequest> table = new DataTable<ItemRequest>(ItemRequest::medicationId)
                .column("Medication", 170, l -> c.medicationName(l.medicationId()))
                .column("Dosage", 90, ItemRequest::dosage)
                .column("Frequency", 110, ItemRequest::frequency)
                .column("Days", 50, ItemRequest::durationDays)
                .column("Quantity", 70, ItemRequest::quantity)
                .empty("Nothing added yet.");
        table.action("Remove from list", Theme.Kind.SECONDARY, l -> true, l -> { lines.remove(l); table.setRows(lines); });
        table.build("Medications of this prescription").setPreferredSize(new Dimension(300, 190));

        JComboBox<InventoryRow> medication = Ui.combo(catalogue, r -> r.name() + " (" + r.category() + ", "
                + (r.status() == StockStatus.OUT_OF_STOCK ? "out of stock" : r.quantity() + " in stock") + ")", "Choose a medication");
        JTextField dosage = new JTextField(), frequency = new JTextField(), days = new JTextField(), quantity = new JTextField(),
                instructions = new JTextField();
        JTextArea lineProblem = Ui.paragraph("", 12, Theme.DANGER);
        JPanel numbers = new JPanel(new GridLayout(2, 2, 10, 8));
        numbers.setOpaque(false);
        numbers.add(small("Dosage, for example 1 tablet", dosage));
        numbers.add(small("Frequency, for example twice daily", frequency));
        numbers.add(small("Duration in days (1 to 365)", days));
        numbers.add(small("Quantity (1 to 1000)", quantity));

        Ui.Job addLine = () -> {
            InventoryRow row = Ui.chosen(medication);
            if (row == null) throw new ValidationException("Choose a medication.");
            if (lines.stream().anyMatch(l -> l.medicationId().equals(row.medicationId())))
                throw new ValidationException("This medication is already in the list.");
            // The entity owns the rules; building one here reports a mistake before anything is sent.
            PrescriptionItem checked = new PrescriptionItem("CHECK", row.medicationId(), dosage.getText(), frequency.getText(),
                    Fmt.parseInt(days.getText(), "Duration"), instructions.getText(), Fmt.parseInt(quantity.getText(), "Quantity"));
            lines.add(new ItemRequest(row.medicationId(), checked.getDosage(), checked.getFrequency(),
                    checked.getDurationDays(), checked.getInstructions(), checked.getQuantity()));
            table.setRows(lines);
            medication.setSelectedIndex(0);
            for (JTextField t : List.of(dosage, frequency, days, quantity, instructions)) t.setText("");
            lineProblem.setText(checked.getQuantity() > row.quantity() ? "Added. Only " + row.quantity() + " of " + row.name()
                    + " are in stock, so the pharmacy may dispense it in parts." : "");
        };
        JButton add = Ui.button("Add to list", Theme.Kind.SECONDARY, () -> {
            try { addLine.run(); } catch (Exception e) { lineProblem.setText(Ui.message(e)); }
        });
        f.add(Ui.card(small("Medication", medication), numbers, small("Instructions (optional)", instructions), lineProblem, Ui.row(add)));
        f.add(table);
        f.onSubmit(() -> {
            if (Ui.chosen(medication) != null) addLine.run();       // a filled line that was not added yet
            if (lines.isEmpty()) throw new ValidationException("Add at least one medication.");
            c.consultationService.prescribe(id, lines);
        });
        if (f.open()) toast("Prescription sent to the pharmacy");
    }

    private static JPanel small(String name, JComponent field) {
        JLabel l = Ui.label(name, 12, true, Theme.NAVY);
        l.setLabelFor(field);
        return Ui.stack(3, l, field);
    }

    // ---------------- display ----------------

    @Override public void refresh() {
        Consultation x = visit();
        List<String> now = stored(x);
        List<JTextComponent> all = fields();
        for (int i = 0; i < all.size(); i++) {
            // Text the doctor is still typing is never overwritten by a refresh.
            if (all.get(i).getText().trim().equals(saved.get(i)) && !now.get(i).equals(all.get(i).getText())) all.get(i).setText(now.get(i));
            all.get(i).setEditable(!x.getStatus().isFinished());
        }
        saved = now;
        boolean open = !x.getStatus().isFinished();
        state.setText(Fmt.words(x.getStatus()) + (x.getCompletedAt() == null ? ", started " + Fmt.dateTime(x.getCreatedAt())
                : " on " + Fmt.dateTime(x.getCompletedAt())));
        save.setEnabled(open);
        complete.setEnabled(open);
        requestTest.setEnabled(open);
        prescribe.setEnabled(open && x.getPrescriptionId() == null);
        tests.setRows(x.getTests());

        prescription.removeAll();
        prescription.add(x.getPrescriptionId() == null ? Ui.muted("No prescription yet.") : describe(x.getPrescriptionId()));
        summary.removeAll();
        summary.add(summaryOf(x));
        revalidate();
        repaint();
    }

    private Component describe(String prescriptionId) {
        Prescription p = c.prescriptionService.get(prescriptionId);
        List<Component> lines = new ArrayList<>();
        lines.add(Ui.label(p.getId() + ", " + Fmt.words(p.getStatus()).toLowerCase(), 13, true, Theme.NAVY));
        for (PrescriptionItem i : p.getItems()) {
            lines.add(Ui.paragraph(c.medicationName(i.getMedicationId()) + ": " + i.getDosage() + ", " + i.getFrequency() + ", "
                    + i.getDurationDays() + " days, quantity " + i.getQuantity() + " (" + i.getDispensedQty() + " dispensed)"
                    + (i.getInstructions().isEmpty() ? "" : ". " + i.getInstructions()), 13, Theme.TEXT));
        }
        return Ui.stack(5, lines.toArray(Component[]::new));
    }

    private Component summaryOf(Consultation x) {
        Patient p = c.patientService.get(x.getPatientId());
        List<String> allergies = c.medicalRecordService.getRecord(p.getId()).getAllergies();
        String gender = p.getGender() == null ? "" : Fmt.words(p.getGender()) + ", ";
        JPanel patient = Ui.card(Ui.paragraph(p.getName(), 16, Theme.NAVY),
                Ui.paragraph(gender + p.getAge(LocalDate.now()) + " years, " + p.getId(), 12, Theme.MUTED),
                Ui.paragraph("Reason: " + c.appointmentService.get(x.getAppointmentId()).getReason(), 13, Theme.TEXT));
        JPanel allergyCard = Ui.card(Ui.heading("Allergies"),
                Ui.paragraph(allergies.isEmpty() ? "None recorded." : String.join(", ", allergies), 13,
                        allergies.isEmpty() ? Theme.MUTED : Theme.DANGER));
        if (is(Role.DOCTOR)) {
            JPanel buttons = Ui.row(Ui.button("Add", Theme.Kind.SECONDARY, () -> addAllergy(p)));
            if (!allergies.isEmpty()) buttons.add(Ui.button("Remove", Theme.Kind.SECONDARY, () -> removeAllergy(p, allergies)));
            allergyCard = Ui.stack(0, allergyCard, buttons);
        }
        List<Component> visits = new ArrayList<>();
        visits.add(Ui.heading("Previous visits"));
        c.consultationService.getHistory(p.getId()).stream().filter(v -> !v.getId().equals(id)).limit(8).forEach(v -> {
            visits.add(Ui.label(Fmt.date(v.getCreatedAt().toLocalDate()), 12, true, Theme.NAVY));
            visits.add(Ui.paragraph(v.getDiagnosis().isEmpty() ? Fmt.words(v.getStatus()) : v.getDiagnosis(), 12, Theme.MUTED));
        });
        if (visits.size() == 1) visits.add(Ui.paragraph(is(Role.DOCTOR) ? "None with you." : "None.", 12, Theme.MUTED));
        return Ui.stack(12, patient, allergyCard, Ui.card(visits.toArray(Component[]::new)));
    }

    private void addAllergy(Patient p) {
        FormDialog f = new FormDialog(this, "Add allergy", p.getName(), "Add allergy");
        JTextField name = f.text("Allergy", "For example penicillin.", "", t -> ClinicalValidation.requireText(t, "Allergy", 60));
        f.onSubmit(() -> c.medicalRecordService.addAllergy(p.getId(), name.getText()));
        f.open();
    }

    private void removeAllergy(Patient p, List<String> allergies) {
        FormDialog f = new FormDialog(this, "Remove allergy", "Only remove an allergy that was recorded by mistake.", "Remove allergy");
        JComboBox<String> which = Ui.combo(allergies, t -> t, "Choose");
        f.add("Allergy", which, null).check(() -> Dialogs.require(which, "Choose the allergy to remove."));
        f.onSubmit(() -> c.medicalRecordService.removeAllergy(p.getId(), Ui.chosen(which)));
        f.open();
    }
}
