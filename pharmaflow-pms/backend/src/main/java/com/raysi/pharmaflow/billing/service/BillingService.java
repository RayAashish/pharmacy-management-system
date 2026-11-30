package com.raysi.pharmaflow.billing.service;

import com.raysi.pharmaflow.billing.model.BillStatus;
import com.raysi.pharmaflow.billing.dto.BillingDtos;

import org.jspecify.annotations.Nullable;

import java.util.List;

public interface BillingService {

    BillingDtos.SalesBillDto finalizeBill(BillingDtos.FinalizeBillRequest request);

    BillingDtos.SalesBillDto holdBill(BillingDtos.HoldBillRequest request);

    List<BillingDtos.HeldBillSummaryDto> listHeldBills();

    void discardHeldBill(Long id);

    BillingDtos.SalesBillDto getBill(Long id);

    List<BillingDtos.SalesBillDto> searchBills(@Nullable BillStatus status, @Nullable String q);

    BillingDtos.SalesBillDto voidBill(Long id, BillingDtos.VoidBillRequest request);

    BillingDtos.CustomerLedgerDto getCustomerLedger(Long customerId);

    BillingDtos.CustomerInvoicePageDto getCustomerInvoices(Long customerId, int page, int size, @Nullable String q);

    BillingDtos.LastCustomerRxDto getLastCustomerRx(Long customerId);
}
