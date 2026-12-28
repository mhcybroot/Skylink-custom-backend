package root.cyb.mh.attendancesystem.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import root.cyb.mh.attendancesystem.model.EmployeeDailyWorkStatus;
import root.cyb.mh.attendancesystem.model.WorkStatus;
import root.cyb.mh.attendancesystem.repository.EmployeeDailyWorkStatusRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class WorkStatusLifecycleService {

    @Autowired
    private EmployeeDailyWorkStatusRepository statusRepository;

    @Autowired
    private root.cyb.mh.attendancesystem.repository.AttendanceLogRepository attendanceLogRepository;

    // Run every 5 minutes — expire ENDED_WORK that didn't punch out within 30 mins
    @Scheduled(fixedRate = 300000)
    public void sweepMissingPunchOuts() {
        List<EmployeeDailyWorkStatus> endedStatuses = statusRepository.findByStatus(WorkStatus.ENDED_WORK);
        LocalDateTime now = LocalDateTime.now();

        for (EmployeeDailyWorkStatus status : endedStatuses) {
            if (status.getWorkEndTime() != null && now.isAfter(status.getWorkEndTime().plusMinutes(30))) {
                status.setStatus(WorkStatus.LEFT_WITHOUT_PUNCH);
                statusRepository.save(status);
                System.out.println("Flagged Employee " + status.getEmployeeId()
                        + " as LEFT_WITHOUT_PUNCH for failing to punch within 30 mins.");
            }
        }
    }

    // Run daily at 00:05 AM — expire any active statuses from YESTERDAY that were
    // never closed
    @Scheduled(cron = "0 5 0 * * *", zone = "Etc/GMT+5")
    public void expireStaleYesterdayStatuses() {
        LocalDate today = LocalDate.now();
        List<EmployeeDailyWorkStatus> staleStatuses = statusRepository.findAll().stream()
                .filter(s -> s.getDate().isBefore(today))
                .filter(s -> s.getStatus() == WorkStatus.WORKING
                        || s.getStatus() == WorkStatus.ON_BREAK
                        || s.getStatus() == WorkStatus.ENTERED_OFFICE
                        || s.getStatus() == WorkStatus.LOGGED_IN
                        || s.getStatus() == WorkStatus.ENDED_WORK)
                .collect(java.util.stream.Collectors.toList());

        for (EmployeeDailyWorkStatus status : staleStatuses) {
            LocalDate statusDate = status.getDate();
            if (status.getStatus() == WorkStatus.ON_BREAK && status.getCurrentBreakStartTime() != null) {
                long breakMins = java.time.temporal.ChronoUnit.MINUTES
                        .between(status.getCurrentBreakStartTime(),
                                LocalDateTime.of(statusDate, java.time.LocalTime.of(23, 59)));
                status.setTotalBreakMinutes(status.getTotalBreakMinutes() + (int) breakMins);
                status.setCurrentBreakStartTime(null);
            }
            // If already ENDED_WORK, check active hours for COMPLETED or INCOMPLETE
            if (status.getStatus() == WorkStatus.ENDED_WORK && status.getWorkStartTime() != null
                    && status.getWorkEndTime() != null) {
                long totalMins = java.time.temporal.ChronoUnit.MINUTES.between(status.getWorkStartTime(),
                        status.getWorkEndTime());
                long activeMins = totalMins - status.getTotalBreakMinutes();
                status.setStatus(activeMins >= 480 ? WorkStatus.COMPLETED_DAY : WorkStatus.INCOMPLETE_SHIFT);
            } else {
                status.setStatus(WorkStatus.LEFT_WITHOUT_PUNCH);
                if (status.getWorkEndTime() == null && status.getWorkStartTime() != null) {
                    // Use the employee's real last punch-out on that date instead of fabricating 23:59:59
                    LocalDateTime startOfDay = statusDate.atStartOfDay();
                    LocalDateTime endOfDay = statusDate.atTime(23, 59, 59);
                    java.util.Optional<LocalDateTime> lastPunch = attendanceLogRepository
                            .findByEmployeeId(status.getEmployeeId()).stream()
                            .map(root.cyb.mh.attendancesystem.model.AttendanceLog::getTimestamp)
                            .filter(ts -> ts != null && !ts.isBefore(startOfDay) && !ts.isAfter(endOfDay))
                            .filter(ts -> ts.isAfter(status.getWorkStartTime()))
                            .max(LocalDateTime::compareTo);
                    if (lastPunch.isPresent()) {
                        status.setWorkEndTime(lastPunch.get());
                    }
                    // If no punch-out exists either, leave workEndTime null (don't fake 16h-21h!)
                }
            }
            statusRepository.save(status);
            System.out.println("Nightly reset: Expired stale status for Employee " + status.getEmployeeId() + " on " + statusDate);
        }
    }
}
