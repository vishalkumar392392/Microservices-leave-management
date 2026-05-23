package com.leavemanager.leave.repository;

import com.leavemanager.leave.entity.LeaveBalance;
import com.leavemanager.leave.entity.LeaveType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LeaveBalanceRepository extends JpaRepository<LeaveBalance, UUID> {
    List<LeaveBalance> findByEmployeeIdAndYear(UUID employeeId, int year);
    Optional<LeaveBalance> findByEmployeeIdAndLeaveTypeAndYear(UUID employeeId, LeaveType leaveType, int year);
}
