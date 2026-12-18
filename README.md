# CareFlow

## Run
1. Open this folder in IntelliJ IDEA.
2. Set the project SDK to Java 17 or later (File > Project Structure > Project > SDK).
3. Run `src/Main.java` with the working directory at the project root, so `data/` is created there.

Existing `data/` files keep working: keep the folder, or delete it to start empty.

## First-run accounts
Created only when no account with that role exists:

| Role | Username | Password |
|---|---|---|
| Administrator | `admin` | `admin123` |
| Receptionist | `recept` | `recept123` |
| Pharmacist | `pharmacist` | `pharm123` |
| Accountant | `accountant` | `account123` |

Doctors register from the sign-in screen, or the administrator registers them.

## One patient from start to finish
1. Administrator: Doctors & Departments > Register doctor, then add working hours (the next screen).
2. Receptionist: Patients > Register patient.
3. Receptionist: Appointments > Book appointment (only free times are offered) and check in on the day, or Walk-in for a patient who is here now.
4. Doctor: Patient Queue > Call next patient > Start consultation. Write symptoms, vital signs, diagnosis, tests and prescription, then Complete visit.
5. Pharmacist: Prescriptions > Dispense or Reject each medication.
6. Accountant: Billing > Ready to invoice > Create invoice, then discount / add service / record payment.

## Rules worth knowing
- A doctor can have several working windows on one day. They may not overlap.
- Hours cannot be changed, paused or removed if that would leave a booked appointment outside of them.
- An appointment must end by the end of a window: with 09:00 to 17:00 and 30 minutes, the last start is 16:30.
- Walk-ins take the slot that is running now or the next free one today, inside the working hours.
- A visit with a prescription can be invoiced after the pharmacy has dispensed or rejected at least one medication.
- Passwords are stored as salted PBKDF2 hashes. Accounts from older data files are converted at their next sign-in.
- A damaged data file can be set aside at startup. It is renamed, not deleted.

## Keyboard
Ctrl+1 to Ctrl+9 open the pages, Ctrl+N the main button of a page, Ctrl+F its search, F5 reloads.
In a form, Enter submits and Esc cancels.

## Design patterns
| Pattern | Where |
|---|---|
| State | `backend/appointment/State*`, `backend/billing/*State` |
| Strategy | `backend/billing/*Discount` |
| Observer | `ChangeNotifier`, subscribed to by `gui/MainFrame` |
| Protection Proxy | `SecuredConsultationService` |
| Facade | `DispensingFacade`, `VisitService` |
| Factory | `MedicalTestFactory` |
| Builder | `Patient.Builder` |
| Chain of Responsibility | `backend/search` |

## Tests
Run the `main` method of each class in `src/test`. They use temporary folders and never touch `data/`.

- `AppointmentQueueTests`: booking, schedules, queue, failures, simultaneous users
- `Member3Tests`: consultation, prescriptions, pharmacy, permissions
- `WorkflowTests`: the whole patient journey, several windows a day, walk-ins, billing, passwords, damaged files
