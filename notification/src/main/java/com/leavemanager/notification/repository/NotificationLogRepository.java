package com.leavemanager.notification.repository;

import com.leavemanager.notification.entity.NotificationLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, UUID> {
    List<NotificationLog> findByRecipientIdOrderByReceivedAtDesc(String recipientId);
    Page<NotificationLog> findAll(Pageable pageable);
}
