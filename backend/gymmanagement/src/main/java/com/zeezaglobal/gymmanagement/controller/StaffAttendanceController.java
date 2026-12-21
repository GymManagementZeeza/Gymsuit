package com.zeezaglobal.gymmanagement.controller;

import com.zeezaglobal.gymmanagement.dto.StaffAttendanceDtos.PresentStaff;
import com.zeezaglobal.gymmanagement.dto.StaffAttendanceDtos.StaffAttendanceReport;
import com.zeezaglobal.gymmanagement.dto.StaffAttendanceDtos.Visit;
import com.zeezaglobal.gymmanagement.dto.StaffAttendanceDtos.VisitTimes;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import com.zeezaglobal.gymmanagement.service.StaffAttendanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/gyms/{gymId}/staff-attendance")
@RequiredArgsConstructor
public class StaffAttendanceController {

    private final StaffAttendanceService staffAttendanceService;

    /** Who from the staff is in the gym right now. */
    @GetMapping("/present")
    @PreAuthorize("@security.canViewGymActivity(#gymId)")
    public List<PresentStaff> present(@PathVariable Long gymId) {
        return staffAttendanceService.presentNow(gymId);
    }

    /** Attendance of the owner, managers and trainers over a period. */
    @GetMapping("/report")
    @PreAuthorize("@security.canManageStaff(#gymId)")
    public StaffAttendanceReport report(
            @PathVariable Long gymId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return staffAttendanceService.report(gymId, from, to);
    }

    /** Corrects a visit's check-in and check-out times. */
    @PutMapping("/visits/{visitId}")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public Visit adjust(@PathVariable Long gymId, @PathVariable Long visitId, @Valid @RequestBody VisitTimes times) {
        return staffAttendanceService.adjust(gymId, visitId, times.checkInTime(), times.checkOutTime());
    }

    /** Checks out someone who forgot to; the time defaults to now. */
    @PostMapping("/visits/{visitId}/checkout")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public Visit checkOut(
            @PathVariable Long gymId, @PathVariable Long visitId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime at) {
        return staffAttendanceService.checkOut(gymId, visitId, at);
    }
}
