package com.raysi.pharmaflow.customer.service;

import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class TwilioSmsProviderStub implements RefillNotificationProvider {

    @Override
    public RefillChannelType channelType() {
        return RefillChannelType.TWILIO_SMS;
    }

    @Override
    public String displayName() {
        return "Twilio Programmable SMS (Automated)";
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
        return "Automated fallback SMS alerts via Twilio API for non-WhatsApp feature phones (SaaS add-on hook ready).";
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
                "Twilio SMS gateway credentials are not connected yet; generated manual WhatsApp fallback."
        );
    }
}
