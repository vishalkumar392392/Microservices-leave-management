package com.leavemanager.leave.repository;

import com.leavemanager.leave.entity.LeaveApplication;
import com.leavemanager.leave.entity.LeaveStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface LeaveApplicationRepository extends JpaRepository<LeaveApplication, UUID>,
        JpaSpecificationExecutor<LeaveApplication> {

    List<LeaveApplication> findByEmployeeId(UUID employeeId);

    List<LeaveApplication> findByEmployeeIdInAndStatus(List<UUID> employeeIds, LeaveStatus status);

    @Query("SELECT l FROM LeaveApplication l WHERE l.employeeId = :empId " +
           "AND l.status IN ('PENDING', 'APPROVED') " +
           "AND l.startDate <= :endDate AND l.endDate >= :startDate")
    List<LeaveApplication> findOverlapping(@Param("empId") UUID empId,
                                           @Param("startDate") LocalDate startDate,
                                           @Param("endDate") LocalDate endDate);
}
