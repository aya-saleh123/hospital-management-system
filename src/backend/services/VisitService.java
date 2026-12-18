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

/**
 * FACADE for a patient's visit. A visit touches three modules (appointment, queue, consultation) and
 * they must always agree; the screens call ONE method here instead of coordinating them.
 * Permissions are still checked by the services underneath.
 */
public class VisitService {
    private final AppointmentService appointments;
    private final QueueService queue;
    private final ConsultationOperations consultations;

    public VisitService(AppointmentService appointments, QueueService queue, ConsultationOperations consultations) {
        this.appointments = appointments;
        this.queue = queue;
        this.consultations = consultations;
    }

    /** A patient without a booking: takes the current (or next free) slot and joins the queue at once. */
    public QueueEntry walkIn(String patientId, String doctorId, String reason, int priority)
            throws PersistenceException {
        QueuePriority.fromLevel(priority);                          // refuse before anything is saved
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

    /**
     * The called patient entered the room: opens (or reopens) the consultation.
     * If the queue cannot be saved after the consultation was opened, pressing the button again
     * resumes the same consultation and repairs the queue.
     */
    public Consultation startVisit(String queueEntryId) throws PersistenceException {
        QueueEntry entry = queue.getEntry(queueEntryId);
        if (entry.getStatus() != QueueStatus.CALLED && entry.getStatus() != QueueStatus.IN_CONSULTATION) {
            throw new InvalidOperationException("Call the patient first.");
        }
        Consultation consultation = consultations.start(entry.getAppointmentId(), entry.getDoctorId());
        queue.syncWithAppointment(entry.getAppointmentId());
        return consultation;
    }

    /** Ends the consultation, the appointment and the queue entry, so the next patient can be called. */
    public Consultation completeVisit(String consultationId) throws PersistenceException {
        Consultation completed = consultations.complete(consultationId);
        try {
            queue.syncWithAppointment(completed.getAppointmentId());
        } catch (PersistenceException e) {
            // The visit itself is saved as completed; QueueService.callNext repairs the entry.
            System.err.println("Queue entry not updated after " + consultationId + ": " + e.getMessage());
        }
        return completed;
    }
}