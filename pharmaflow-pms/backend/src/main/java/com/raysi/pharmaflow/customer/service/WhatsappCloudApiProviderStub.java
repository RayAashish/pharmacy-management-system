package com.raysi.pharmaflow.customer.service;

import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class WhatsappCloudApiProviderStub implements RefillNotificationProvider {

    @Override
    public RefillChannelType channelType() {
        return RefillChannelType.WHATSAPP_CLOUD_API;
    }

    @Override
    public String displayName() {
        return "Meta WhatsApp Cloud API (Automated)";
    }

    @Override
    public boolean isAutomated() {
        return true;
    }

    @Override
    public boolean isAvailable(UUID tenantId, boolean autoRefillRemindersEnabled) {
        return false;
    }

    @Override
    public String statusLabel(UUID tenantId, boolean autoRefillRemindersEnabled) {
        return autoRefillRemindersEnabled ? "READY_FOR_WEBHOOK_KEYS" : "COMMERCIAL_ADDON_STUB";
    }

    @Override
    public String description() {
        return "Automated template delivery via Meta WhatsApp Cloud API (SaaS add-on hook ready).";
    }

    @Override
    public NotificationDispatchResult dispatchReminder(
            UUID tenantId,
            boolean autoRefillRemindersEnabled,
            String rawPhone,
            String pharmacyPhoneHint,
            String messageText
    ) {
        String fallbackUrl = ManualWhatsappDeeplinkProvider.buildWhatsappUrl(rawPhone, pharmacyPhoneHint, messageText);
        return new NotificationDispatchResult(
                channelType().name(),
                "AUTOMATED_CHANNEL_UPGRADE_REQUIRED",
                fallbackUrl,
                "Automated WhatsApp Cloud API dispatch is queued for commercial API credentials; generated manual wa.me fallback."
        );
    }
}
