package com.leavemanager.employee.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE = "lms.direct";
    public static final String EMPLOYEE_CREATED_QUEUE = "employee.created.queue";
    public static final String EMPLOYEE_CREATED_KEY = "employee.created";
    public static final String NOTIFICATION_QUEUE = "notification.queue";
    public static final String NOTIFICATION_KEY = "notification.send";
    public static final String USER_REGISTERED_QUEUE = "user.registered.queue";
    public static final String USER_REGISTERED_KEY = "user.registered";

    @Bean
    public DirectExchange lmsExchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

    @Bean
    public Queue employeeCreatedQueue() {
        return new Queue(EMPLOYEE_CREATED_QUEUE, true);
    }

    @Bean
    public Queue notificationQueue() {
        return new Queue(NOTIFICATION_QUEUE, true);
    }

    @Bean
    public Binding employeeCreatedBinding(Queue employeeCreatedQueue, DirectExchange lmsExchange) {
        return BindingBuilder.bind(employeeCreatedQueue).to(lmsExchange).with(EMPLOYEE_CREATED_KEY);
    }

    @Bean
    public Binding notificationBinding(Queue notificationQueue, DirectExchange lmsExchange) {
        return BindingBuilder.bind(notificationQueue).to(lmsExchange).with(NOTIFICATION_KEY);
    }

    @Bean
    public Queue userRegisteredQueue() {
        return new Queue(USER_REGISTERED_QUEUE, true);
    }

    @Bean
    public Binding userRegisteredBinding(Queue userRegisteredQueue, DirectExchange lmsExchange) {
        return BindingBuilder.bind(userRegisteredQueue).to(lmsExchange).with(USER_REGISTERED_KEY);
    }

    @Bean
    public Jackson2JsonMessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(messageConverter());
        return template;
    }
}
