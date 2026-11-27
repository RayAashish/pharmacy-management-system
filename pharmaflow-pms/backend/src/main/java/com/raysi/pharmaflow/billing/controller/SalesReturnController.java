package com.raysi.pharmaflow.billing.controller;

import com.raysi.pharmaflow.billing.dto.SalesReturnDtos;
import com.raysi.pharmaflow.billing.service.SalesReturnService;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/returns")
public class SalesReturnController {

    private final SalesReturnService salesReturnService;

    public SalesReturnController(SalesReturnService salesReturnService) {
        this.salesReturnService = salesReturnService;
    }

    @GetMapping
    public List<SalesReturnDtos.SalesReturnDto> listReturns(@RequestParam(required = false) @Nullable String q) {
        return salesReturnService.listReturns(q);
    }

    @GetMapping("/{id}")
    public SalesReturnDtos.SalesReturnDto getReturn(@PathVariable Long id) {
        return salesReturnService.getReturn(id);
    }

    @GetMapping("/bill/{billId}")
    public List<SalesReturnDtos.SalesReturnDto> listReturnsForBill(@PathVariable Long billId) {
        return salesReturnService.listReturnsForBill(billId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SalesReturnDtos.SalesReturnDto createReturn(
            @Valid @RequestBody SalesReturnDtos.CreateSalesReturnRequest request
    ) {
        return salesReturnService.createSalesReturn(request);
    }
}
