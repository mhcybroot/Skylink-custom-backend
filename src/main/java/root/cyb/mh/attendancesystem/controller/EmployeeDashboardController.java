package root.cyb.mh.attendancesystem.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.servlet.http.HttpServletResponse;

import root.cyb.mh.attendancesystem.model.*;
import root.cyb.mh.attendancesystem.repository.AttendanceLogRepository;
import root.cyb.mh.attendancesystem.repository.EmployeeRepository;
import root.cyb.mh.attendancesystem.repository.WorkScheduleRepository;
import root.cyb.mh.attendancesystem.service.PdfExportService;
import root.cyb.mh.attendancesystem.service.ReportService;

import java.security.Principal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import root.cyb.mh.attendancesystem.dto.DailyAttendanceDto;
import root.cyb.mh.attendancesystem.dto.MonthlySummaryDto;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

@Controller
public class EmployeeDashboardController {

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private AttendanceLogRepository attendanceLogRepository;

    @Autowired
    private WorkScheduleRepository workScheduleRepository;

    @Autowired
    private root.cyb.mh.attendancesystem.repository.LeaveRequestRepository leaveRequestRepository;

    @Autowired
    private root.cyb.mh.attendancesystem.service.LeaveService leaveService;

    @Autowired
    private root.cyb.mh.attendancesystem.repository.PublicHolidayRepository publicHolidayRepository;

    @Autowired
    private ReportService reportService;

    @Autowired
    private PdfExportService pdfExportService;

    @Autowired
    private root.cyb.mh.attendancesystem.service.BadgeService badgeService;

    @Autowired
    private root.cyb.mh.attendancesystem.repository.AdvanceSalaryRepository advanceSalaryRepository;

    @Autowired
    private root.cyb.mh.attendancesystem.repository.EmployeeDailyWorkStatusRepository employeeDailyWorkStatusRepository;

