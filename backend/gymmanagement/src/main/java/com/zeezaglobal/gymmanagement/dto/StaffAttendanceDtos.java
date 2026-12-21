package com.zeezaglobal.gymmanagement.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Response shapes for staff attendance. */
public final class StaffAttendanceDtos {

    private StaffAttendanceDtos() {
    }

    /** Someone from the staff who is in the gym right now. */
    public record PresentStaff(Long visitId, StaffKind kind, Long staffId, String name, String role, LocalDateTime checkInTime) {
    }

    public record Visit(Long id, LocalDateTime checkInTime, LocalDateTime checkOutTime, long minutes) {
    }

    /** One person's attendance over the report period. Minutes only count visits that were closed. */
    public record StaffReportRow(StaffKind kind, Long staffId, String name, String role, int daysPresent,
                                 long totalMinutes, List<Visit> visits) {
    }

    /** Corrected times for a visit; a null check-out leaves the visit open. */
    public record VisitTimes(@jakarta.validation.constraints.NotNull LocalDateTime checkInTime,
                             LocalDateTime checkOutTime) {
    }

    public record StaffAttendanceReport(LocalDate from, LocalDate to, List<StaffReportRow> rows) {
    }
}
