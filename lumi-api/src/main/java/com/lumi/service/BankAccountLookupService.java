package com.lumi.service;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Service Interface for bank account holder normalization, optional NAPAS provider lookup,
 * and VietQR verification image URL generation.
 */
public interface BankAccountLookupService {
    record VerifiedBankOwner(String normalizedHolderName, boolean verifiedViaProvider) {}

    boolean isProviderEnabled();

    VerifiedBankOwner verifyAccountOwner(String bankCode, String bankAccount, String submittedHolderName);

    VerifiedBankOwner lookupAccountOwner(String bankCode, String bankAccount);

    String buildVietQrImageUrl(String bankCode, String bankAccount, String accountHolderName);

    static String normalizeName(String value) {
        if (value == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replace('đ', 'd').replace('Đ', 'D');
        return decomposed.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9\\s]", " ").trim().replaceAll("\\s+", " ");
    }
}