    @Autowired
    private root.cyb.mh.attendancesystem.repository.SharedResourceRepository sharedResourceRepository;

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @GetMapping("/employee/dashboard")
    public String dashboard(Model model, Principal principal) {
        String employeeId = principal.getName();
        Employee employee = employeeRepository.findById(employeeId).orElse(new Employee());

        // 1. Basic Employee Info
        model.addAttribute("employee", employee);

        // Daily Work Status
        root.cyb.mh.attendancesystem.model.EmployeeDailyWorkStatus dailyStatus = employeeDailyWorkStatusRepository
                .findByEmployeeIdAndDate(employeeId, LocalDate.now())
                .orElse(new root.cyb.mh.attendancesystem.model.EmployeeDailyWorkStatus(employeeId, LocalDate.now()));
        model.addAttribute("dailyStatus", dailyStatus);

        // 2. Shift / Schedule Info (Today's Effective Schedule)
        WorkSchedule globalSchedule = workScheduleRepository.findAll().stream().findFirst().orElse(new WorkSchedule());
        WorkSchedule todaySchedule = reportService.resolveSchedule(employeeId, LocalDate.now(), globalSchedule);
        model.addAttribute("workSchedule", todaySchedule);

        // 3. Recent Logs (Last 10)
        List<AttendanceLog> allLogs = attendanceLogRepository.findByEmployeeId(employeeId);
        List<AttendanceLog> recentLogs = allLogs.stream()
                .sorted((a, b) -> b.getTimestamp().compareTo(a.getTimestamp()))
                .limit(10)
                .collect(Collectors.toList());
        model.addAttribute("recentLogs", recentLogs);

        // 4. Monthly Stats (Using ReportService for Dynamic Logic)
        LocalDate now = LocalDate.now();
        root.cyb.mh.attendancesystem.dto.EmployeeMonthlyDetailDto monthlyReport = reportService
                .getEmployeeMonthlyReport(
                        employeeId, now.getYear(), now.getMonthValue());

        if (monthlyReport != null) {
            model.addAttribute("daysPresent", monthlyReport.getTotalPresent());
            model.addAttribute("lateCount", monthlyReport.getTotalLates());
            model.addAttribute("earlyCount", monthlyReport.getTotalEarlyLeaves());
            model.addAttribute("leaveCount", monthlyReport.getTotalLeaves());

            // Calculate Badges
            List<String> badges = badgeService.calculateBadges(monthlyReport, null);
            model.addAttribute("badges", badges);
        } else {
            model.addAttribute("daysPresent", 0);
            model.addAttribute("lateCount", 0);
            model.addAttribute("earlyCount", 0);
            model.addAttribute("leaveCount", 0);
            model.addAttribute("badges", new java.util.ArrayList<>());
        }

        // 5. Leave Quota Stats (Split into Sick and Casual Quotas)
        root.cyb.mh.attendancesystem.dto.EmployeeLeaveQuotaDto quotaDto = 
            leaveService.calculateEmployeeQuota(employee, now);
        model.addAttribute("leaveQuota", quotaDto);
        model.addAttribute("annualQuota", quotaDto.getAnnualQuota());
        model.addAttribute("yearlyLeavesTaken", quotaDto.getYearlyLeavesTaken());
        model.addAttribute("paidLeavesTaken", quotaDto.getPaidLeavesTaken());
        model.addAttribute("unpaidLeavesTaken", quotaDto.getUnpaidLeavesTaken());

        List<LeaveRequest> recentLeaves = leaveRequestRepository.findByEmployeeIdOrderByCreatedAtDesc(employeeId);
        model.addAttribute("recentLeaves", recentLeaves);

        // 6. Next Holiday Countdown
        java.time.LocalDate today = java.time.LocalDate.now();
        java.util.Optional<root.cyb.mh.attendancesystem.model.PublicHoliday> nextHoliday = publicHolidayRepository
                .findAll().stream()
                .filter(h -> h.getDate().isAfter(today))
                .sorted(java.util.Comparator.comparing(root.cyb.mh.attendancesystem.model.PublicHoliday::getDate))
                .findFirst();

        if (nextHoliday.isPresent()) {
            long daysUntil = java.time.temporal.ChronoUnit.DAYS.between(today, nextHoliday.get().getDate());
            model.addAttribute("nextHoliday", nextHoliday.get());
            model.addAttribute("daysUntilHoliday", daysUntil);
        } else {
            model.addAttribute("nextHoliday", null);
        }

        // 7. Advance Salary Requests (Sorted Recent First)
        List<AdvanceSalaryRequest> myRequests = advanceSalaryRepository.findByEmployeeId(employeeId);
        // Sort descending
        myRequests.sort((a, b) -> b.getRequestDate().compareTo(a.getRequestDate()));
        model.addAttribute("advanceRequests", myRequests);

        // --- INSPIRATION METRICS (Global) ---
        // Fetch Global Data for Leaderboards
        List<Employee> allEmployees = employeeRepository.findAll();
        List<String> guestIds = allEmployees.stream().filter(Employee::isGuest).map(Employee::getId)
                .collect(Collectors.toList());

        // Employee Dashboard Birthday Counter
        root.cyb.mh.attendancesystem.controller.DashboardController.BirthdayDto nextBirthday = allEmployees.stream()
                .filter(e -> e.getDateOfBirth() != null)
                .map(e -> new root.cyb.mh.attendancesystem.controller.DashboardController.BirthdayDto(e.getName(), e.getDateOfBirth(), today))
                .min(Comparator.comparing(root.cyb.mh.attendancesystem.controller.DashboardController.BirthdayDto::getNextBirthday))
                .orElse(null);

        model.addAttribute("nextBirthday", nextBirthday);
        if (nextBirthday != null) {
            long daysUntilBirthday = java.time.temporal.ChronoUnit.DAYS.between(today, nextBirthday.getNextBirthday());
            model.addAttribute("daysUntilBirthday", daysUntilBirthday);
        }

        // Daily Report for Global Stats
        List<DailyAttendanceDto> dailyReport = reportService
                .getDailyReport(now, null, null, org.springframework.data.domain.PageRequest.of(0, 5000)).getContent();

        // 1. Early Birds
        List<DailyAttendanceDto> earlyBirds = dailyReport.stream()
                .filter(d -> !guestIds.contains(d.getEmployeeId()))
                .filter(d -> d.getInTime() != null)
                .sorted(Comparator.comparing(DailyAttendanceDto::getInTime))
                .limit(5)
                .collect(Collectors.toList());
        model.addAttribute("earlyBirds", earlyBirds);

        // 2. Department Champion
        Map<String, List<DailyAttendanceDto>> byDept = dailyReport.stream()
                .filter(d -> d.getDepartmentName() != null && !d.getDepartmentName().equals("Unassigned"))
                .collect(Collectors.groupingBy(DailyAttendanceDto::getDepartmentName));

        String championDept = "N/A";
        double maxPercent = -1.0;
        for (Map.Entry<String, List<DailyAttendanceDto>> entry : byDept.entrySet()) {
            if (entry.getKey().equalsIgnoreCase("Guest"))
                continue;
            long deptTotal = entry.getValue().size();
            if (deptTotal == 0)
                continue;
            long deptPresent = entry.getValue().stream()
                    .filter(d -> d.getStatus().contains("PRESENT") || d.getStatus().contains("LATE")
                            || d.getStatus().contains("EARLY"))
                    .count();
            double percent = (double) deptPresent / deptTotal;
            if (percent > maxPercent) {
                maxPercent = percent;
                championDept = entry.getKey();
            }
        }
        if (maxPercent <= 0) {
            championDept = "No Data";
            maxPercent = 0;
        }
        model.addAttribute("championDept", championDept);
        model.addAttribute("championPercent", Math.round(maxPercent * 100));

        // 3. Health Score
        long onTimeCount = dailyReport.stream()
                .filter(d -> d.getStatus().contains("PRESENT") || d.getStatus().equals("EARLY LEAVE"))
                .filter(d -> !d.getStatus().contains("LATE"))
                .count();
        long totalPresentCalculated = dailyReport.stream()
                .filter(d -> d.getStatus().contains("PRESENT") || d.getStatus().contains("LATE")
                        || d.getStatus().contains("EARLY"))
                .count();
        int healthScore = totalPresentCalculated > 0 ? (int) ((onTimeCount * 100) / totalPresentCalculated) : 0;
        model.addAttribute("healthScore", healthScore);

        // 4. Punctuality Stars & Streak
        List<Integer> monthList = java.util.Collections.singletonList(now.getMonthValue());
        List<MonthlySummaryDto> monthlyStats = reportService.getMonthlyReport(now.getYear(), monthList, null,
                org.springframework.data.domain.PageRequest.of(0, 1000)).getContent();

        List<MonthlySummaryDto> punctualityStars = monthlyStats.stream()
                .filter(d -> !guestIds.contains(d.getEmployeeId()))
                .sorted(Comparator.comparingInt(MonthlySummaryDto::getPresentCount).reversed()
                        .thenComparingInt(MonthlySummaryDto::getLateCount))
                .limit(5)
                .collect(Collectors.toList());
        model.addAttribute("punctualityStars", punctualityStars);

        MonthlySummaryDto streakTop = punctualityStars.isEmpty() ? null : punctualityStars.get(0);
        model.addAttribute("streakEmployee", streakTop);

        // 5. Shared Resources
        java.util.List<root.cyb.mh.attendancesystem.model.SharedResource> sharedResources = sharedResourceRepository
                .findByEmployeeId(employeeId);
        model.addAttribute("sharedResources", sharedResources);

        return "employee-dashboard";
    }

