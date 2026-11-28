package com.raysi.pharmaflow.tenant.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.Properties;

@Configuration
@EnableConfigurationProperties(PharmaMailProperties.class)
public class PharmaMailConfiguration {

    @Bean
    public JavaMailSender javaMailSender(PharmaMailProperties properties) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(properties.getHost());
        sender.setPort(properties.getPort());
        sender.setUsername(properties.getUsername().trim());
        // App passwords often include 4-char visual groups; strip spaces reliably.
        sender.setPassword(properties.sanitizedPassword());
        sender.setDefaultEncoding("UTF-8");

        Properties javaMailProps = sender.getJavaMailProperties();
        javaMailProps.put("mail.transport.protocol", "smtp");
        javaMailProps.put("mail.smtp.auth", String.valueOf(!properties.getUsername().isBlank()));
        javaMailProps.put("mail.smtp.starttls.enable", "true");
        javaMailProps.put("mail.smtp.starttls.required", "true");
        javaMailProps.put("mail.smtp.connectiontimeout", "5000");
        javaMailProps.put("mail.smtp.timeout", "8000");
        javaMailProps.put("mail.smtp.writetimeout", "8000");
        return sender;
    }
}
