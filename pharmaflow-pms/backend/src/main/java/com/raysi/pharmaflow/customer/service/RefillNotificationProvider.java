package com.raysi.pharmaflow.customer.service;

import org.jspecify.annotations.Nullable;

import java.util.UUID;

public interface RefillNotificationProvider {

    enum RefillChannelType {
        MANUAL_WHATSAPP_DEEPLINK,
        WHATSAPP_CLOUD_API,
        TWILIO_SMS
    }

    record NotificationDispatchResult(
            String channelCode,
            String status,
            @Nullable String actionUrl,
            String statusMessage
    ) {}

    RefillChannelType channelType();

    String displayName();

    boolean isAutomated();

    boolean isAvailable(UUID tenantId, boolean autoRefillRemindersEnabled);

    String statusLabel(UUID tenantId, boolean autoRefillRemindersEnabled);

    String description();

    NotificationDispatchResult dispatchReminder(
            UUID tenantId,
            boolean autoRefillRemindersEnabled,
            String rawPhone,
            String pharmacyPhoneHint,
            String messageText
    );
}
