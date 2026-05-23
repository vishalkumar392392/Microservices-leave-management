package com.leavemanager.notification.listener;

import com.leavemanager.notification.config.RabbitMQConfig;
import com.leavemanager.notification.dto.NotificationEvent;
import com.leavemanager.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class NotificationListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationListener.class);

    @Autowired
    private NotificationService notificationService;

    @RabbitListener(queues = RabbitMQConfig.NOTIFICATION_QUEUE)
    public void onNotificationEvent(NotificationEvent event) {
        log.info("Received NotificationEvent: type={}, recipient={}", event.getType(), event.getRecipientId());
        try {
            notificationService.processNotification(event);
        } catch (Exception e) {
            log.error("Failed to process notification: {}", e.getMessage());
            throw e;
        }
    }
}
