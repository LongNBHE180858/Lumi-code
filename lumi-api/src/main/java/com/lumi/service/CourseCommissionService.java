package com.lumi.service;

import com.lumi.domain.Setting;
import com.lumi.repository.SettingRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class CourseCommissionService {

    private static final String KEY = "course.lumiCommissionPercent";
    private static final BigDecimal DEFAULT_PERCENT = new BigDecimal("20.00");
    private static final BigDecimal HUNDRED = new BigDecimal("100.00");
    private static final String INSTRUCTOR_VAT_KEY = "course.instructorVatPercent";
    private static final String INSTRUCTOR_PIT_KEY = "course.instructorPitPercent";
    private static final String LUMI_VAT_KEY = "course.lumiVatPercent";

    private final SettingRepository settingRepository;

    public record TaxRates(BigDecimal instructorVatPercent, BigDecimal instructorPitPercent, BigDecimal lumiVatPercent) {
        public BigDecimal maxLumiPercent() {
            return HUNDRED.subtract(instructorVatPercent).subtract(instructorPitPercent);
        }
    }

    @Transactional(readOnly = true)
    public TaxRates getTaxRates() {
        return new TaxRates(rate(INSTRUCTOR_VAT_KEY, "5.00"), rate(INSTRUCTOR_PIT_KEY, "2.00"), rate(LUMI_VAT_KEY, "8.00"));
    }

    private BigDecimal rate(String key, String defaultValue) {
        return settingRepository
            .findBySettingKey(key)
            .map(setting -> new BigDecimal(setting.getSettingValue()))
            .orElse(new BigDecimal(defaultValue));
    }

    @Transactional
    public TaxRates updateTaxRates(TaxRates rates) {
        if (
            rates == null ||
            !validRate(rates.instructorVatPercent()) ||
            !validRate(rates.instructorPitPercent()) ||
            !validRate(rates.lumiVatPercent()) ||
            rates.maxLumiPercent().signum() < 0
        ) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Mỗi tỷ lệ thuế phải từ 0 đến 100%, tối đa 2 chữ số thập phân; tổng thuế giảng viên không vượt 100%."
            );
        }
        if (getLumiPercent().compareTo(rates.maxLumiPercent()) > 0) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Cần giảm tỷ lệ hoa hồng LUMI trước để đủ phần khấu trừ thuế giảng viên."
            );
        }
        saveRate(INSTRUCTOR_VAT_KEY, rates.instructorVatPercent());
        saveRate(INSTRUCTOR_PIT_KEY, rates.instructorPitPercent());
        saveRate(LUMI_VAT_KEY, rates.lumiVatPercent());
        return getTaxRates();
    }

    private boolean validRate(BigDecimal rate) {
        return rate != null && rate.scale() <= 2 && rate.signum() >= 0 && rate.compareTo(HUNDRED) <= 0;
    }

    private void saveRate(String key, BigDecimal value) {
        Setting setting = settingRepository.findBySettingKey(key).orElseGet(Setting::new);
        setting.setSettingKey(key);
        setting.setSettingValue(value.setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        settingRepository.saveAndFlush(setting);
    }

    @Transactional(readOnly = true)
    public BigDecimal getLumiPercent() {
        return settingRepository
            .findBySettingKey(KEY)
            .map(setting -> new BigDecimal(setting.getSettingValue()))
            .orElse(DEFAULT_PERCENT);
    }

    @Transactional
    public BigDecimal updateLumiPercent(BigDecimal percent) {
        BigDecimal maxPercent = getTaxRates().maxLumiPercent();
        if (percent == null || percent.scale() > 2 || percent.signum() < 0 || percent.compareTo(maxPercent) > 0) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Tỷ lệ LUMI phải từ 0 đến " +
                    maxPercent.stripTrailingZeros().toPlainString() +
                    "%, tối đa 2 chữ số thập phân để đủ phần thuế giảng viên."
            );
        }
        Setting setting = settingRepository.findBySettingKey(KEY).orElseGet(Setting::new);
        setting.setSettingKey(KEY);
        setting.setSettingValue(percent.setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        settingRepository.saveAndFlush(setting);
        return percent.setScale(2, RoundingMode.UNNECESSARY);
    }

    public BigDecimal getInstructorPercent(BigDecimal lumiPercent) {
        return HUNDRED.subtract(lumiPercent);
    }
}
