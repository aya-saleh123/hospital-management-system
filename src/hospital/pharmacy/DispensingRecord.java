package hospital.pharmacy;

import hospital.Entity;

import java.time.LocalDateTime;

public class DispensingRecord extends Entity {
    static String id="DSP-001";
    //prescriptionId, prescriptionItemId	3and yara String	what was asked for (from M3)
    String medicationId;
    int requestedQty, dispensedQty;
    DispenseStatus status;
    RejectionReason reason;	//only for rejected or partial
    String pharmacistId;	//7a4oof 3and toka
    LocalDateTime dispensedAt;
    public DispensingRecord()
    {
        super("DSP-001");
    }
}
