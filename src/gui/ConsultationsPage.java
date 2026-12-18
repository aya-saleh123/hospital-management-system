package gui;

import backend.consultation.Consultation;
import backend.consultation.ConsultationStatus;
import backend.hospital.Patient;
import backend.hospital.Role;

import javax.swing.*;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** All consultations the user may see; opening one shows its workspace. */
public class ConsultationsPage extends Page {
    private static final long serialVersionUID = 1L;

    private final JTextField search = searchField("Search patient");
    private final JComboBox<ConsultationStatus> status = Ui.combo(List.of(ConsultationStatus.values()), Fmt::words, "All statuses");
    private final DataTable<Consultation> table;

    public ConsultationsPage(MainFrame app) {
        super(app, "Consultations", "Start a new one from the Patient Queue. Open one to write or read it.");
        status.addActionListener(e -> refresh());
        table = new DataTable<Consultation>(Consultation::getId)
                .column("ID", 80, Consultation::getId)
                .column("Started", 160, Consultation::getCreatedAt)
                .column("Patient", 160, x -> c.patientName(x.getPatientId()))
                .column("Doctor", 150, x -> c.doctorName(x.getDoctorId()))
                .column("Diagnosis", 200, Consultation::getDiagnosis)
                .badge("Status", 110, Consultation::getStatus)
                .filter(search, status)
                .empty("No consultations match.")
                .onOpen(this::open);
        table.action("Open", Theme.Kind.PRIMARY, x -> true, this::open);
        body(table.build("Consultations"));
    }

    private void open(Consultation x) { app.open(new ConsultationWorkspace(app, x.getId()), "Consultations"); }

    @Override public void refresh() {
        Set<String> patients = c.patientService.search(search.getText()).stream().map(Patient::getId).collect(Collectors.toSet());
        boolean all = search.getText().isBlank();
        ConsultationStatus wanted = Ui.chosen(status);
        table.setRows(c.consultations.findAll().stream()
                .filter(x -> is(Role.ADMINISTRATOR) || x.getDoctorId().equals(user.getDoctorId()))
                .filter(x -> wanted == null || x.getStatus() == wanted)
                .filter(x -> all || patients.contains(x.getPatientId()))
                .sorted(Comparator.comparing(Consultation::getCreatedAt).reversed())
                .toList());
    }
}
