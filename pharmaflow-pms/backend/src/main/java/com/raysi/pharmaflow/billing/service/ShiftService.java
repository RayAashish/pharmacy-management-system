package com.raysi.pharmaflow.billing.service;

import com.raysi.pharmaflow.billing.dto.ShiftDtos;

import java.util.List;

public interface ShiftService {

    ShiftDtos.ActiveShiftStatusDto getActiveShiftStatus();

    List<ShiftDtos.CounterShiftDto> listShifts();

    ShiftDtos.CounterShiftDto getShift(Long id);

    ShiftDtos.CounterShiftDto openShift(ShiftDtos.OpenShiftRequest request);

    ShiftDtos.CounterShiftDto closeShift(Long id, ShiftDtos.CloseShiftRequest request);
}
