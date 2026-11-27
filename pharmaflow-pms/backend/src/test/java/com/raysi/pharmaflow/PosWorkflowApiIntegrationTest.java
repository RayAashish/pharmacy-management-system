package com.raysi.pharmaflow;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PosWorkflowApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void healthPublicEndpointsLoginHoldResumeAndRbacWorkEndToEnd() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database").value("UP"));

        mockMvc.perform(get("/api/v1/settings/public"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantSlug").value("kenish-medico"));

        // Login with Cashier PIN
        MvcResult cashierLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"cashier","pin":"3333","terminalCode":"Counter-2"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.terminalCode").value("Counter-2"))
                .andExpect(jsonPath("$.user.role").value("CASHIER"))
                .andExpect(jsonPath("$.user.tenantSlug").value("kenish-medico"))
                .andReturn();

        String cashierToken = objectMapper.readTree(cashierLogin.getResponse().getContentAsString())
                .get("token").asString();

        // Cashier cannot update store settings (ADMIN only)
        mockMvc.perform(put("/api/v1/settings")
                        .header("Authorization", "Bearer " + cashierToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "storeName":"Attempt",
                                  "legalName":"Attempt LLC",
                                  "tagline":"",
                                  "logoUrl":"/logo.svg",
                                  "licenseNumber":"LIC-1",
                                  "taxRegistrationNo":"TAX-1",
                                  "address":"Addr",
                                  "phone":"555",
                                  "email":"",
                                  "receiptFooter":"Footer",
                                  "receiptPaperSize":"80MM",
                                  "calendarMode":"AD_ONLY",
                                  "fiscalYearCode":"2026-27",
                                  "currencySymbol":"$"
                                }
                                """))
                .andExpect(status().isForbidden());

        // Cashier can hold a bill and resume/finalize it
        MvcResult heldResult = mockMvc.perform(post("/api/v1/bills/hold")
                        .header("Authorization", "Bearer " + cashierToken)
                        .header("X-Terminal-Code", "Counter-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerName": "Walk-in Queue",
                                  "holdLabel": "Counter-2 Parked Test",
                                  "items": [
                                    {"itemId": 1, "sellUnitMode": "BASE_UNIT", "quantity": 5, "discountPercent": 0}
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HELD"))
                .andReturn();

        long heldId = objectMapper.readTree(heldResult.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(get("/api/v1/bills/held")
                        .header("Authorization", "Bearer " + cashierToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").exists());

        MvcResult finalizedHeld = mockMvc.perform(post("/api/v1/bills/finalize")
                        .header("Authorization", "Bearer " + cashierToken)
                        .header("X-Terminal-Code", "Counter-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "heldBillId": %d,
                                  "customerName": "Walk-in Queue",
                                  "items": [
                                    {"itemId": 1, "sellUnitMode": "BASE_UNIT", "quantity": 5, "discountPercent": 0}
                                  ],
                                  "payments": [
                                    {"paymentMode": "CASH", "amount": 20.00, "referenceNo": ""}
                                  ]
                                }
                                """.formatted(heldId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FINALIZED"))
                .andReturn();

        JsonNode finalizedJson = objectMapper.readTree(finalizedHeld.getResponse().getContentAsString());
        assertThat(finalizedJson.get("id").asLong()).isEqualTo(heldId);

        // Cashier cannot void a finalized invoice
        mockMvc.perform(post("/api/v1/bills/" + heldId + "/void")
                        .header("Authorization", "Bearer " + cashierToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"voidReason\":\"Cashier test\"}"))
                .andExpect(status().isForbidden());

        // Login as Admin and export Controlled Drug Register CSV
        MvcResult adminLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"admin","password":"admin123","terminalCode":"Counter-1"}
                                """))
                .andExpect(status().isOk())
                .andReturn();

        String adminToken = objectMapper.readTree(adminLogin.getResponse().getContentAsString())
                .get("token").asString();

        mockMvc.perform(get("/api/v1/compliance/controlled-register/export")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"));
    }
}
