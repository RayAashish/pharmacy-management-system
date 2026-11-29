package com.raysi.pharmaflow.common.exception;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;

import java.util.LinkedHashMap;
import java.util.Map;

public class InsufficientStockException extends ApiException {

    private final @Nullable Long medicineId;
    private final @Nullable String medicineName;
    private final @Nullable Long requestedUnits;
    private final @Nullable Long availableUnits;

    public InsufficientStockException(String message) {
        this(message, null, null, null, null);
    }

    public InsufficientStockException(
            String message,
            @Nullable Long medicineId,
            @Nullable String medicineName,
            @Nullable Long requestedUnits,
            @Nullable Long availableUnits
    ) {
        super(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK", message);
        this.medicineId = medicineId;
        this.medicineName = medicineName;
        this.requestedUnits = requestedUnits;
        this.availableUnits = availableUnits;
    }

    public @Nullable Long getMedicineId() {
        return medicineId;
    }

    public @Nullable String getMedicineName() {
        return medicineName;
    }

    public @Nullable Long getRequestedUnits() {
        return requestedUnits;
    }

    public @Nullable Long getAvailableUnits() {
        return availableUnits;
    }

    public @Nullable Map<String, Object> toDetailsMap() {
        if (medicineId == null && medicineName == null && requestedUnits == null && availableUnits == null) {
            return null;
        }
        Map<String, Object> details = new LinkedHashMap<>();
        if (medicineId != null) {
            details.put("medicineId", medicineId);
        }
        if (medicineName != null) {
            details.put("medicineName", medicineName);
        }
        if (requestedUnits != null) {
            details.put("requestedUnits", requestedUnits);
        }
        if (availableUnits != null) {
            details.put("availableUnits", availableUnits);
        }
        return details;
    }
}
