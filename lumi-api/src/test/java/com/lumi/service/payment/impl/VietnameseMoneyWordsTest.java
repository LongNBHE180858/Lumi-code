package com.lumi.service.payment.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class VietnameseMoneyWordsTest {

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
            "0|Không đồng.",
            "5|Năm đồng.",
            "15|Mười lăm đồng.",
            "21|Hai mươi mốt đồng.",
            "24|Hai mươi tư đồng.",
            "105|Một trăm lẻ năm đồng.",
            "1000000|Một triệu đồng chẵn.",
            "1100000|Một triệu một trăm nghìn đồng chẵn.",
            "150000|Một trăm năm mươi nghìn đồng chẵn.",
            "1000500|Một triệu năm trăm đồng.",
            "1005000|Một triệu không trăm lẻ năm nghìn đồng chẵn.",
            "2015000000|Hai tỷ không trăm mười lăm triệu đồng chẵn.",
            "1234567|Một triệu hai trăm ba mươi tư nghìn năm trăm sáu mươi bảy đồng.",
        }
    )
    void readsAmountInVietnamese(String amount, String expected) {
        assertThat(VietnameseMoneyWords.of(new BigDecimal(amount))).isEqualTo(expected);
    }

    @Test
    void roundsMoneyScaleAndKeepsNull() {
        assertThat(VietnameseMoneyWords.of(new BigDecimal("110000.00"))).isEqualTo("Một trăm mười nghìn đồng chẵn.");
        assertThat(VietnameseMoneyWords.of(null)).isNull();
    }

    @Test
    void rejectsNegativeAmount() {
        assertThatThrownBy(() -> VietnameseMoneyWords.of(new BigDecimal("-1"))).isInstanceOf(IllegalArgumentException.class);
    }
}