    @GetMapping("/employee/attendance/history")
    public String attendanceHistory(
            @RequestParam(name = "period", required = false) String period,
            @RequestParam(name = "year", required = false) Integer year,
            @RequestParam(name = "month", required = false) Integer month,
            Model model, Principal principal) {

        String employeeId = principal.getName();
        LocalDate now = LocalDate.now();
        LocalDate startDate;
        LocalDate endDate;

        // Determine Dates based on Period
        if ("3M".equals(period)) {
            endDate = now;
            startDate = now.minusMonths(2).withDayOfMonth(1); // Current + prev 2
        } else if ("6M".equals(period)) {
            endDate = now;
            startDate = now.minusMonths(5).withDayOfMonth(1);
        } else if ("1Y".equals(period)) {
            endDate = now;
            startDate = now.minusMonths(11).withDayOfMonth(1);
        } else {
            // Specific Month (Default)
            if (year == null)
                year = now.getYear();
            if (month == null)
                month = now.getMonthValue();

            startDate = LocalDate.of(year, month, 1);
            endDate = startDate.withDayOfMonth(startDate.lengthOfMonth());
            period = "MONTH"; // Default marker
        }

        // Fetch Range Data
        root.cyb.mh.attendancesystem.dto.EmployeeRangeReportDto rangeData = reportService
                .getEmployeeRangeReport(employeeId, startDate, endDate);

        // Fetch Daily Shift Work Status Data (Start Work / Break / End Work)
        java.util.List<root.cyb.mh.attendancesystem.model.EmployeeDailyWorkStatus> shiftList = employeeDailyWorkStatusRepository
                .findByEmployeeIdAndDateBetween(employeeId, startDate, endDate);
        java.util.Map<String, java.util.Map<String, Object>> shiftDataMap = new java.util.HashMap<>();
        java.time.format.DateTimeFormatter shiftTimeFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
        for (root.cyb.mh.attendancesystem.model.EmployeeDailyWorkStatus ws : shiftList) {
            if (ws.getDate() == null) continue;
            java.util.Map<String, Object> entry = new java.util.HashMap<>();
            entry.put("start", ws.getWorkStartTime() != null ? ws.getWorkStartTime().format(shiftTimeFmt) : "");
            entry.put("end", ws.getWorkEndTime() != null ? ws.getWorkEndTime().format(shiftTimeFmt) : "");
            int breakSecs = ws.getTotalBreakSeconds();
            entry.put("breakSecs", breakSecs);
            long netWorkedSecs = 0;
            if (ws.getWorkStartTime() != null && ws.getWorkEndTime() != null
                    && ws.getWorkEndTime().isAfter(ws.getWorkStartTime())) {
                long grossSecs = java.time.Duration.between(ws.getWorkStartTime(), ws.getWorkEndTime()).getSeconds();
                netWorkedSecs = Math.max(0, grossSecs - breakSecs);
            }
            entry.put("netWorkedSecs", netWorkedSecs);
            entry.put("status", ws.getStatus() != null ? ws.getStatus().name() : "");
            shiftDataMap.put(ws.getDate().toString(), entry);
        }

        model.addAttribute("data", rangeData);
        model.addAttribute("shiftDataMap", shiftDataMap);
        model.addAttribute("appToday", now.toString());
        model.addAttribute("selectedPeriod", period);
        model.addAttribute("selectedYear", year);
        model.addAttribute("selectedMonth", month);
        model.addAttribute("activeLink", "history");

        return "employee-attendance-history";
    }

