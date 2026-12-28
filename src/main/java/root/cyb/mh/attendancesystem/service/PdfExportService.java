package root.cyb.mh.attendancesystem.service;

import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import root.cyb.mh.attendancesystem.dto.DailyAttendanceDto;
import root.cyb.mh.attendancesystem.dto.EmployeeMonthlyDetailDto;
import root.cyb.mh.attendancesystem.dto.MonthlySummaryDto;
import root.cyb.mh.attendancesystem.dto.WeeklyAttendanceDto;
import root.cyb.mh.attendancesystem.dto.EmployeeWeeklyDetailDto;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

@Service
public class PdfExportService {

    @Value("${app.company.name:Skylink Innovation Limited}")
    private String companyName;

    private static final Font TITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);
    private static final Font HEADER_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12);
    private static final Font DATA_FONT = FontFactory.getFont(FontFactory.HELVETICA, 10);
    private static final Font SMALL_FONT = FontFactory.getFont(FontFactory.HELVETICA, 8);

    public byte[] exportDailyReport(List<DailyAttendanceDto> report, LocalDate date, String departmentName)
            throws DocumentException, IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4);
            PdfWriter.getInstance(document, out);
            document.open();

            addHeader(document, "Daily Attendance Report", "Date: " + date, departmentName);

            PdfPTable table = new PdfPTable(9); // Emp, Name, Dept, In, Out, Status, Activity, Active Work, Break
            table.setWidthPercentage(100);
            table.setWidths(new float[] { 1.5f, 3.5f, 2.5f, 1.5f, 1.5f, 2f, 2.5f, 2f, 2f });

            addTableHeader(table, "ID", "Name", "Department", "In Time", "Out Time", "Status", "Activity",
                    "Active Work", "Break Time");

            for (DailyAttendanceDto dto : report) {
                addCell(table, dto.getEmployeeId());
                addCell(table, dto.getEmployeeName());
                addCell(table, dto.getDepartmentName());
                addCell(table, dto.getInTime() != null ? dto.getInTime().toString() : "-");
                addCell(table, dto.getOutTime() != null ? dto.getOutTime().toString() : "-");
                addCell(table, dto.getStatus());
                addCell(table, dto.getCurrentWorkStatus() != null ? dto.getCurrentWorkStatus() : "-");
                addCell(table, dto.getActiveWorkDuration() != null ? dto.getActiveWorkDuration() : "-");
                addCell(table, dto.getTotalBreakDuration() != null ? dto.getTotalBreakDuration() : "-");
            }

            document.add(table);
            addFooter(document);
            document.close();
            return out.toByteArray();
        }
    }

    public byte[] exportWeeklyReport(List<WeeklyAttendanceDto> report, LocalDate startOfWeek, String departmentName)
            throws DocumentException, IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate()); // Landscape
            PdfWriter.getInstance(document, out);
            document.open();

            addHeader(document, "Weekly Attendance Report",
                    "Week of: " + startOfWeek + " to " + startOfWeek.plusDays(6),
                    departmentName);

            // Re-calc widths array size properly
            // 3 + 7 + 5 (P, A, L, E, LV) = 15 columns
            PdfPTable table = new PdfPTable(15);
            table.setWidthPercentage(100);
            float[] widths = new float[15];
            widths[0] = 1.5f; // ID
            widths[1] = 3f; // Name
            widths[2] = 2f; // Dept
            for (int i = 3; i < 10; i++)
                widths[i] = 1.2f; // Days
            widths[10] = 1f; // P
            widths[11] = 1f; // A
            widths[12] = 1f; // L
            widths[13] = 1f; // E
            widths[14] = 1f; // LV

            table.setWidths(widths);

            // Header Row
            addTableHeader(table, "ID", "Name", "Dept");
            LocalDate current = startOfWeek;
            DateTimeFormatter dayFmt = DateTimeFormatter.ofPattern("EEE dd");
            for (int i = 0; i < 7; i++) {
                addTableHeader(table, current.plusDays(i).format(dayFmt));
            }
            addTableHeader(table, "P", "A", "L", "E", "LV");

            for (WeeklyAttendanceDto dto : report) {
                addCell(table, dto.getEmployeeId());
                addCell(table, dto.getEmployeeName());
                addCell(table, dto.getDepartmentName());

                Map<LocalDate, String> statusMap = dto.getDailyStatus();
                LocalDate day = startOfWeek;
                for (int i = 0; i < 7; i++) {
                    String status = statusMap.getOrDefault(day, "-");
                    // Abbreviate
                    if (status.contains("PRESENT"))
                        status = "P";
                    else if (status.contains("ABSENT"))
                        status = "A";
                    else if (status.contains("WEEKEND"))
                        status = "W";
                    else if (status.contains("HOLIDAY"))
                        status = "H";
                    else if (status.contains("LATE"))
                        status = "L";
                    else if (status.contains("EARLY"))
                        status = "E";
                    else if (status.contains("LEAVE"))
                        status = "LV";
                    else if (status.contains("LEAVE"))
                        status = "LV";

                    addCell(table, status);
                    day = day.plusDays(1);
                }

                addCell(table, String.valueOf(dto.getPresentCount()));
                addCell(table, String.valueOf(dto.getAbsentCount()));
                addCell(table, String.valueOf(dto.getLateCount()));
                addCell(table, String.valueOf(dto.getEarlyLeaveCount()));
                addCell(table, String.valueOf(dto.getLeaveCount()));
            }

            document.add(table);
            addFooter(document);
            document.close();
            return out.toByteArray();
        }

    }

    public byte[] exportMonthlyReport(List<MonthlySummaryDto> report, int year, List<Integer> months,
            String departmentName)
            throws DocumentException, IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate()); // Landscape for more columns
            PdfWriter.getInstance(document, out);
            document.open();

            // Format months for header
            String monthNames = months.stream()
                    .map(m -> java.time.Month.of(m).getDisplayName(java.time.format.TextStyle.SHORT,
                            java.util.Locale.ENGLISH))
                    .collect(java.util.stream.Collectors.joining(", "));

            addHeader(document, "Monthly Attendance Summary",
                    "Period: " + monthNames + " " + year,
                    departmentName);

            // Updated width for 13 columns (Added Period, Active, Break)
            PdfPTable table = new PdfPTable(13);
            table.setWidthPercentage(100);

            // Adjust widths:
            // ID(1.5), Name(3), Dept(2), Period(1.5), P(1), A(1), L(1), E(1), TL(1), PL(1),
            // UL(1), AW(1.5), BT(1.5)
            table.setWidths(new float[] { 1.5f, 3f, 2f, 1.5f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1.5f, 1.5f });

            addTableHeader(table, "ID", "Name", "Dept", "Period", "Pres", "Abs", "Late", "Early", "Total LV", "Paid LV",
                    "Unpaid LV", "Active Work", "Break Time");

            for (MonthlySummaryDto dto : report) {
                addCell(table, dto.getEmployeeId());
                addCell(table, dto.getEmployeeName());
                addCell(table, dto.getDepartmentName());
                // Add Period Cell
                String period = java.time.Month.of(dto.getMonth()).getDisplayName(java.time.format.TextStyle.SHORT,
                        java.util.Locale.ENGLISH)
                        + "-" + dto.getYear();
                addCell(table, period);

                addCell(table, String.valueOf(dto.getPresentCount()));
                addCell(table, String.valueOf(dto.getAbsentCount()));
                addCell(table, String.valueOf(dto.getLateCount()));
                addCell(table, String.valueOf(dto.getEarlyLeaveCount()));
                addCell(table, String.valueOf(dto.getLeaveCount()));
                addCell(table, String.valueOf(dto.getPaidLeaveCount()));
                addCell(table, String.valueOf(dto.getUnpaidLeaveCount()));
                addCell(table, dto.getTotalActiveDuration());
                addCell(table, dto.getTotalBreakDuration());
            }

            document.add(table);
            addFooter(document);
            document.close();
            return out.toByteArray();
        }
    }

    public byte[] exportEmployeeMonthlyReport(EmployeeMonthlyDetailDto report) throws DocumentException, IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4);
            PdfWriter.getInstance(document, out);
            document.open();

            addMonthlyReportContent(document, report);

            addFooter(document);
            document.close();
            return out.toByteArray();
        }
    }

    public byte[] exportEmployeeRangeReport(root.cyb.mh.attendancesystem.dto.EmployeeRangeReportDto rangeReport)
            throws DocumentException, IOException {
        return exportEmployeeRangeReport(rangeReport, java.util.Collections.emptyMap());
    }

    public byte[] exportEmployeeRangeReport(
            root.cyb.mh.attendancesystem.dto.EmployeeRangeReportDto rangeReport,
            java.util.Map<String, java.util.Map<String, Object>> shiftDataMap)
            throws DocumentException, IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 24, 24, 22, 22);
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.open();

            // Palette matching Reference Report & DESIGN.md
            Color navy = new Color(27, 58, 87);         // #1B3A57
            Color emerald = new Color(15, 107, 82);     // #0F6B52
            Color canvas = new Color(246, 247, 249);    // #F6F7F9
            Color altRow = new Color(249, 250, 251);    // #F9FAFB
            Color border = new Color(229, 231, 235);    // #E5E7EB
            Color textDark = new Color(17, 24, 39);     // #111827
            Color textMuted = new Color(75, 85, 99);    // #4B5563
            Color textLight = new Color(107, 114, 128); // #6B7280

            Color fullBg = new Color(240, 253, 244), fullFg = new Color(21, 128, 61);
            Color halfBg = new Color(255, 251, 235), halfFg = new Color(180, 83, 9);
            Color shortBg = new Color(255, 247, 237), shortFg = new Color(194, 65, 12);
            Color absentBg = new Color(254, 242, 242), absentFg = new Color(200, 30, 30);
            Color wkBg = new Color(243, 244, 246), wkFg = new Color(75, 85, 99);
            Color holBg = new Color(240, 249, 255), holFg = new Color(3, 105, 161);

            Font bannerTitleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14, Color.WHITE);
            Font bannerSubFont = FontFactory.getFont(FontFactory.HELVETICA, 8, new Color(203, 213, 225));
            Font kpiLabelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.2f, textLight);
            Font kpiValFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, textDark);
            Font kpiSubFont = FontFactory.getFont(FontFactory.HELVETICA, 6.8f, textMuted);
            Font thFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.6f, Color.WHITE);
            Font tdFont = FontFactory.getFont(FontFactory.HELVETICA, 6.8f, textDark);
            Font tdBoldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.8f, textDark);
            Font tdMutedFont = FontFactory.getFont(FontFactory.HELVETICA, 6.6f, textLight);
            Font chipFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.2f, textDark);
            Font footNoteFont = FontFactory.getFont(FontFactory.HELVETICA, 6.5f, textLight);

            java.util.List<EmployeeMonthlyDetailDto> months = rangeReport.getMonthlyReports();
            for (int mIdx = 0; mIdx < months.size(); mIdx++) {
                if (mIdx > 0) document.newPage();
                EmployeeMonthlyDetailDto monthArg = months.get(mIdx);
                java.util.List<EmployeeWeeklyDetailDto.DailyDetail> days = monthArg.getDailyDetails();
                int totalDays = days.size();

                // Compute exact work-hours metrics per day
                long totalWorkSec = 0;
                long totalBreakSec = 0;
                int workedDays = 0, shiftDays = 0, noShiftDays = 0;
                int fullCnt = 0, halfCnt = 0, shortCnt = 0, absentCnt = 0, wkCnt = 0, holCnt = 0, lvCnt = 0, upcomingCnt = 0;
                java.time.LocalDate todayApp = java.time.LocalDate.now();

                double[] barHrs = new double[totalDays];
                String[] barDay = new String[totalDays];
                Color[] barColor = new Color[totalDays];
                boolean[] barNoShift = new boolean[totalDays];

                String[] rowWorkHms = new String[totalDays];
                String[] rowBreakHms = new String[totalDays];
                String[] rowTrackTag = new String[totalDays];
                String[] rowLabelText = new String[totalDays];
                Color[] rowLabelBg = new Color[totalDays];
                Color[] rowLabelFg = new Color[totalDays];
                long[] rowWorkSec = new long[totalDays];

                for (int i = 0; i < totalDays; i++) {
                    EmployeeWeeklyDetailDto.DailyDetail d = days.get(i);
                    String dateStr = d.getDate() != null ? d.getDate().toString() : "";
                    String st = d.getStatus() != null ? d.getStatus().toUpperCase() : "";

                    long punchSec = 0;
                    if (d.getInTime() != null && d.getOutTime() != null && d.getOutTime().isAfter(d.getInTime())) {
                        punchSec = java.time.Duration.between(d.getInTime(), d.getOutTime()).getSeconds();
                    }

                    java.util.Map<String, Object> sh = (shiftDataMap != null) ? shiftDataMap.get(dateStr) : null;
                    boolean hasShiftStart = sh != null && sh.get("start") != null && !sh.get("start").toString().isEmpty();
                    boolean hasShiftEnd = sh != null && sh.get("end") != null && !sh.get("end").toString().isEmpty();
                    String shEndStr = hasShiftEnd ? sh.get("end").toString() : "";
                    String shStatus = (sh != null && sh.get("status") != null) ? sh.get("status").toString().toUpperCase() : "";
                    long shNet = (sh != null && sh.get("netWorkedSecs") instanceof Number)
                            ? ((Number) sh.get("netWorkedSecs")).longValue() : 0;
                    long shBrk = (sh != null && sh.get("breakSecs") instanceof Number)
                            ? ((Number) sh.get("breakSecs")).longValue() : 0;

                    long maxSaneSec = 12 * 3600L;
                    boolean isAutoStopped = hasShiftStart && (
                            (shNet > maxSaneSec) ||
                            ((shEndStr.startsWith("23:59") || shEndStr.startsWith("23:58")) && "LEFT_WITHOUT_PUNCH".equals(shStatus)));

                    boolean usedShift = !isAutoStopped && hasShiftStart && hasShiftEnd && shNet > 0;
                    long wSec;
                    if (isAutoStopped) {
                        wSec = (punchSec > 0 && punchSec <= maxSaneSec) ? punchSec : 0;
                    } else if (usedShift) {
                        wSec = shNet;
                    } else if (hasShiftStart && !hasShiftEnd) {
                        wSec = (punchSec > 0 && punchSec <= maxSaneSec) ? punchSec : 0;
                    } else {
                        wSec = punchSec;
                    }
                    double wHrs = wSec / 3600.0;

                    rowWorkSec[i] = wSec;
                    rowWorkHms[i] = formatSecondsToHms(wSec);
                    rowBreakHms[i] = shBrk > 0 ? formatSecondsToHms(shBrk) : "-";
                    totalBreakSec += shBrk;

                    if (wSec > 0) {
                        workedDays++;
                        totalWorkSec += wSec;
                        if (isAutoStopped) {
                            noShiftDays++;
                            rowTrackTag[i] = "Auto-Stopped";
                            barNoShift[i] = true;
                        } else if (usedShift) {
                            shiftDays++;
                            rowTrackTag[i] = "Work Started";
                            barNoShift[i] = false;
                        } else {
                            noShiftDays++;
                            rowTrackTag[i] = "Not Started";
                            barNoShift[i] = true;
                        }
                    } else if (isAutoStopped) {
                        rowTrackTag[i] = "Auto-Stopped";
                        barNoShift[i] = true;
                    } else if (hasShiftStart && !hasShiftEnd) {
                        rowTrackTag[i] = "Not Ended";
                        barNoShift[i] = false;
                    } else {
                        rowTrackTag[i] = "";
                        barNoShift[i] = false;
                    }

                    barHrs[i] = wHrs;
                    barDay[i] = dateStr.length() >= 10 ? dateStr.substring(8, 10) : String.valueOf(i + 1);

                    if (wSec > 0) {
                        if (wHrs >= 8.0) {
                            fullCnt++;
                            rowLabelText[i] = "Full Day";
                            rowLabelBg[i] = fullBg; rowLabelFg[i] = fullFg; barColor[i] = fullFg;
                        } else if (wHrs >= 4.0) {
                            halfCnt++;
                            rowLabelText[i] = "Half Day";
                            rowLabelBg[i] = halfBg; rowLabelFg[i] = halfFg; barColor[i] = new Color(217, 119, 6);
                        } else {
                            shortCnt++;
                            rowLabelText[i] = "Short Day";
                            rowLabelBg[i] = shortBg; rowLabelFg[i] = shortFg; barColor[i] = new Color(234, 88, 12);
                        }
                    } else if (st.contains("WEEKEND")) {
                        wkCnt++;
                        rowLabelText[i] = "Weekend"; rowLabelBg[i] = wkBg; rowLabelFg[i] = wkFg;
                    } else if (st.contains("HOLIDAY")) {
                        holCnt++;
                        rowLabelText[i] = "Holiday"; rowLabelBg[i] = holBg; rowLabelFg[i] = holFg;
                    } else if (st.contains("LEAVE")) {
                        lvCnt++;
                        rowLabelText[i] = "Leave"; rowLabelBg[i] = new Color(236, 253, 245); rowLabelFg[i] = emerald;
                    } else if (d.getDate() != null && d.getDate().isAfter(todayApp)) {
                        upcomingCnt++;
                        rowLabelText[i] = "Upcoming"; rowLabelBg[i] = wkBg; rowLabelFg[i] = textLight;
                    } else {
                        absentCnt++;
                        rowLabelText[i] = "Absent"; rowLabelBg[i] = absentBg; rowLabelFg[i] = absentFg;
                    }
                }

                // 1. Navy Banner Header
                String monthName = java.time.Month.of(monthArg.getMonth()).toString();
                monthName = monthName.charAt(0) + monthName.substring(1).toLowerCase();
                String firstDate = totalDays > 0 && days.get(0).getDate() != null ? days.get(0).getDate().toString() : "";
                String lastDate = totalDays > 0 && days.get(totalDays - 1).getDate() != null ? days.get(totalDays - 1).getDate().toString() : "";

                PdfPTable banner = new PdfPTable(2);
                banner.setWidthPercentage(100);
                banner.setWidths(new float[] { 6.6f, 3.4f });
                banner.setSpacingAfter(8f);

                PdfPCell bLeft = new PdfPCell();
                bLeft.setBackgroundColor(navy);
                bLeft.setBorder(Rectangle.NO_BORDER);
                bLeft.setPadding(12f);
                bLeft.addElement(new Paragraph("Monthly Attendance & Work Hours Report", bannerTitleFont));
                Paragraph bSub = new Paragraph(monthName + " " + monthArg.getYear()
                        + "  •  " + rangeReport.getEmployeeName() + " (ID: " + rangeReport.getEmployeeId() + ")", bannerSubFont);
                bSub.setSpacingBefore(3f);
                bLeft.addElement(bSub);
                banner.addCell(bLeft);

                PdfPCell bRight = new PdfPCell();
                bRight.setBackgroundColor(navy);
                bRight.setBorder(Rectangle.NO_BORDER);
                bRight.setPadding(12f);
                bRight.setVerticalAlignment(Element.ALIGN_MIDDLE);
                Paragraph bp1 = new Paragraph("Period: " + firstDate + " to " + lastDate, bannerSubFont);
                bp1.setAlignment(Element.ALIGN_RIGHT);
                Paragraph bp2 = new Paragraph("Total Days: " + totalDays + " Calendar Days", bannerSubFont);
                bp2.setAlignment(Element.ALIGN_RIGHT);
                bp2.setSpacingBefore(2f);
                bRight.addElement(bp1);
                bRight.addElement(bp2);
                banner.addCell(bRight);
                document.add(banner);

                // 2. 4 KPI Cards
                double totalHrs = totalWorkSec / 3600.0;
                double avgHrs = workedDays > 0 ? totalHrs / workedDays : 0;
                int offDays = wkCnt + holCnt + lvCnt;

                PdfPTable kpiTbl = new PdfPTable(4);
                kpiTbl.setWidthPercentage(100);
                kpiTbl.setSpacingAfter(7f);
                addPdfKpiCard(kpiTbl, "WORKED DAYS", workedDays + " / " + totalDays,
                        shiftDays + " Started • " + noShiftDays + " Not Started", border, textDark, kpiLabelFont, kpiValFont, kpiSubFont);
                addPdfKpiCard(kpiTbl, "TOTAL WORK TIME", formatSecondsToHms(totalWorkSec),
                        String.format("%.2f hrs • Break: %s", totalHrs, formatSecondsToHms(totalBreakSec)), border, emerald, kpiLabelFont, kpiValFont, kpiSubFont);
                addPdfKpiCard(kpiTbl, "AVG HOURS / WORKED DAY", String.format("%.2f hrs", avgHrs),
                        "Across " + workedDays + " worked days", border, textDark, kpiLabelFont, kpiValFont, kpiSubFont);
                addPdfKpiCard(kpiTbl, "FULL / HALF / SHORT", fullCnt + " / " + halfCnt + " / " + shortCnt,
                        "Absent: " + absentCnt + " • Off: " + offDays, border, textDark, kpiLabelFont, kpiValFont, kpiSubFont);
                document.add(kpiTbl);

                // 3. Day Labels Pill Strip
                PdfPTable lblStrip = new PdfPTable(6);
                lblStrip.setWidthPercentage(100);
                lblStrip.setSpacingAfter(7f);
                addPdfLabelCell(lblStrip, "Full Day (≥8h): " + fullCnt + " (" + fmtPct(fullCnt, totalDays) + ")", fullBg, fullFg, border);
                addPdfLabelCell(lblStrip, "Half Day: " + halfCnt + " (" + fmtPct(halfCnt, totalDays) + ")", halfBg, halfFg, border);
                addPdfLabelCell(lblStrip, "Short Day: " + shortCnt + " (" + fmtPct(shortCnt, totalDays) + ")", shortBg, shortFg, border);
                addPdfLabelCell(lblStrip, "Absent: " + absentCnt + " (" + fmtPct(absentCnt, totalDays) + ")", absentBg, absentFg, border);
                addPdfLabelCell(lblStrip, "Weekend: " + wkCnt + " (" + fmtPct(wkCnt, totalDays) + ")", wkBg, wkFg, border);
                addPdfLabelCell(lblStrip, "Holiday: " + holCnt + " (" + fmtPct(holCnt, totalDays) + ")", holBg, holFg, border);
                document.add(lblStrip);

                // 4. Daily Worked Hours Vector Bar Chart
                if (totalDays > 0) {
                    com.lowagie.text.pdf.PdfContentByte cb = writer.getDirectContent();
                    float chartW = document.right() - document.left();
                    float chartH = 92f;
                    float chartX = document.left();
                    float chartTop = writer.getVerticalPosition(true) - 4f;
                    float chartBottom = chartTop - chartH;

                    // Reserve vertical space inside document flow
                    Paragraph spacer = new Paragraph(" ");
                    spacer.setLeading(chartH + 10f);
                    document.add(spacer);

                    // Box border & title
                    cb.saveState();
                    cb.setColorStroke(border);
                    cb.setLineWidth(0.6f);
                    cb.roundRectangle(chartX, chartBottom, chartW, chartH, 5f);
                    cb.stroke();

                    try {
                        com.lowagie.text.pdf.BaseFont bfBold = com.lowagie.text.pdf.BaseFont.createFont(
                                com.lowagie.text.pdf.BaseFont.HELVETICA_BOLD, com.lowagie.text.pdf.BaseFont.WINANSI, false);
                        com.lowagie.text.pdf.BaseFont bfNorm = com.lowagie.text.pdf.BaseFont.createFont(
                                com.lowagie.text.pdf.BaseFont.HELVETICA, com.lowagie.text.pdf.BaseFont.WINANSI, false);

                        cb.beginText();
                        cb.setFontAndSize(bfBold, 7.2f);
                        cb.setColorFill(textDark);
                        cb.showTextAligned(Element.ALIGN_LEFT, "Daily Worked Hours", chartX + 10f, chartTop - 11f, 0);
                        cb.setFontAndSize(bfNorm, 6.2f);
                        cb.setColorFill(textMuted);
                        cb.showTextAligned(Element.ALIGN_RIGHT, "Green: Full (≥8h)  •  Gold: Half (4-7.99h)  •  Orange: Short (<4h)  •  Faded: Not Started", chartX + chartW - 10f, chartTop - 11f, 0);
                        cb.endText();

                        double maxHrs = 12.0;
                        for (double h : barHrs) if (h > maxHrs) maxHrs = Math.ceil(h / 4.0) * 4.0;

                        float padL = 24f, padR = 10f, padT = 20f, padB = 16f;
                        float plotX = chartX + padL;
                        float plotY = chartBottom + padB;
                        float plotW = chartW - padL - padR;
                        float plotH = chartH - padT - padB;

                        for (int yv = 0; yv <= (int) maxHrs; yv += 4) {
                            float yy = plotY + (float) (yv / maxHrs) * plotH;
                            boolean isTarget = (yv == 8);
                            cb.setColorStroke(isTarget ? emerald : border);
                            cb.setLineWidth(isTarget ? 0.8f : 0.45f);
                            if (isTarget) cb.setLineDash(3f, 2f);
                            else cb.setLineDash(0f);
                            cb.moveTo(plotX, yy);
                            cb.lineTo(plotX + plotW, yy);
                            cb.stroke();
                            cb.setLineDash(0f);

                            cb.beginText();
                            cb.setFontAndSize(isTarget ? bfBold : bfNorm, 5.8f);
                            cb.setColorFill(isTarget ? emerald : textLight);
                            cb.showTextAligned(Element.ALIGN_RIGHT, yv + "h", plotX - 4f, yy - 2f, 0);
                            cb.endText();
                        }

                        float step = plotW / totalDays;
                        float bw = Math.min(11f, Math.max(4f, step * 0.62f));
                        for (int i = 0; i < totalDays; i++) {
                            float cx = plotX + i * step + step / 2f;
                            if (barHrs[i] > 0 && barColor[i] != null) {
                                float bh = Math.max(1.5f, (float) (barHrs[i] / maxHrs) * plotH);
                                Color c = barColor[i];
                                if (barNoShift[i]) {
                                    // Softer tint for Punch-Only (No Shift Started)
                                    c = new Color(
                                            (c.getRed() + 255) / 2,
                                            (c.getGreen() + 255) / 2,
                                            (c.getBlue() + 255) / 2);
                                }
                                cb.setColorFill(c);
                                cb.rectangle(cx - bw / 2f, plotY, bw, bh);
                                cb.fill();

                                cb.beginText();
                                cb.setFontAndSize(bfBold, 5f);
                                cb.setColorFill(barNoShift[i] ? textLight : textDark);
                                cb.showTextAligned(Element.ALIGN_CENTER, String.format("%.1f", barHrs[i]), cx, plotY + bh + 2f, 0);
                                cb.endText();
                            }
                            cb.beginText();
                            cb.setFontAndSize(bfNorm, 5.2f);
                            cb.setColorFill(textLight);
                            cb.showTextAligned(Element.ALIGN_CENTER, barDay[i], cx, plotY - 9f, 0);
                            cb.endText();
                        }
                    } finally {
                        cb.restoreState();
                    }
                }

                // 5. Full 10-Column Table (Work Time + Break + Day Label)
                PdfPTable table = new PdfPTable(10);
                table.setWidthPercentage(100);
                table.setWidths(new float[] { 1.55f, 1.3f, 1.15f, 1.15f, 0.9f, 0.9f, 1.3f, 1.65f, 1.15f, 1.35f });

                String[] headers = { "Date", "Day", "In Time", "Out Time", "Late", "Early", "Status", "Work Time", "Break", "Day Label" };
                for (int h = 0; h < headers.length; h++) {
                    PdfPCell hc = new PdfPCell(new Phrase(headers[h], thFont));
                    hc.setBackgroundColor(navy);
                    hc.setBorder(Rectangle.NO_BORDER);
                    hc.setPadding(4.5f);
                    hc.setHorizontalAlignment(h == 9 ? Element.ALIGN_CENTER : (h >= 7 ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT));
                    table.addCell(hc);
                }

                for (int i = 0; i < totalDays; i++) {
                    EmployeeWeeklyDetailDto.DailyDetail d = days.get(i);
                    Color rowBg = (i % 2 == 1) ? altRow : Color.WHITE;

                    addPdfRowCell(table, d.getDate() != null ? d.getDate().toString() : "-", tdBoldFont, rowBg, border, Element.ALIGN_LEFT);
                    String dayPretty = d.getDayOfWeek() != null && !d.getDayOfWeek().isEmpty()
                            ? d.getDayOfWeek().charAt(0) + d.getDayOfWeek().substring(1).toLowerCase() : "-";
                    addPdfRowCell(table, dayPretty, tdMutedFont, rowBg, border, Element.ALIGN_LEFT);
                    addPdfRowCell(table, d.getInTime() != null ? d.getInTime().toString() : "-", tdFont, rowBg, border, Element.ALIGN_LEFT);
                    addPdfRowCell(table, d.getOutTime() != null ? d.getOutTime().toString() : "-", tdFont, rowBg, border, Element.ALIGN_LEFT);
                    addPdfRowCell(table, d.getLateDurationMinutes() > 0 ? d.getLateDurationMinutes() + "m" : "-",
                            d.getLateDurationMinutes() > 0 ? FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.4f, halfFg) : tdMutedFont, rowBg, border, Element.ALIGN_LEFT);
                    addPdfRowCell(table, d.getEarlyLeaveDurationMinutes() > 0 ? d.getEarlyLeaveDurationMinutes() + "m" : "-",
                            d.getEarlyLeaveDurationMinutes() > 0 ? FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.4f, holFg) : tdMutedFont, rowBg, border, Element.ALIGN_LEFT);
                    String statusDisplay = "Upcoming".equals(rowLabelText[i]) ? "Upcoming" : (d.getStatus() != null ? d.getStatus() : "-");
                    addPdfRowCell(table, statusDisplay, "Upcoming".equals(rowLabelText[i]) ? tdMutedFont : tdFont, rowBg, border, Element.ALIGN_LEFT);

                    String workText = rowWorkHms[i] + (rowTrackTag[i].isEmpty() ? "" : "\n" + rowTrackTag[i]);
                    Font wFont = rowWorkSec[i] == 0 ? tdMutedFont
                            : ("Work Started".equals(rowTrackTag[i])
                                ? FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.5f, emerald)
                                : FontFactory.getFont(FontFactory.HELVETICA, 6.5f, textMuted));
                    addPdfRowCell(table, workText, wFont, rowBg, border, Element.ALIGN_RIGHT);

                    Font bFont = !"-".equals(rowBreakHms[i])
                            ? FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.4f, halfFg) : tdMutedFont;
                    addPdfRowCell(table, rowBreakHms[i], bFont, rowBg, border, Element.ALIGN_RIGHT);

                    PdfPCell lc = new PdfPCell(new Phrase(rowLabelText[i], FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.0f, rowLabelFg[i])));
                    lc.setBackgroundColor(rowLabelBg[i]);
                    lc.setBorderColor(border);
                    lc.setBorderWidth(0.4f);
                    lc.setPadding(3f);
                    lc.setHorizontalAlignment(Element.ALIGN_CENTER);
                    lc.setVerticalAlignment(Element.ALIGN_MIDDLE);
                    table.addCell(lc);
                }

                // TOTAL Footer Row
                addPdfRowCell(table, "TOTAL", tdBoldFont, canvas, border, Element.ALIGN_LEFT);
                addPdfRowCell(table, workedDays + " Worked", tdBoldFont, canvas, border, Element.ALIGN_LEFT);
                for (int k = 0; k < 5; k++) addPdfRowCell(table, "-", tdMutedFont, canvas, border, Element.ALIGN_LEFT);
                addPdfRowCell(table, formatSecondsToHms(totalWorkSec), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.8f, emerald), canvas, border, Element.ALIGN_RIGHT);
                addPdfRowCell(table, formatSecondsToHms(totalBreakSec), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.8f, halfFg), canvas, border, Element.ALIGN_RIGHT);
                addPdfRowCell(table, "-", tdMutedFont, canvas, border, Element.ALIGN_CENTER);

                document.add(table);

                // 6. Footnote
                PdfPTable fn = new PdfPTable(2);
                fn.setWidthPercentage(100);
                fn.setSpacingBefore(6f);
                fn.setWidths(new float[] { 7.5f, 2.5f });
                PdfPCell fnL = new PdfPCell(new Phrase(
                        "Labeling Rule: Full Day (≥ 8.0h), Half Day (4.0-7.99h), Short Day (> 0-3.99h), Absent / Weekend / Holiday by Status.  •  Generated by " + companyName,
                        footNoteFont));
                fnL.setBorder(Rectangle.NO_BORDER);
                PdfPCell fnR = new PdfPCell(new Phrase("Generated on " + java.time.LocalDate.now(), footNoteFont));
                fnR.setBorder(Rectangle.NO_BORDER);
                fnR.setHorizontalAlignment(Element.ALIGN_RIGHT);
                fn.addCell(fnL);
                fn.addCell(fnR);
                document.add(fn);
            }

            document.close();
            return out.toByteArray();
        }
    }

    private String formatSecondsToHms(long totalSeconds) {
        long s = Math.max(0, totalSeconds);
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        return String.format("%02d:%02d:%02d", h, m, sec);
    }

    private String fmtPct(int count, int total) {
        if (total <= 0) return "0.0%";
        return String.format("%.1f%%", (count * 100.0) / total);
    }

    private void addPdfKpiCard(PdfPTable table, String label, String value, String sub,
            Color border, Color valColor, Font lblFont, Font valFont, Font subFont) {
        PdfPCell c = new PdfPCell();
        c.setBackgroundColor(Color.WHITE);
        c.setBorderColor(border);
        c.setBorderWidth(0.7f);
        c.setPadding(6.5f);
        c.addElement(new Paragraph(label, lblFont));
        Paragraph vp = new Paragraph(value, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11.5f, valColor));
        vp.setSpacingBefore(2f);
        c.addElement(vp);
        Paragraph sp = new Paragraph(sub, subFont);
        sp.setSpacingBefore(1.5f);
        c.addElement(sp);
        table.addCell(c);
    }

    private void addPdfLabelCell(PdfPTable table, String text, Color bg, Color fg, Color border) {
        PdfPCell c = new PdfPCell(new Phrase(text, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 6.0f, fg)));
        c.setBackgroundColor(bg);
        c.setBorderColor(border);
        c.setBorderWidth(0.5f);
        c.setPadding(3.5f);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        table.addCell(c);
    }

    private void addPdfRowCell(PdfPTable table, String text, Font font, Color bg, Color border, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBackgroundColor(bg);
        c.setBorderColor(border);
        c.setBorderWidth(0.35f);
        c.setPadding(3.3f);
        c.setHorizontalAlignment(align);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        table.addCell(c);
    }

    private void addMonthlyReportContent(Document document, EmployeeMonthlyDetailDto report) throws DocumentException {
        addHeader(document, "Individual Monthly Attendance Report",
                "Employee: " + report.getEmployeeName() + " (" + report.getEmployeeId() + ")",
                "Department: " + report.getDepartmentName() + " | Period: " + report.getMonth() + "/"
                        + report.getYear());

        addMonthlyTable(document, report);

        // Summary
        Paragraph summary = new Paragraph("\nSummary: Present: " + report.getTotalPresent() +
                " | Absent: " + report.getTotalAbsent() +
                " | Late: " + report.getTotalLates() +
                " | Early: " + report.getTotalEarlyLeaves() +
                "\nTotal Leaves: " + report.getTotalLeaves() +
                " (Paid: " + report.getPaidLeavesCount() + ", Unpaid: " + report.getUnpaidLeavesCount() + ")",
                HEADER_FONT);
        document.add(summary);
    }

    private void addMonthlyTable(Document document, EmployeeMonthlyDetailDto report) throws DocumentException {
        PdfPTable table = new PdfPTable(7); // Date, Day, In, Out, Late, Early, Status
        table.setWidthPercentage(100);
        table.setWidths(new float[] { 2, 2, 2, 2, 2, 2, 3 });

        addTableHeader(table, "Date", "Day", "In Time", "Out Time", "Late", "Early", "Status");

        for (EmployeeWeeklyDetailDto.DailyDetail day : report.getDailyDetails()) {
            addCell(table, day.getDate().toString());
            addCell(table, day.getDayOfWeek());
            addCell(table, day.getInTime() != null ? day.getInTime().toString() : "-");
            addCell(table, day.getOutTime() != null ? day.getOutTime().toString() : "-");
            addCell(table, day.getLateDurationMinutes() > 0 ? day.getLateDurationMinutes() + " min" : "-");
            addCell(table, day.getEarlyLeaveDurationMinutes() > 0 ? day.getEarlyLeaveDurationMinutes() + " min" : "-");
            addCell(table, day.getStatus());
        }

        document.add(table);
    }

    public byte[] exportPayslipPdf(root.cyb.mh.attendancesystem.model.Payslip payslip)
            throws DocumentException, IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4);
            PdfWriter.getInstance(document, out);
            document.open();

            // 1. Header
            Paragraph compName = new Paragraph(companyName, TITLE_FONT);
            compName.setAlignment(Element.ALIGN_CENTER);
            document.add(compName);

            Paragraph title = new Paragraph("OFFICIAL PAYSLIP", HEADER_FONT);
            title.setAlignment(Element.ALIGN_CENTER);
            title.setSpacingAfter(20);
            document.add(title);

            // 2. Employee Info Table
            PdfPTable infoTable = new PdfPTable(2);
            infoTable.setWidthPercentage(100);
            infoTable.setWidths(new float[] { 1, 1 });

            PdfPCell leftCell = new PdfPCell();
            leftCell.setBorder(Rectangle.NO_BORDER);
            leftCell.addElement(new Phrase("Employee: " + payslip.getEmployee().getName(), HEADER_FONT));
            leftCell.addElement(new Phrase("ID: " + payslip.getEmployee().getId(), DATA_FONT));
            leftCell.addElement(new Phrase("Department: "
                    + (payslip.getEmployee().getDepartment() != null ? payslip.getEmployee().getDepartment().getName()
                            : "-"),
                    DATA_FONT));
            infoTable.addCell(leftCell);

            PdfPCell rightCell = new PdfPCell();
            rightCell.setBorder(Rectangle.NO_BORDER);
            rightCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
            rightCell.addElement(new Paragraph("Pay Period: " + payslip.getMonth(), HEADER_FONT)); // YYYY-MM
            rightCell.addElement(new Paragraph("Generated: " + payslip.getGeneratedAt().toLocalDate(), DATA_FONT));
            infoTable.addCell(rightCell);

            document.add(infoTable);
            document.add(new Paragraph("\n"));

            // 3. Attendance Summary
            PdfPTable attTable = new PdfPTable(4);
            attTable.setWidthPercentage(100);
            addTableHeader(attTable, "Working Days", "Present", "Absent", "Late/Leaves");

            addCell(attTable, String.valueOf(payslip.getTotalWorkingDays()));
            addCell(attTable, String.valueOf(payslip.getPresentDays()));
            addCell(attTable, String.valueOf(payslip.getAbsentDays()));
            addCell(attTable, "L: " + payslip.getLateDays() + ", LV: " + payslip.getPaidLeaveDays());

            document.add(attTable);
            document.add(new Paragraph("\n"));

            // 4. Financials
            PdfPTable finTable = new PdfPTable(2);
            finTable.setWidthPercentage(100);
            finTable.setWidths(new float[] { 3, 1 }); // Desc, Amount

            // Header
            PdfPCell h1 = new PdfPCell(new Phrase("Description", HEADER_FONT));
            h1.setBackgroundColor(Color.LIGHT_GRAY);
            finTable.addCell(h1);
            PdfPCell h2 = new PdfPCell(new Phrase("Amount (BDT)", HEADER_FONT));
            h2.setBackgroundColor(Color.LIGHT_GRAY);
            h2.setHorizontalAlignment(Element.ALIGN_RIGHT);
            finTable.addCell(h2);

            // Rows
            addFinRow(finTable, "Basic Salary", payslip.getBasicSalary());

            if (payslip.getAllowanceAmount() != null && payslip.getAllowanceAmount() > 0) {
                addFinRow(finTable, "Fixed Allowance", payslip.getAllowanceAmount());
            }

            if (payslip.getBonusAmount() != null && payslip.getBonusAmount() > 0) {
                addFinRow(finTable, "Bonus / Overtime", payslip.getBonusAmount());
            }

            if (payslip.getDeductionAmount() != null && payslip.getDeductionAmount() > 0) {
                // Show as negative
                addFinRow(finTable, "Deductions (Absence/Penalties)", -payslip.getDeductionAmount());
            }

            if (payslip.getLatePenaltyAmount() != null && payslip.getLatePenaltyAmount() > 0) {
                addFinRow(finTable, "Late Penalty", -payslip.getLatePenaltyAmount());
            }

            // Net Pay
            PdfPCell netLabel = new PdfPCell(new Phrase("NET PAYABLE", HEADER_FONT));
            netLabel.setPadding(5);
            finTable.addCell(netLabel);

            PdfPCell netVal = new PdfPCell(new Phrase(String.format("%.2f", payslip.getNetSalary()), HEADER_FONT));
            netVal.setHorizontalAlignment(Element.ALIGN_RIGHT);
            netVal.setPadding(5);
            finTable.addCell(netVal);

            document.add(finTable);

            // 5. Footer
            Paragraph footer = new Paragraph(
                    "\n\n\n__________________________                  __________________________\nEmployee Signature                                     Authorized Signature",
                    SMALL_FONT);
            footer.setAlignment(Element.ALIGN_CENTER);
            document.add(footer);

            document.close();
            return out.toByteArray();
        }
    }

    private void addFinRow(PdfPTable table, String desc, Double amount) {
        PdfPCell c1 = new PdfPCell(new Phrase(desc, DATA_FONT));
        c1.setPadding(5);
        table.addCell(c1);

        PdfPCell c2 = new PdfPCell(new Phrase(String.format("%.2f", amount != null ? amount : 0.0), DATA_FONT));
        c2.setHorizontalAlignment(Element.ALIGN_RIGHT);
        c2.setPadding(5);
        table.addCell(c2);
    }

    private void addHeader(Document document, String reportTitle, String subTitle, String department)
            throws DocumentException {
        Paragraph company = new Paragraph(companyName, TITLE_FONT);
        company.setAlignment(Element.ALIGN_CENTER);
        document.add(company);

        Paragraph title = new Paragraph(reportTitle, HEADER_FONT);
        title.setAlignment(Element.ALIGN_CENTER);
        document.add(title);

        Paragraph sub = new Paragraph(subTitle, DATA_FONT);
        sub.setAlignment(Element.ALIGN_CENTER);
        document.add(sub);

        if (department != null && !department.isEmpty()) {
            Paragraph dept = new Paragraph("Department: " + department, DATA_FONT);
            dept.setAlignment(Element.ALIGN_CENTER);
            document.add(dept);
        }

        document.add(new Paragraph("\n")); // Space
    }

    private void addFooter(Document document) throws DocumentException {
        Paragraph footer = new Paragraph(
                "\n\nGenerated on: "
                        + java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                SMALL_FONT);
        footer.setAlignment(Element.ALIGN_RIGHT);
        document.add(footer);
    }

    private void addTableHeader(PdfPTable table, String... headers) {
        for (String header : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(header, HEADER_FONT));
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setBackgroundColor(Color.LIGHT_GRAY);
            table.addCell(cell);
        }
    }

    private void addCell(PdfPTable table, String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text != null ? text : "", DATA_FONT));
        cell.setPadding(5);
        table.addCell(cell);
    }
}
