package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.BulkImportResult;
import com.zeezaglobal.gymmanagement.dto.MemberRequest;
import com.zeezaglobal.gymmanagement.dto.MembershipPlanResponse;
import com.zeezaglobal.gymmanagement.entity.Gender;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.GymPlan;
import com.zeezaglobal.gymmanagement.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Bulk-adds a gym's existing members from an Excel file. Every row becomes a member with an
 * active plan that ends on that member's own expiry date — the same as adding one existing
 * member by hand, just many at once. A bad row never blocks the rest: it is skipped and
 * reported, so the gym can fix the file and re-upload only the failed rows.
 */
@Service
@RequiredArgsConstructor
public class MemberBulkImportService {

    /** Columns the file must have, in the exact wording shown in the in-app help and the template. */
    public static final List<String> HEADERS = List.of(
            "First name", "Last name", "Email", "Phone", "Plan name", "Expiry date",
            "Join date", "Date of birth", "Gender", "Blood group",
            "Emergency contact name", "Emergency contact phone");

    private static final Set<String> REQUIRED = Set.of(
            "firstname", "lastname", "email", "phone", "planname", "expirydate");

    private static final int MAX_ROWS = 500;

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final MemberService memberService;
    private final MemberSubscriptionService subscriptionService;
    private final MembershipPlanService membershipPlanService;
    private final GymService gymService;
    private final TransactionTemplate transactionTemplate;

    public BulkImportResult importMembers(Long gymId, MultipartFile file) {
        Gym gym = gymService.getGymOrThrow(gymId);
        if (gym.effectivePlan() != GymPlan.PREMIUM) {
            throw new AccessDeniedException("Bulk add is a Premium feature.");
        }
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Choose an Excel file to upload");
        }
        String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (!filename.endsWith(".xlsx") && !filename.endsWith(".xls")) {
            throw new BadRequestException("Upload an Excel file (.xlsx or .xls)");
        }

        Map<String, Long> plansByName = new HashMap<>();
        for (MembershipPlanResponse plan : membershipPlanService.findActiveByGym(gymId)) {
            plansByName.put(normalize(plan.name()), plan.id());
        }