    @GetMapping("/employee/report/monthly/download")
    public void downloadAttendanceReport(
            @RequestParam(name = "period", required = false) String period,
            @RequestParam(name = "year", required = false) Integer year,
            @RequestParam(name = "month", required = false) Integer month,
            HttpServletResponse response, Principal principal) throws Exception {

        String employeeId = principal.getName();
        LocalDate now = LocalDate.now();
        LocalDate startDate;
        LocalDate endDate;

        // Determine Dates (Same logic as View)
        if ("3M".equals(period)) {
            endDate = now;
            startDate = now.minusMonths(2).withDayOfMonth(1);
        } else if ("6M".equals(period)) {
            endDate = now;
            startDate = now.minusMonths(5).withDayOfMonth(1);
        } else if ("1Y".equals(period)) {
            endDate = now;
            startDate = now.minusMonths(11).withDayOfMonth(1);
        } else {
            // Specific Month (Default)
            if (year == null)
                year = now.getYear();
            if (month == null)
                month = now.getMonthValue();

            startDate = LocalDate.of(year, month, 1);
            endDate = startDate.withDayOfMonth(startDate.lengthOfMonth());
            period = "MONTH_" + month + "_" + year;
        }

        // 1. Get Range Data
        root.cyb.mh.attendancesystem.dto.EmployeeRangeReportDto reportData = reportService
                .getEmployeeRangeReport(employeeId, startDate, endDate);

        if (reportData == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Employee data not found");
            return;
        }

        // 2. Fetch Shift Work Status data (Start Work / Break / End Work)
        java.util.List<root.cyb.mh.attendancesystem.model.EmployeeDailyWorkStatus> shiftList = employeeDailyWorkStatusRepository
                .findByEmployeeIdAndDateBetween(employeeId, startDate, endDate);
        java.util.Map<String, java.util.Map<String, Object>> shiftDataMap = new java.util.HashMap<>();
        java.time.format.DateTimeFormatter shiftTimeFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
        for (root.cyb.mh.attendancesystem.model.EmployeeDailyWorkStatus ws : shiftList) {
            if (ws.getDate() == null) continue;
            java.util.Map<String, Object> entry = new java.util.HashMap<>();
            entry.put("start", ws.getWorkStartTime() != null ? ws.getWorkStartTime().format(shiftTimeFmt) : "");
            entry.put("end", ws.getWorkEndTime() != null ? ws.getWorkEndTime().format(shiftTimeFmt) : "");
            int breakSecs = ws.getTotalBreakSeconds();
            entry.put("breakSecs", breakSecs);
            long netWorkedSecs = 0;
            if (ws.getWorkStartTime() != null && ws.getWorkEndTime() != null
                    && ws.getWorkEndTime().isAfter(ws.getWorkStartTime())) {
                long grossSecs = java.time.Duration.between(ws.getWorkStartTime(), ws.getWorkEndTime()).getSeconds();
                netWorkedSecs = Math.max(0, grossSecs - breakSecs);
            }
            entry.put("netWorkedSecs", netWorkedSecs);
            entry.put("status", ws.getStatus() != null ? ws.getStatus().name() : "");
            shiftDataMap.put(ws.getDate().toString(), entry);
        }

        // 3. Generate redesigned A4 PDF using Range + Shift Data
        byte[] pdfBytes = pdfExportService.exportEmployeeRangeReport(reportData, shiftDataMap);

        // 3. Write Response
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition",
                "attachment; filename=Attendance_Report_" + period + "_" + System.currentTimeMillis() + ".pdf");
        response.getOutputStream().write(pdfBytes);
    }

    @PostMapping("/employee/profile/upload")
    public String uploadProfilePicture(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "redirectTo", defaultValue = "/employee/dashboard") String redirectTo,
            org.springframework.web.servlet.mvc.support.RedirectAttributes redirectAttributes,
            Principal principal) {
        String safeRedirect = "/employee/profile".equals(redirectTo) ? "/employee/profile" : "/employee/dashboard";
        if (!file.isEmpty()) {
            try {
                String uploadDir = "uploads/";
                java.io.File directory = new java.io.File(uploadDir);
                if (!directory.exists()) {
                    directory.mkdirs();
                }

                String fileName = UUID.randomUUID().toString() + "_" + file.getOriginalFilename();
                Path path = Paths.get(uploadDir + fileName);
                Files.copy(file.getInputStream(), path, StandardCopyOption.REPLACE_EXISTING);

                String employeeId = principal.getName();
                Employee employee = employeeRepository.findById(employeeId).orElse(null);
                if (employee != null) {
                    employee.setAvatarPath("/uploads/" + fileName);
                    employeeRepository.save(employee);
                    redirectAttributes.addFlashAttribute("success", "Profile photo updated successfully.");
                }
            } catch (IOException e) {
                e.printStackTrace();
                redirectAttributes.addFlashAttribute("error", "Could not upload profile photo. Please try again.");
            }
        } else {
            redirectAttributes.addFlashAttribute("error", "Please select an image file to upload.");
        }
        return "redirect:" + safeRedirect;
    }

    @PostMapping("/employee/cover/upload")
    public String uploadCoverPhoto(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "redirectTo", defaultValue = "/employee/dashboard") String redirectTo,
            org.springframework.web.servlet.mvc.support.RedirectAttributes redirectAttributes,
            Principal principal) {
        String safeRedirect = "/employee/profile".equals(redirectTo) ? "/employee/profile" : "/employee/dashboard";
        if (file == null || file.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Please select an image file for your cover photo.");
            return "redirect:" + safeRedirect;
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentType.toLowerCase().startsWith("image/")) {
            redirectAttributes.addFlashAttribute("error", "Only image files are allowed for cover photos.");
            return "redirect:" + safeRedirect;
        }
        if (file.getSize() > 5L * 1024L * 1024L) {
            redirectAttributes.addFlashAttribute("error", "Cover photo must be 5 MB or smaller.");
            return "redirect:" + safeRedirect;
        }
        try {
            String uploadDir = "uploads/";
            java.io.File directory = new java.io.File(uploadDir);
            if (!directory.exists()) {
                directory.mkdirs();
            }
            String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename().replaceAll("[^a-zA-Z0-9._-]", "_") : "cover.jpg";
            String fileName = "cover_" + UUID.randomUUID().toString() + "_" + originalName;
            Path path = Paths.get(uploadDir + fileName);
            Files.copy(file.getInputStream(), path, StandardCopyOption.REPLACE_EXISTING);

            String employeeId = principal.getName();
            Employee employee = employeeRepository.findById(employeeId).orElse(null);
            if (employee != null) {
                employee.setCoverPhotoPath("/uploads/" + fileName);
                employee.setCoverPhotoPosY(50);
                employeeRepository.save(employee);
                redirectAttributes.addFlashAttribute("success", "Cover photo updated successfully.");
            }
        } catch (IOException e) {
            e.printStackTrace();
            redirectAttributes.addFlashAttribute("error", "Could not upload cover photo. Please try again.");
        }
        return "redirect:" + safeRedirect;
    }

    @PostMapping("/employee/cover/remove")
    public String removeCoverPhoto(
            @RequestParam(value = "redirectTo", defaultValue = "/employee/dashboard") String redirectTo,
            org.springframework.web.servlet.mvc.support.RedirectAttributes redirectAttributes,
            Principal principal) {
        String safeRedirect = "/employee/profile".equals(redirectTo) ? "/employee/profile" : "/employee/dashboard";
        String employeeId = principal.getName();
        Employee employee = employeeRepository.findById(employeeId).orElse(null);
        if (employee != null) {
            employee.setCoverPhotoPath(null);
            employee.setCoverPhotoPosY(null);
            employeeRepository.save(employee);
            redirectAttributes.addFlashAttribute("success", "Cover photo removed.");
        }
        return "redirect:" + safeRedirect;
    }

    @PostMapping("/employee/cover/position")
    @org.springframework.web.bind.annotation.ResponseBody
    public org.springframework.http.ResponseEntity<java.util.Map<String, Object>> updateCoverPosition(
            @RequestParam("posY") int posY,
            Principal principal) {
        if (principal == null) {
            return org.springframework.http.ResponseEntity.status(401).build();
        }
        Employee employee = employeeRepository.findById(principal.getName()).orElse(null);
        if (employee == null) {
            return org.springframework.http.ResponseEntity.status(404).build();
        }
        int clamped = Math.max(0, Math.min(100, posY));
        employee.setCoverPhotoPosY(clamped);
        employeeRepository.save(employee);
        return org.springframework.http.ResponseEntity.ok(java.util.Map.of("posY", clamped));
    }

    @GetMapping("/employee/profile")
    public String employeeProfile(Model model, Principal principal) {
        String employeeId = principal.getName();
        Employee employee = employeeRepository.findById(employeeId).orElse(null);
        if (employee == null) {
            return "redirect:/login";
        }
        root.cyb.mh.attendancesystem.dto.EmployeeLeaveQuotaDto quotaDto = leaveService.calculateEmployeeQuota(employee, LocalDate.now());
        model.addAttribute("employee", employee);
        model.addAttribute("leaveQuota", quotaDto);
        return "employee-profile";
    }

    @PostMapping("/employee/profile/update")
    public String updateEmployeeProfile(
            @RequestParam(value = "email", required = false) String email,
            @RequestParam(value = "dateOfBirth", required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate dateOfBirth,
            org.springframework.web.servlet.mvc.support.RedirectAttributes redirectAttributes,
            Principal principal) {
        String employeeId = principal.getName();
        Employee employee = employeeRepository.findById(employeeId).orElse(null);
        if (employee == null) {
            return "redirect:/login";
        }

        // Only self-service fields are updated (name, bank details, salary, department, role stay HR-only)
        employee.setEmail(email != null ? email.trim() : null);
        employee.setDateOfBirth(dateOfBirth);
        employeeRepository.save(employee);

        redirectAttributes.addFlashAttribute("success", "Profile details updated successfully.");
        return "redirect:/employee/profile";
    }

    @GetMapping("/employee/change-password")
    public String changePasswordForm() {
        return "redirect:/employee/profile#security";
    }

    @PostMapping("/employee/change-password")
    public String changePasswordSubmit(
            @RequestParam("oldPassword") String oldPassword,
            @RequestParam("newPassword") String newPassword,
            @RequestParam("confirmPassword") String confirmPassword,
            org.springframework.web.servlet.mvc.support.RedirectAttributes redirectAttributes,
            Principal principal) {

        String employeeId = principal.getName();
        Employee employee = employeeRepository.findById(employeeId).orElse(null);

        if (employee == null) {
            return "redirect:/login";
        }

        // 1. Verify Old Password (NO complexity rule on old password so existing short passwords still work)
        // Note: In Employee model, 'username' field stores the BCrypt hashed password
        if (!passwordEncoder.matches(oldPassword, employee.getUsername())) {
            redirectAttributes.addFlashAttribute("error", "Incorrect current password.");
            return "redirect:/employee/profile#security";
        }

        // 2. Strong New Password Validation (min 6 chars + uppercase + lowercase + digit + symbol)
        String strongPwPattern = "^(?=.*[A-Z])(?=.*[a-z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{6,}$";
        if (newPassword == null || !newPassword.matches(strongPwPattern)) {
            redirectAttributes.addFlashAttribute("error",
                    "New password must be at least 6 characters and include uppercase, lowercase, number, and symbol.");
            return "redirect:/employee/profile#security";
        }

        // 3. new vs confirm
        if (!newPassword.equals(confirmPassword)) {
            redirectAttributes.addFlashAttribute("error", "New passwords do not match.");
            return "redirect:/employee/profile#security";
        }

        // 4. Update
        employee.setUsername(passwordEncoder.encode(newPassword));
        employeeRepository.save(employee);

        redirectAttributes.addFlashAttribute("success", "Password changed successfully.");
        return "redirect:/employee/profile#security";
    }
    
    @PostMapping("/employee/resource/add")
    public String addSharedResource(Principal principal,
                                    @RequestParam String resourceName,
                                    @RequestParam String resourceLink,
                                    @RequestParam String loginId,
                                    @RequestParam String password) {
        String employeeId = principal.getName();
        Employee employee = employeeRepository.findById(employeeId).orElseThrow();
        
        SharedResource resource = new SharedResource();
        resource.setEmployee(employee);
        resource.setResourceName(resourceName);
        resource.setResourceLink(resourceLink);
        resource.setLoginId(loginId);
        resource.setPassword(password);
        resource.setCreatedAt(java.time.LocalDateTime.now());
        
        sharedResourceRepository.save(resource);
        return "redirect:/employee/dashboard";
    }
}
