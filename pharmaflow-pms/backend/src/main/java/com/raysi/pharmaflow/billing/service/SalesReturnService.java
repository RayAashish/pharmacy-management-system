package com.raysi.pharmaflow.billing.service;

import com.raysi.pharmaflow.billing.dto.SalesReturnDtos;
import org.jspecify.annotations.Nullable;

import java.util.List;

public interface SalesReturnService {

    SalesReturnDtos.SalesReturnDto createSalesReturn(SalesReturnDtos.CreateSalesReturnRequest request);

    List<SalesReturnDtos.SalesReturnDto> listReturns(@Nullable String q);

    List<SalesReturnDtos.SalesReturnDto> listReturnsForBill(Long billId);

    SalesReturnDtos.SalesReturnDto getReturn(Long id);
}
