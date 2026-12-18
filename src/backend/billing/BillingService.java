package backend.billing;

import backend.consultation.Consultation;
import backend.consultation.ConsultationStatus;
import backend.consultation.MedicalTest;
import backend.consultation.PrescriptionStatus;
import backend.consultation.TestStatus;
import backend.hospital.Doctor;
import backend.hospital.Role;
import backend.pharmacy.DispensingFacade;
import backend.pharmacy.DispensingRecord;
import backend.pharmacy.InventoryService;
import backend.services.Access;
import backend.services.ChangeNotifier;
import backend.services.DoctorService;
import backend.services.PrescriptionService;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import exceptions.ValidationException;
import filehandling.FileConsultationRepository;
import filehandling.FileInvoiceRepository;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Invoices and payments (the Billing screen). The accountant generates an invoice for a
 * completed consultation, can add extra services or a discount while nothing is paid, and records
 * payments. It reuses the other modules instead of repeating them:
 *   FileConsultationRepository -> the visit and its tests (prices come from the tests themselves)
 *   DoctorService              -> the doctor's consultation fee
 *   PrescriptionService        -> has the pharmacy handled the prescription?
 *   DispensingFacade           -> what the pharmacy really handed over, at the price of that day
 *   InventoryService           -> the medication name for the invoice line
 * Same style as the other services: role check, check the input, change, save, announce.
 */
public class BillingService {
    private final FileInvoiceRepository invoices;
    private final FileConsultationRepository consultations;
    private final DoctorService doctors;
    private final PrescriptionService prescriptions;
    private final DispensingFacade dispensing;
    private final InventoryService inventory;
    private final Access access;
    private final ChangeNotifier notifier;

    public BillingService(FileInvoiceRepository invoices, FileConsultationRepository consultations,
                          DoctorService doctors, PrescriptionService prescriptions,
                          DispensingFacade dispensing, InventoryService inventory,
                          Access access, ChangeNotifier notifier) {
        this.invoices = invoices;
        this.consultations = consultations;
        this.doctors = doctors;
        this.prescriptions = prescriptions;
        this.dispensing = dispensing;
        this.inventory = inventory;
        this.access = access;
        this.notifier = notifier;
    }

    // ---------------- generate + edit (accountant) ----------------

    /**
     * Builds the invoice of a completed consultation:
     * consultation fee + every test that was not cancelled + every medication the pharmacy handed over.
     */
    public synchronized Invoice generateForConsultation(String consultationId) throws PersistenceException {
        access.requireRole(Role.ACCOUNTANT, Role.ADMINISTRATOR);

        Consultation consultation = consultations.findById(consultationId)
                .orElseThrow(() -> new NotFoundException("Consultation not found."));
        if (consultation.getStatus() != ConsultationStatus.COMPLETED) {
            throw new InvalidOperationException("Only a completed consultation can be invoiced.");
        }
        if (!invoices.findByConsultation(consultationId).isEmpty()) {
            throw new InvalidOperationException("This consultation already has an invoice.");
        }
        if (isWaitingForPharmacy(consultation)) {
            throw new InvalidOperationException("The pharmacy has not handled the prescription yet.");
        }

        Invoice invoice = new Invoice(invoices.generateId(), consultation.getPatientId(), consultationId);
        addConsultationFee(invoice, consultation);
        addTests(invoice, consultation);
        addMedication(invoice, consultation);

        return save(invoice);
    }

    /** An additional service (extra procedure, report ...). Only while nothing has been paid. */
    public synchronized Invoice addService(String invoiceId, String description, int quantity, double unitPrice)
            throws PersistenceException {
        access.requireRole(Role.ACCOUNTANT, Role.ADMINISTRATOR);
        Invoice invoice = find(invoiceId);
        invoice.addItem(new InvoiceItem(description, quantity, unitPrice));
        return save(invoice);
    }

    /** The screen passes new NoDiscount(), new FixedDiscount(50) or new PercentageDiscount(10). */
    public synchronized Invoice applyDiscount(String invoiceId, DiscountStrategy discount)
            throws PersistenceException {
        access.requireRole(Role.ACCOUNTANT, Role.ADMINISTRATOR);
        Invoice invoice = find(invoiceId);
        invoice.setDiscount(discount);
        return save(invoice);
    }

    /** "Process Payment" button: a full or a partial payment. */
    public synchronized Invoice recordPayment(String invoiceId, double amount, PaymentMethod method)
            throws PersistenceException {
        access.requireRole(Role.ACCOUNTANT, Role.ADMINISTRATOR);
        Invoice invoice = find(invoiceId);
        invoice.pay(new Payment(amount, method, access.getUser().getId()));
        return save(invoice);
    }

    // ---------------- reading ----------------

    /** A completed visit without an invoice. waitingForPharmacy = the prescription must be handled first. */
    public record Billable(Consultation consultation, boolean waitingForPharmacy) { }

    public List<Billable> getBillable() {
        access.requireRole(Role.ACCOUNTANT, Role.ADMINISTRATOR);
        return consultations.findByStatus(ConsultationStatus.COMPLETED).stream()
                .filter(c -> invoices.findByConsultation(c.getId()).isEmpty())
                .sorted(Comparator.comparing(Consultation::getCompletedAt))
                .map(c -> new Billable(c, isWaitingForPharmacy(c)))
                .toList();
    }

