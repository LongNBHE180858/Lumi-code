package com.lumi.service.impl;

import com.lumi.service.BankAccountLookupService;
import com.lumi.web.rest.errors.BadRequestAlertException;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Service Implementation for {@link BankAccountLookupService}.
 */
@Service
public class BankAccountLookupServiceImpl implements BankAccountLookupService {

    private static final Logger LOG = LoggerFactory.getLogger(BankAccountLookupServiceImpl.class);
    private static final String ENTITY_NAME = "teacherTaxVerification";
    private static final String VIETQR_QUICKLINK_TEMPLATE = "https://img.vietqr.io/image/{bank}-{account}-compact2.png";

    private static final Map<String, String> BANK_BINS = Map.ofEntries(
        Map.entry("VCB", "970436"),
        Map.entry("ICB", "970415"),
        Map.entry("BIDV", "970418"),
        Map.entry("VBA", "970405"),
        Map.entry("MB", "970422"),
        Map.entry("TCB", "970407"),
        Map.entry("ACB", "970416"),
        Map.entry("VPB", "970432"),
        Map.entry("TPB", "970423"),
        Map.entry("STB", "970403"),
        Map.entry("HDB", "970437"),
        Map.entry("OCB", "970448"),
        Map.entry("VIB", "970441"),
        Map.entry("SHB", "970443"),
        Map.entry("EIB", "970431"),
        Map.entry("MSB", "970426"),
        Map.entry("LPB", "970449"),
        Map.entry("SEAB", "970440")
    );

    private final boolean enabled;
    private final String lookupUrl;
    private final String clientId;
    private final String apiKey;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public BankAccountLookupServiceImpl(
        @Value("${lumi.bank-lookup.enabled:false}") boolean enabled,
        @Value("${lumi.bank-lookup.url:https://api.vietqr.io/v2/lookup}") String lookupUrl,
        @Value("${lumi.bank-lookup.client-id:}") String clientId,
        @Value("${lumi.bank-lookup.api-key:}") String apiKey,
        ObjectMapper objectMapper
    ) {
        this.enabled = enabled;
        this.lookupUrl = lookupUrl;
        this.clientId = clientId;
        this.apiKey = apiKey;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(8));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public boolean isProviderEnabled() {
        return enabled && apiKey != null && !apiKey.isBlank();
    }

    @Override
    public VerifiedBankOwner verifyAccountOwner(String bankCode, String bankAccount, String submittedHolderName) {
        String normalizedSubmitted = BankAccountLookupService.normalizeName(submittedHolderName);
        if (normalizedSubmitted.length() < 2 || !normalizedSubmitted.matches("^[A-Z][A-Z0-9 ]+$")) {
            throw new BadRequestAlertException(
                "Vui lòng nhập Tên chủ tài khoản ngân hàng hợp lệ (chữ cái không dấu, tối thiểu 2 ký tự).",
                ENTITY_NAME,
                "invalidAccountHolderName"
            );
        }

        if (isProviderEnabled()) {
            String providerName = lookupFromProvider(bankCode, bankAccount);
            if (!providerName.equals(normalizedSubmitted)) {
                throw new BadRequestAlertException(
                    "Tên chủ tài khoản ngân hàng không khớp với dữ liệu tra cứu NAPAS (" + providerName + ").",
                    ENTITY_NAME,
                    "bankOwnerMismatch"
                );
            }
            return new VerifiedBankOwner(providerName, true);
        }

        return new VerifiedBankOwner(normalizedSubmitted, false);
    }

    @Override
    public VerifiedBankOwner lookupAccountOwner(String bankCode, String bankAccount) {
        if (!isProviderEnabled()) {
            throw new BadRequestAlertException(
                "Hệ thống chưa bật tra cứu tự động NAPAS. Vui lòng tự nhập chính xác Tên chủ tài khoản ngân hàng.",
                ENTITY_NAME,
                "bankLookupDisabled"
            );
        }
        String providerName = lookupFromProvider(bankCode, bankAccount);
        return new VerifiedBankOwner(providerName, true);
    }

    @Override
    public String buildVietQrImageUrl(String bankCode, String bankAccount, String accountHolderName) {
        if (bankCode == null || bankCode.isBlank() || bankAccount == null || bankAccount.isBlank()) {
            return null;
        }
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(VIETQR_QUICKLINK_TEMPLATE);
        if (accountHolderName != null && !accountHolderName.isBlank()) {
            return builder
                .queryParam("accountName", "{holder}")
                .encode()
                .buildAndExpand(
                    Map.of(
                        "bank",
                        bankCode.trim().toUpperCase(Locale.ROOT),
                        "account",
                        bankAccount.trim(),
                        "holder",
                        accountHolderName.trim()
                    )
                )
                .toUriString();
        }
        return builder
            .encode()
            .buildAndExpand(Map.of("bank", bankCode.trim().toUpperCase(Locale.ROOT), "account", bankAccount.trim()))
            .toUriString();
    }

    private String lookupFromProvider(String bankCode, String bankAccount) {
        String bin = BANK_BINS.getOrDefault(bankCode.trim().toUpperCase(Locale.ROOT), bankCode.trim());
        try {
            String body = restClient
                .post()
                .uri(lookupUrl)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .header("x-client-id", clientId == null ? "" : clientId)
                .header("x-api-key", apiKey)
                .body(Map.of("bin", bin, "accountNumber", bankAccount.trim()))
                .retrieve()
                .body(String.class);

            JsonNode root = objectMapper.readTree(body);
            String code = root.path("code").asText("");
            String accountName = root.path("data").path("accountName").asText("");
            if (!"00".equals(code) || accountName.isBlank()) {
                throw new BadRequestAlertException(
                    "Không tra cứu được thông tin tài khoản ngân hàng qua NAPAS. Vui lòng kiểm tra lại ngân hàng và số tài khoản.",
                    ENTITY_NAME,
                    "bankLookupNotFound"
                );
            }
            return BankAccountLookupService.normalizeName(accountName);
        } catch (BadRequestAlertException ex) {
            throw ex;
        } catch (Exception ex) {
            LOG.warn("Bank lookup service unavailable for bankCode={}", bankCode);
            throw new BadRequestAlertException(
                "Dịch vụ tra cứu tài khoản ngân hàng tạm thời không khả dụng. Vui lòng thử lại sau.",
                ENTITY_NAME,
                "bankLookupUnavailable"
            );
        }
    }
}
