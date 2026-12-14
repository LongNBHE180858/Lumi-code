package com.lumi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lumi.domain.Setting;
import com.lumi.repository.SettingRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class CourseCommissionServiceTest {

    @Mock
    private SettingRepository repository;

    @Test
    void defaultsToTwentyPercentUntilConfigured() {
        CourseCommissionService service = new CourseCommissionService(repository);
        when(repository.findBySettingKey("course.lumiCommissionPercent")).thenReturn(Optional.empty());

        assertThat(service.getLumiPercent()).isEqualByComparingTo("20");
        assertThat(service.getInstructorPercent(service.getLumiPercent())).isEqualByComparingTo("80");
    }

    @Test
    void acceptsDecimalPercentAndStoresItUnderGenericKey() {
        CourseCommissionService service = new CourseCommissionService(repository);
        when(repository.findBySettingKey(any())).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(Setting.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(service.updateLumiPercent(new BigDecimal("20.5"))).isEqualByComparingTo("20.5");
        ArgumentCaptor<Setting> setting = ArgumentCaptor.forClass(Setting.class);
        verify(repository).saveAndFlush(setting.capture());
        assertThat(setting.getValue().getSettingKey()).isEqualTo("course.lumiCommissionPercent");
        assertThat(setting.getValue().getSettingValue()).isEqualTo("20.50");
        assertThat(service.getInstructorPercent(new BigDecimal("20.5"))).isEqualByComparingTo("79.5");
    }

    @Test
    void rejectsOutOfRangeOrExcessPrecision() {
        CourseCommissionService service = new CourseCommissionService(repository);
        for (String invalid : new String[] { "-0.01", "93.01", "100", "20.555" }) {
            assertThatThrownBy(() -> service.updateLumiPercent(new BigDecimal(invalid)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(error -> assertThat(((ResponseStatusException) error).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        verify(repository, never()).saveAndFlush(any(Setting.class));
    }

    @Test
    void savesTaxRatesAndAppliesTheirTotalToCommissionLimit() {
        CourseCommissionService service = new CourseCommissionService(repository);
        java.util.Map<String, Setting> stored = new java.util.HashMap<>();
        when(repository.findBySettingKey(any())).thenAnswer(invocation -> Optional.ofNullable(stored.get(invocation.getArgument(0))));
        when(repository.saveAndFlush(any(Setting.class))).thenAnswer(invocation -> {
            Setting setting = invocation.getArgument(0);
            stored.put(setting.getSettingKey(), setting);
            return setting;
        });

        var rates = service.updateTaxRates(
            new CourseCommissionService.TaxRates(new BigDecimal("6.5"), new BigDecimal("2"), new BigDecimal("10"))
        );

        assertThat(rates.maxLumiPercent()).isEqualByComparingTo("91.5");
        ArgumentCaptor<Setting> saved = ArgumentCaptor.forClass(Setting.class);
        verify(repository, org.mockito.Mockito.times(3)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues())
            .extracting(Setting::getSettingKey)
            .containsExactly("course.instructorVatPercent", "course.instructorPitPercent", "course.lumiVatPercent");
        assertThatThrownBy(() -> service.updateLumiPercent(new BigDecimal("92"))).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void rejectsTaxRatesThatExceedTheCurrentCommissionOrPrecision() {
        CourseCommissionService service = new CourseCommissionService(repository);
        when(repository.findBySettingKey("course.lumiCommissionPercent")).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
            service.updateTaxRates(new CourseCommissionService.TaxRates(new BigDecimal("79"), new BigDecimal("2"), new BigDecimal("8")))
        ).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() ->
            service.updateTaxRates(new CourseCommissionService.TaxRates(new BigDecimal("5.001"), new BigDecimal("2"), new BigDecimal("8")))
        ).isInstanceOf(ResponseStatusException.class);
        verify(repository, never()).saveAndFlush(any(Setting.class));
    }
}