    /** Invoices created between the dates (both included), newest first. doctorId null = every doctor. */
    public List<Invoice> findInvoices(LocalDate from, LocalDate to, String doctorId) {
        access.requireRole(Role.ACCOUNTANT, Role.ADMINISTRATOR);
        if (to.isBefore(from)) {
            throw new ValidationException("The end date cannot be before the start date.");
        }
        return invoices.findAll().stream()
                .filter(i -> {
                    LocalDate day = i.getCreatedAt().toLocalDate();
                    return !day.isBefore(from) && !day.isAfter(to);
                })
                .filter(i -> belongsTo(i, doctorId))
                .sorted(Comparator.comparing(Invoice::getCreatedAt).reversed())
                .toList();
    }

    /** Money received on each day of the period (days without payments are 0). doctorId null = every doctor. */
    public SortedMap<LocalDate, Double> getRevenueByDay(LocalDate from, LocalDate to, String doctorId) {
        access.requireRole(Role.ACCOUNTANT, Role.ADMINISTRATOR);
        if (to.isBefore(from)) {
            throw new ValidationException("The end date cannot be before the start date.");
        }
        SortedMap<LocalDate, Double> days = new TreeMap<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) days.put(day, 0.0);
        invoices.findAll().stream()
                .filter(i -> belongsTo(i, doctorId))
                .flatMap(i -> i.getPayments().stream())
                .forEach(p -> days.computeIfPresent(p.getPaidAt().toLocalDate(), (d, sum) -> round(sum + p.getAmount())));
        return days;
    }

    private boolean belongsTo(Invoice invoice, String doctorId) {
        return doctorId == null || consultations.findById(invoice.getConsultationId())
                .map(c -> doctorId.equals(c.getDoctorId())).orElse(false);
    }

    private boolean isWaitingForPharmacy(Consultation consultation) {
        return consultation.getPrescriptionId() != null
                && prescriptions.get(consultation.getPrescriptionId()).getStatus() == PrescriptionStatus.PENDING;
    }

    public Invoice get(String invoiceId) {
        access.requireLogin();
        return find(invoiceId);
    }

    /** A patient's invoices, newest first (the "invoices" tab of the patient file). */
    public List<Invoice> getByPatient(String patientId) {
        access.requireLogin();
        return invoices.findByPatient(patientId).stream()
                .sorted(Comparator.comparing(Invoice::getCreatedAt).reversed())
                .toList();
    }

    /** Invoices that still have a balance, oldest first. */
    public List<Invoice> getUnpaid() {
        access.requireRole(Role.ACCOUNTANT, Role.ADMINISTRATOR);
        return invoices.findUnpaid().stream()
                .sorted(Comparator.comparing(Invoice::getCreatedAt))
                .toList();
    }

    /** Total still owed on all unpaid invoices. */
    public double getOutstandingTotal() {
        return round(getUnpaid().stream().mapToDouble(Invoice::getRemaining).sum());
    }

    /** Money received on that day (dashboard "Revenue Today"). */
    public double getRevenueOn(LocalDate date) {
        access.requireRole(Role.ACCOUNTANT, Role.ADMINISTRATOR);
        return round(invoices.findAll().stream()
                .flatMap(i -> i.getPayments().stream())
                .filter(p -> p.getPaidAt().toLocalDate().equals(date))
                .mapToDouble(Payment::getAmount)
                .sum());
    }

    // ---------------- helpers ----------------

    private void addConsultationFee(Invoice invoice, Consultation consultation) {
        Doctor doctor = doctors.get(consultation.getDoctorId());
        invoice.addItem(new InvoiceItem("Consultation fee", 1, doctor.getConsultationFee()));
    }

    /** Each test brings its own price; cancelled tests are not charged. */
    private void addTests(Invoice invoice, Consultation consultation) {
        for (MedicalTest test : consultation.getTests()) {
            if (test.getStatus() != TestStatus.CANCELLED) {
                invoice.addItem(new InvoiceItem(test.getName() + " (" + test.getType() + ")", 1, test.getPrice()));
            }
        }
    }

    /** Only what was really handed over is charged: partial and rejected lines are billed correctly. */
    private void addMedication(Invoice invoice, Consultation consultation) {
        if (consultation.getPrescriptionId() == null) {
            return;
        }
        for (DispensingRecord record : dispensing.getHistory(consultation.getPrescriptionId())) {
            if (record.getDispensedQty() > 0) {
                String name = inventory.getMedication(record.getMedicationId()).getName();
                invoice.addItem(new InvoiceItem("Medication: " + name, record.getDispensedQty(), record.getUnitPrice()));
            }
        }
    }

    private Invoice find(String invoiceId) {
        return invoices.findById(invoiceId).orElseThrow(() -> new NotFoundException("Invoice not found."));
    }

    private Invoice save(Invoice invoice) throws PersistenceException {
        invoices.save(invoice);
        notifier.announce(invoice);
        return invoice;
    }

    private static double round(double value) { return Math.round(value * 100) / 100.0; }
}
