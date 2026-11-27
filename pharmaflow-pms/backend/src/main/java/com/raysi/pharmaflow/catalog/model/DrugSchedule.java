package com.raysi.pharmaflow.catalog.model;

public enum DrugSchedule {
    GENERAL,
    CONTROLLED_PSYCHOTROPIC,
    CONTROLLED_NARCOTIC;

    public boolean isControlled() {
        return this == CONTROLLED_PSYCHOTROPIC || this == CONTROLLED_NARCOTIC;
    }
}
