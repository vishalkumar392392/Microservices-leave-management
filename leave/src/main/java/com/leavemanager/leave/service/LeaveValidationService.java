package com.leavemanager.leave.service;

import com.leavemanager.leave.entity.LeaveApplication;
import com.leavemanager.leave.entity.LeaveBalance;
import com.leavemanager.leave.exception.InsufficientLeaveBalanceException;
import com.leavemanager.leave.exception.LeaveOverlapException;
import com.leavemanager.leave.repository.LeaveApplicationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class LeaveValidationService {

    @Autowired
    private LeaveApplicationRepository leaveApplicationRepository;

    public void validate(UUID employeeId, LocalDate startDate, LocalDate endDate,
                         int numberOfDays, LeaveBalance balance) {
        LocalDate today = LocalDate.now();

        if (startDate.isBefore(today)) {
            throw new IllegalArgumentException("Start date cannot be in the past");
        }
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("End date must be on or after start date");
        }

        int calculatedDays = countWeekdays(startDate, endDate);
        if (calculatedDays < 1) {
            throw new IllegalArgumentException("Leave must include at least one working day (Mon-Fri)");
        }

        if (balance.getAvailableDays() < numberOfDays) {
            throw new InsufficientLeaveBalanceException(
                    "Insufficient leave balance. Available: " + balance.getAvailableDays() +
                    ", Requested: " + numberOfDays);
        }

        List<LeaveApplication> overlapping = leaveApplicationRepository.findOverlapping(
                employeeId, startDate, endDate);
        if (!overlapping.isEmpty()) {
            throw new LeaveOverlapException("Leave application overlaps with an existing application");
        }
    }

    public int countWeekdays(LocalDate start, LocalDate end) {
        int count = 0;
        LocalDate current = start;
        while (!current.isAfter(end)) {
            DayOfWeek day = current.getDayOfWeek();
            if (day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY) {
                count++;
            }
            current = current.plusDays(1);
        }
        return count;
    }
}
