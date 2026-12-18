package gui;

import backend.appointment.*;
import backend.billing.BillingService;
import backend.consultation.*;
import backend.hospital.*;
import backend.pharmacy.*;
import backend.queue.QueueService;
import backend.services.*;
import exceptions.PersistenceException;
import filehandling.*;

public class AppContext {
    public final Access access = new Access();
    public final ChangeNotifier notifier = new ChangeNotifier();

    public final FileUserRepository users;
    public final FilePatientRepository patients;
    public final FileDoctorRepository doctors;
    public final FileDepartmentRepository departments;
    public final FileAppointmentRepository appointments;
    public final FileScheduleRepository schedules;
    public final FileQueueRepository queue;
    public final FileMedicationRepository medications;
    public final FileInventoryRepository inventory;
    public final FileConsultationRepository consultations;
    public final FilePrescriptionRepository prescriptions;
    public final FileMedicalRecordRepository medicalRecords;
    public final FileDispensingRepository dispensingRecords;
    public final FileInvoiceRepository invoices;

    public final UserService userService;
    public final PatientService patientService;
    public final DoctorService doctorService;
    public final DepartmentService departmentService;
    public final ScheduleService scheduleService;
    public final AppointmentService appointmentService;
    public final QueueService queueService;
    public final InventoryService inventoryService;
    public final PrescriptionService prescriptionService;
    public final MedicalRecordService medicalRecordService;
    public final ConsultationOperations consultationService;
    public final VisitService visitService;
    public final DispensingFacade dispensingFacade;
    public final BillingService billingService;

    public AppContext() throws PersistenceException {
        users = new FileUserRepository();
        patients = new FilePatientRepository();
        doctors = new FileDoctorRepository();
        departments = new FileDepartmentRepository();
        appointments = new FileAppointmentRepository();
        schedules = new FileScheduleRepository();
        queue = new FileQueueRepository();
        medications = new FileMedicationRepository();
        inventory = new FileInventoryRepository();
        consultations = new FileConsultationRepository();
        prescriptions = new FilePrescriptionRepository();
        medicalRecords = new FileMedicalRecordRepository();
        dispensingRecords = new FileDispensingRepository();
        invoices = new FileInvoiceRepository();

        userService = new UserService(users, access, notifier);
        patientService = new PatientService(patients, access, notifier);
        departmentService = new DepartmentService(departments, access, notifier);
        doctorService = new DoctorService(doctors, departments, access, notifier);
        scheduleService = new ScheduleService(schedules, doctorService, appointments, access, notifier);
        appointmentService = new AppointmentService(appointments, scheduleService, patientService,
                doctorService, departmentService, access, notifier);
        queueService = new QueueService(queue, appointmentService, access, notifier);
        inventoryService = new InventoryService(medications, inventory, access, notifier);
        prescriptionService = new PrescriptionService(prescriptions, inventoryService, access);
        medicalRecordService = new MedicalRecordService(medicalRecords, consultations, prescriptions,
                patientService, access, notifier);
        ConsultationOperations realConsultations = new ConsultationService(consultations, patientService,
                doctorService, appointments, medicalRecordService, prescriptionService, notifier);
        consultationService = new SecuredConsultationService(realConsultations, access);
        visitService = new VisitService(appointmentService, queueService, consultationService);
        dispensingFacade = new DispensingFacade(prescriptions, dispensingRecords, inventoryService,
                access, notifier);
        billingService = new BillingService(invoices, consultations, doctorService, prescriptionService,
                dispensingFacade, inventoryService, access, notifier);

        departmentService.addSampleDepartmentsIfEmpty();
        inventoryService.seedDemoMedicationsIfEmpty();

        // First-run demo accounts. Existing accounts and passwords are never overwritten.
        userService.createDefaultAdminIfMissing();
        if (userService.login("admin", "admin123")) {
            createIfMissing("recept", "recept123", Role.RECEPTIONIST);
            createIfMissing("pharmacist", "pharm123", Role.PHARMACIST);
            createIfMissing("accountant", "account123", Role.ACCOUNTANT);
            userService.logout();
        }
    }

    // Names for the screens; a record that no longer exists is shown by its ID.
    public String patientName(String id) { return patients.findById(id).map(Patient::getName).orElse(id); }
    public String doctorName(String id) { return doctors.findById(id).map(Doctor::getName).orElse(id); }
    public String departmentName(String id) { return departments.findById(id).map(Department::getName).orElse(id); }
    public String medicationName(String id) { return medications.findById(id).map(Medication::getName).orElse(id); }
    private void createIfMissing(String username, String password, Role role)
            throws PersistenceException {
        if (users.findByUsername(username).isEmpty()
                && users.findAll().stream().noneMatch(existing -> existing.getRole() == role)) {
            userService.createUser(username, password, role);
        }
    }
}
