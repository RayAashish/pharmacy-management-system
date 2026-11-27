package com.raysi.pharmaflow.billing.controller;

import com.raysi.pharmaflow.billing.dto.ShiftDtos;
import com.raysi.pharmaflow.billing.service.ShiftService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/shifts")
public class ShiftController {

    private final ShiftService shiftService;

    public ShiftController(ShiftService shiftService) {
        this.shiftService = shiftService;
    }

    @GetMapping("/active")
    public ShiftDtos.ActiveShiftStatusDto activeShift() {
        return shiftService.getActiveShiftStatus();
    }

    @GetMapping
    public List<ShiftDtos.CounterShiftDto> listShifts() {
        return shiftService.listShifts();
    }

    @GetMapping("/{id}")
    public ShiftDtos.CounterShiftDto getShift(@PathVariable Long id) {
        return shiftService.getShift(id);
    }

    @PostMapping("/open")
    @ResponseStatus(HttpStatus.CREATED)
    public ShiftDtos.CounterShiftDto openShift(@Valid @RequestBody ShiftDtos.OpenShiftRequest request) {
        return shiftService.openShift(request);
    }

    @PostMapping("/{id}/close")
    public ShiftDtos.CounterShiftDto closeShift(
            @PathVariable Long id,
            @Valid @RequestBody ShiftDtos.CloseShiftRequest request
    ) {
        return shiftService.closeShift(id, request);
    }
}
