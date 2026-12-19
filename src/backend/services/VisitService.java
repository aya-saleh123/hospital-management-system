package backend.services;

import backend.appointment.Appointment;
import backend.appointment.AppointmentService;
import backend.consultation.Consultation;
import backend.queue.QueueEntry;
import backend.queue.QueuePriority;
import backend.queue.QueueService;
import backend.queue.QueueStatus;
import exceptions.InvalidOperationException;
import exceptions.PersistenceException;

public class VisitService {
    private final AppointmentService appointments;
    private final QueueService queue;
    private final ConsultationOperations consultations;

    public VisitService(AppointmentService appointments, QueueService queue, ConsultationOperations consultations) {
        this.appointments = appointments;
        this.queue = queue;
        this.consultations = consultations;
    }

    public QueueEntry walkIn(String patientId, String doctorId, String reason, int priority)
            throws PersistenceException {
        QueuePriority.fromLevel(priority);
        Appointment booked = appointments.bookWalkIn(patientId, doctorId, reason);
        try {
            return queue.checkIn(booked.getId(), priority);
        } catch (PersistenceException | RuntimeException e) {
            try {
                appointments.cancel(booked.getId());
            } catch (PersistenceException | RuntimeException undo) {
                e.addSuppressed(undo);
            }
            throw e;
        }
    }


    public Consultation startVisit(String queueEntryId) throws PersistenceException {
        QueueEntry entry = queue.getEntry(queueEntryId);
        if (entry.getStatus() != QueueStatus.CALLED && entry.getStatus() != QueueStatus.IN_CONSULTATION) {
            throw new InvalidOperationException("Call the patient first.");
        }
        Consultation consultation = consultations.start(entry.getAppointmentId(), entry.getDoctorId());
        queue.syncWithAppointment(entry.getAppointmentId());
        return consultation;
    }


    public Consultation completeVisit(String consultationId) throws PersistenceException {
        Consultation completed = consultations.complete(consultationId);
        try {
            queue.syncWithAppointment(completed.getAppointmentId());
        } catch (PersistenceException e) {

            System.err.println("Queue entry not updated after " + consultationId + ": " + e.getMessage());
        }
        return completed;
    }
}