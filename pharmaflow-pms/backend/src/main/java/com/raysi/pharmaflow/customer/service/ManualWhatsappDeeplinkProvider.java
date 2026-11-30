package com.raysi.pharmaflow.customer.service;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Component
public class ManualWhatsappDeeplinkProvider implements RefillNotificationProvider {

    @Override
    public RefillChannelType channelType() {
        return RefillChannelType.MANUAL_WHATSAPP_DEEPLINK;
    }

    @Override
    public String displayName() {
        return "WhatsApp 1-Click Manual Link (wa.me)";
    }

    @Override
    public boolean isAutomated() {
        return false;
    }

    @Override
    public boolean isAvailable(UUID tenantId, boolean autoRefillRemindersEnabled) {
        return true;
    }

    @Override
    public String statusLabel(UUID tenantId, boolean autoRefillRemindersEnabled) {
        return "ACTIVE";
    }

    @Override
    public String description() {
        return "Zero-cost WhatsApp Desktop/Web deep-link with pre-filled patient refill reminder message.";
    }

    @Override
    public NotificationDispatchResult dispatchReminder(
            UUID tenantId,
            boolean autoRefillRemindersEnabled,
            String rawPhone,
            String pharmacyPhoneHint,
            String messageText
    ) {
        String url = buildWhatsappUrl(rawPhone, pharmacyPhoneHint, messageText);
        if (url == null) {
            return new NotificationDispatchResult(
                    channelType().name(),
                    "PHONE_MISSING",
                    null,
                    "Customer phone number is required for WhatsApp reminder."
            );
        }
        return new NotificationDispatchResult(
                channelType().name(),
                "DEEPLINK_READY",
                url,
                "Prepared WhatsApp message link and logged patient reminder."
        );
    }

    public static @Nullable String buildWhatsappUrl(
            @Nullable String rawPhone,
            @Nullable String pharmacyPhoneHint,
            String messageText
    ) {
        String normalizedPhone = normalizeWhatsappDigits(rawPhone, pharmacyPhoneHint);
        if (normalizedPhone == null) {
            return null;
        }
        String encoded = URLEncoder.encode(messageText, StandardCharsets.UTF_8).replace("+", "%20");
        return "https://wa.me/" + normalizedPhone + "?text=" + encoded;
    }

    public static @Nullable String normalizeWhatsappDigits(
            @Nullable String rawPhone,
            @Nullable String pharmacyPhoneHint
    ) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        String trimmed = rawPhone.trim();
        boolean hadPlus = trimmed.startsWith("+");
        String digits = trimmed.replaceAll("[^0-9]", "");
        if (digits.startsWith("00") && digits.length() > 8) {
            digits = digits.substring(2);
            hadPlus = true;
        }
        if (digits.length() < 7) {
            return null;
        }
        if (!hadPlus) {
            if (digits.startsWith("0") && digits.length() == 11) {
                digits = digits.substring(1);
            }
            if (digits.length() == 10) {
                String defaultCc = inferCountryCallingCode(pharmacyPhoneHint);
                digits = defaultCc + digits;
            }
        }
        return digits;
    }

    private static String inferCountryCallingCode(@Nullable String pharmacyPhoneHint) {
        if (pharmacyPhoneHint == null || pharmacyPhoneHint.isBlank()) {
            return "977";
        }
        String clean = pharmacyPhoneHint.trim().replaceAll("[^0-9+]", "");
        if (clean.startsWith("+91") || clean.startsWith("91") && clean.length() >= 12) {
            return "91";
        }
        if (clean.startsWith("+1") && clean.length() >= 12) {
            return "1";
        }
        if (clean.startsWith("+977") || (clean.startsWith("977") && clean.length() >= 13)) {
            return "977";
        }
        if (clean.startsWith("9")) {
            return clean.startsWith("98") || clean.startsWith("97") ? "977" : "91";
        }
        return "977";
    }
}
