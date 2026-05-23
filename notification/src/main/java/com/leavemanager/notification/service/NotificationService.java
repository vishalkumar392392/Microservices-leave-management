package com.leavemanager.notification.service;

import com.leavemanager.notification.dto.NotificationEvent;
import com.leavemanager.notification.entity.NotificationLog;
import com.leavemanager.notification.repository.NotificationLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    @Autowired
    private NotificationLogRepository notificationLogRepository;

    public void processNotification(NotificationEvent event) {
        log.info("[NOTIFICATION] Type={} | Recipient={} | Subject={} | Message={}",
                event.getType(), event.getRecipientId(), event.getSubject(), event.getMessage());

        NotificationLog notificationLog = new NotificationLog();
        notificationLog.setRecipientId(event.getRecipientId());
        notificationLog.setRecipientEmail(event.getRecipientEmail());
        notificationLog.setSubject(event.getSubject());
        notificationLog.setMessage(event.getMessage());
        notificationLog.setType(event.getType());
        notificationLog.setProcessed(true);
        notificationLogRepository.save(notificationLog);
    }

    public List<NotificationLog> getMyNotifications(String userId) {
        return notificationLogRepository.findByRecipientIdOrderByReceivedAtDesc(userId);
    }

    public Page<NotificationLog> getAllNotifications(int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("receivedAt").descending());
        return notificationLogRepository.findAll(pageable);
    }

    public List<NotificationLog> getEmployeeNotifications(String employeeId) {
        return notificationLogRepository.findByRecipientIdOrderByReceivedAtDesc(employeeId);
    }
}