        List<BulkImportResult.RowError> errors = new ArrayList<>();
        Set<String> seenEmails = new HashSet<>();
        int totalRows = 0;
        int imported = 0;

        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new BadRequestException("The file has no sheets — download the template to see the format");
            }
            Sheet sheet = workbook.getSheetAt(0);
            Map<String, Integer> columns = readHeaders(sheet);
            List<String> missing = REQUIRED.stream()
                    .filter(key -> !columns.containsKey(key))
                    .sorted()
                    .map(key -> HEADERS.stream()
                            .filter(h -> normalize(h).equals(key))
                            .findFirst().orElse(key))
                    .toList();
            if (!missing.isEmpty()) {
                throw new BadRequestException("The file is missing these columns: " + String.join(", ", missing));
            }

            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row != null && !isBlankRow(row, columns)) {
                    totalRows++;
                }
            }
            if (totalRows > MAX_ROWS) {
                throw new BadRequestException("The file has more than " + MAX_ROWS + " members — split it and upload in parts");
            }
            totalRows = 0;

            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isBlankRow(row, columns)) {
                    continue;
                }
                totalRows++;
                int excelRow = r + 1;
                String email = cellString(row, columns.get("email"));
                try {
                    ParsedRow parsed = parseRow(row, columns, plansByName, seenEmails);
                    seenEmails.add(parsed.email().toLowerCase(Locale.ROOT));
                    transactionTemplate.executeWithoutResult(status -> {
                        var created = memberService.create(gymId, parsed.memberRequest());
                        subscriptionService.subscribeWithExpiry(gymId, created.id(), parsed.planId(), parsed.expiryDate());
                    });
                    imported++;
                } catch (RuntimeException e) {
                    errors.add(new BulkImportResult.RowError(excelRow, email == null ? "" : email,
                            messageOf(e)));
                }
            }
        } catch (IOException e) {
            throw new BadRequestException("Could not read the Excel file");
        }

        return new BulkImportResult(totalRows, imported, errors.size(), errors);
    }

    /** The downloadable template: the documented columns plus two example rows. */
    public byte[] buildTemplate() {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Members");
            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.size(); i++) {
                header.createCell(i).setCellValue(HEADERS.get(i));
            }
            String[][] examples = {
                    {"Aarav", "Sharma", "aarav@example.com", "+91 98765 43210", "Monthly", "2027-06-30",
                            "2026-01-15", "1998-04-12", "Male", "O+", "Meera Sharma", "+91 98765 43211"},
                    {"Diya", "Nair", "diya@example.com", "+91 98765 43212", "Quarterly", "2027-03-31",
                            "", "", "Female", "A+", "", ""},
            };
            for (int r = 0; r < examples.length; r++) {
                Row row = sheet.createRow(r + 1);
                for (int c = 0; c < examples[r].length; c++) {
                    row.createCell(c).setCellValue(examples[r][c]);
                }
            }
            for (int i = 0; i < HEADERS.size(); i++) {
                sheet.autoSizeColumn(i);
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not build the member import template", e);
        }
    }

    private Map<String, Integer> readHeaders(Sheet sheet) {
        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            throw new BadRequestException("The file has no header row — download the template to see the format");
        }
        Map<String, Integer> columns = new HashMap<>();
        for (Cell cell : headerRow) {
            String header = cellString(cell);
            if (header != null && !header.isBlank()) {
                columns.putIfAbsent(normalize(header), cell.getColumnIndex());
            }
        }
        return columns;
    }

    private ParsedRow parseRow(Row row, Map<String, Integer> columns, Map<String, Long> plansByName,
            Set<String> seenEmails) {
        String firstName = requiredCell(row, columns, "firstname", "First name");
        String lastName = requiredCell(row, columns, "lastname", "Last name");
        String email = requiredCell(row, columns, "email", "Email");
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            throw new BadRequestException("Email '" + email + "' is not a valid email address");
        }
        if (seenEmails.contains(email.toLowerCase(Locale.ROOT))) {
            throw new BadRequestException("Email '" + email + "' appears twice in this file");
        }
        String phone = requiredCell(row, columns, "phone", "Phone");
        String planName = requiredCell(row, columns, "planname", "Plan name");
        Long planId = plansByName.get(normalize(planName));
        if (planId == null) {
            throw new BadRequestException("Plan '" + planName + "' is not an active plan in this gym");
        }
        LocalDate expiryDate = requiredDate(row, columns, "expirydate", "Expiry date");
        if (expiryDate.isBefore(LocalDate.now())) {
            throw new BadRequestException("Expiry date " + expiryDate + " is in the past");
        }
        LocalDate joinDate = optionalDate(row, columns, "joindate", "Join date");
        if (joinDate == null) {
            joinDate = LocalDate.now();
        }
        LocalDate dateOfBirth = optionalDate(row, columns, "dateofbirth", "Date of birth");
        Gender gender = optionalGender(row, columns);

        MemberRequest request = new MemberRequest(
                firstName, lastName, email, phone,
                dateOfBirth, gender, null, null,
                cellString(row, columns.get("bloodgroup")),
                null,
                cellString(row, columns.get("emergencycontactname")),
                cellString(row, columns.get("emergencycontactphone")),
                null,
                false, null, joinDate);
        return new ParsedRow(request, planId, expiryDate, email);
    }

    private record ParsedRow(MemberRequest memberRequest, Long planId, LocalDate expiryDate, String email) {
    }

    private String requiredCell(Row row, Map<String, Integer> columns, String key, String label) {
        String value = cellString(row, columns.get(key));
        if (value == null || value.isBlank()) {
            throw new BadRequestException(label + " is required");
        }
        return value.trim();
    }

    private LocalDate requiredDate(Row row, Map<String, Integer> columns, String key, String label) {
        LocalDate date = readDate(row, columns.get(key));
        if (date == null) {
            throw new BadRequestException(label + " is required (YYYY-MM-DD)");
        }
        return date;
    }

    private LocalDate optionalDate(Row row, Map<String, Integer> columns, String key, String label) {
        LocalDate date = readDate(row, columns.get(key));
        if (date == null) {
            String raw = cellString(row, columns.get(key));
            if (raw != null && !raw.isBlank()) {
                throw new BadRequestException(label + " must be YYYY-MM-DD");
            }
        }
        return date;
    }

    private Gender optionalGender(Row row, Map<String, Integer> columns) {
        String raw = cellString(row, columns.get("gender"));
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Gender.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Gender must be Male, Female or Other");
        }
    }

    /** A date cell holds a real Excel date; a text cell must be YYYY-MM-DD. */
    private LocalDate readDate(Row row, Integer columnIndex) {
        if (columnIndex == null) {
            return null;
        }
        Cell cell = row.getCell(columnIndex);
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate();
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            // A bare number is not a date — the help says YYYY-MM-DD.
            return null;
        }
        String text = cellString(cell);
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text.trim(), DATE_FORMAT);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private boolean isBlankRow(Row row, Map<String, Integer> columns) {
        for (Integer index : columns.values()) {
            String value = cellString(row, index);
            if (value != null && !value.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private String cellString(Row row, Integer columnIndex) {
        if (columnIndex == null) {
            return null;
        }
        return cellString(row.getCell(columnIndex));
    }

    private String cellString(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return null;
        }
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield cell.getLocalDateTimeCellValue().toLocalDate().format(DATE_FORMAT);
                }
                double value = cell.getNumericCellValue();
                yield value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                try {
                    yield cell.getStringCellValue();
                } catch (IllegalStateException e) {
                    yield String.valueOf(cell.getNumericCellValue());
                }
            }
            default -> null;
        };
    }

    private String normalize(String value) {
        return value.toLowerCase(Locale.ROOT).replaceAll("[\\s_]+", "");
    }

    private String messageOf(RuntimeException e) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return "Could not add this member";
        }
        return message;
    }
}
