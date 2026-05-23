package com.leavemanager.leave.service;

import com.leavemanager.leave.dto.LeaveBalanceResponse;
import com.leavemanager.leave.entity.LeaveBalance;
import com.leavemanager.leave.entity.LeaveType;
import com.leavemanager.leave.repository.LeaveBalanceRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Year;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class LeaveBalanceService {

    @Autowired
    private LeaveBalanceRepository leaveBalanceRepository;

    public void initializeBalances(UUID employeeId, int year) {
        int[] totals = {12, 10, 15}; // CASUAL, SICK, PRIVILEGE
        LeaveType[] types = {LeaveType.CASUAL, LeaveType.SICK, LeaveType.PRIVILEGE};
        for (int i = 0; i < types.length; i++) {
            boolean exists = leaveBalanceRepository
                    .findByEmployeeIdAndLeaveTypeAndYear(employeeId, types[i], year).isPresent();
            if (!exists) {
                LeaveBalance balance = new LeaveBalance();
                balance.setEmployeeId(employeeId);
                balance.setLeaveType(types[i]);
                balance.setYear(year);
                balance.setTotalDays(totals[i]);
                leaveBalanceRepository.save(balance);
            }
        }
    }

    public List<LeaveBalanceResponse> getBalances(UUID employeeId) {
        int year = Year.now().getValue();
        List<LeaveBalance> balances = leaveBalanceRepository.findByEmployeeIdAndYear(employeeId, year);
        if (balances.isEmpty()) {
            initializeBalances(employeeId, year);
            balances = leaveBalanceRepository.findByEmployeeIdAndYear(employeeId, year);
        }
        return balances.stream().map(LeaveBalanceResponse::from).collect(Collectors.toList());
    }

    public LeaveBalance getBalance(UUID employeeId, LeaveType leaveType) {
        int year = Year.now().getValue();
        return leaveBalanceRepository.findByEmployeeIdAndLeaveTypeAndYear(employeeId, leaveType, year)
                .orElseGet(() -> {
                    initializeBalances(employeeId, year);
                    return leaveBalanceRepository.findByEmployeeIdAndLeaveTypeAndYear(employeeId, leaveType, year)
                            .orElseThrow(() -> new EntityNotFoundException(
                                    "Leave balance not found for employee: " + employeeId));
                });
    }
}
