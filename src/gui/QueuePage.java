package gui;

import backend.consultation.Consultation;
import backend.hospital.Doctor;
import backend.hospital.Role;
import backend.queue.QueueEntry;
import backend.queue.QueuePriority;
import backend.queue.QueueStatus;
import backend.queue.QueueSummary;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Today's queue. Calling a patient and starting the consultation are two separate steps, because a
 * called patient may not answer.
 */
public class QueuePage extends Page {
    private static final long serialVersionUID = 1L;

    private final DataTable<QueueEntry> table;
    private final JPanel cards = new JPanel(new GridLayout(1, 4, 12, 0));
    private final JComboBox<Doctor> doctor;
    private JButton callNext;

    public QueuePage(MainFrame app) {
        super(app, "Patient Queue", "Checked-in patients of today. Urgent first, then high, then first come, first served.");
        boolean clinical = is(Role.DOCTOR, Role.ADMINISTRATOR), desk = is(Role.RECEPTIONIST, Role.ADMINISTRATOR);
        cards.setOpaque(false);
        doctor = Ui.combo(Dialogs.activeDoctors(c), Doctor::getName, "All doctors");
        doctor.addActionListener(e -> refresh());

        table = new DataTable<QueueEntry>(QueueEntry::getId)
                .column("Token", 70, QueueEntry::getTokenLabel)
                .column("Next", 60, this::position)
                .column("Patient", 170, q -> c.patientName(q.getPatientId()))
                .column("Doctor", 150, q -> c.doctorName(q.getDoctorId()))
                .badge("Priority", 90, QueueEntry::getPriorityLabel)
                .badge("Status", 120, QueueEntry::getStatus)
                .column("Waited (min)", 90, q -> (int) q.getWaitMinutes(LocalDateTime.now()))
                .empty("Nobody has checked in yet today.");
        if (desk) table.filter(Ui.labelled("Doctor", doctor));
        if (clinical) {
            table.action("Start consultation", Theme.Kind.PRIMARY, q -> q.getStatus() == QueueStatus.CALLED, this::start);
            table.action("Open consultation", Theme.Kind.SECONDARY, q -> q.getStatus() == QueueStatus.IN_CONSULTATION, this::start);
        }
        table.action("No response", Theme.Kind.SECONDARY, q -> q.getStatus() == QueueStatus.CALLED, q -> run(() -> {
            int missed = c.queueService.markNoResponse(q.getId()).getMissedCalls();
            toast(missed >= QueueEntry.MAX_MISSED_CALLS ? "Second missed call: the patient can only be skipped now"
                    : "Marked. Use \"Put back in queue\" if the patient returns");
        }));
        table.action("Put back in queue", Theme.Kind.SECONDARY, q -> q.getStatus() == QueueStatus.NO_RESPONSE
                && q.getMissedCalls() < QueueEntry.MAX_MISSED_CALLS, q -> run(() -> c.queueService.requeue(q.getId())));
        if (desk) {
            table.action("Change priority", Theme.Kind.SECONDARY, q -> q.getStatus() == QueueStatus.WAITING, this::changePriority);
        }
        table.action("Skip", Theme.Kind.DANGER, q -> q.getStatus() == QueueStatus.WAITING || q.getStatus() == QueueStatus.CALLED
                || q.getStatus() == QueueStatus.NO_RESPONSE, q -> {
            if (Ui.confirm(this, "Skip patient", "Remove " + c.patientName(q.getPatientId())
                    + " from today's queue? They cannot be put back.", "Skip patient"))
                run(() -> c.queueService.skipPatient(q.getId()));
        });
        table.onOpen(q -> { if (clinical && (q.getStatus() == QueueStatus.CALLED || q.getStatus() == QueueStatus.IN_CONSULTATION)) start(q); });

        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setOpaque(false);
        content.add(cards, BorderLayout.NORTH);
        content.add(table.build("Patient queue"), BorderLayout.CENTER);
        body(content);

        if (desk) {
            headerButton("Walk-in", Theme.Kind.SECONDARY, () -> {
                QueueEntry q = Dialogs.walkIn(this, c);
                if (q != null) { table.select(q.getId()); toast("Token " + q.getTokenLabel()); }
            });
            headerButton("Check in patient", is(Role.RECEPTIONIST) ? Theme.Kind.PRIMARY : Theme.Kind.SECONDARY, () -> {
                QueueEntry q = Dialogs.checkIn(this, c, null);
                if (q != null) { table.select(q.getId()); toast("Token " + q.getTokenLabel()); }
            });
        }
        if (clinical) callNext = headerButton("Call next patient", Theme.Kind.PRIMARY, this::callNext);
    }

    private String doctorId() {
        if (is(Role.DOCTOR)) return user.getDoctorId();
        Doctor d = Ui.chosen(doctor);
        return d == null ? null : d.getId();
    }

    private Object position(QueueEntry q) {
        return q.getStatus() == QueueStatus.WAITING ? c.queueService.getPosition(q.getId()) : null;
    }

    private void callNext() throws Exception {
        QueueEntry q = c.queueService.callNext(doctorId());
        table.select(q.getId());
        toast("Calling " + c.patientName(q.getPatientId()) + ", token " + q.getTokenLabel());
    }

    private void start(QueueEntry q) {
        run(() -> {
            Consultation visit = c.visitService.startVisit(q.getId());
            app.open(new ConsultationWorkspace(app, visit.getId()), "Consultations");
        });
    }

    private void changePriority(QueueEntry q) {
        FormDialog f = new FormDialog(this, "Change priority", c.patientName(q.getPatientId()) + ", token " + q.getTokenLabel(), "Save");
        JComboBox<QueuePriority> priority = Dialogs.priorities();
        priority.setSelectedItem(QueuePriority.fromLevel(q.getPriority()));
        f.add("Priority", priority, null);
        f.onSubmit(() -> c.queueService.changePriority(q.getId(), Ui.chosen(priority).getLevel()));
        f.open();
    }

    @Override public void refresh() {
        String id = doctorId();
        List<QueueEntry> entries = id == null ? c.queueService.getTodayQueue() : c.queueService.getDoctorQueue(id);
        table.setRows(entries);
        QueueSummary s = c.queueService.getSummary(id);
        cards.removeAll();
        cards.add(Ui.metric("Waiting", String.valueOf(s.waiting()), "not called yet"));
        cards.add(Ui.metric("Called", String.valueOf(s.called()), "on the way to the room"));
        cards.add(Ui.metric("In consultation", String.valueOf(s.inConsultation()), s.completed() + " finished today"));
        cards.add(Ui.metric("Average wait", s.averageWaitMinutes() + " min", "until the first call"));
        cards.revalidate();
        if (callNext != null) {
            callNext.setEnabled(id != null && s.waiting() > 0);
            callNext.setToolTipText(id == null ? "Choose a doctor above the table first"
                    : s.waiting() == 0 ? "Nobody is waiting" : "Ctrl+N");
        }
    }
}
