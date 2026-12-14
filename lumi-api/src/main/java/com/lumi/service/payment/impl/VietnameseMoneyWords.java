package com.lumi.service.payment.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

// Đọc số tiền VND thành chữ cho dòng "Số tiền bằng chữ" trên biên nhận, vd. "Một triệu đồng chẵn."
final class VietnameseMoneyWords {

    private static final String[] DIGITS = { "không", "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín" };
    // Mỗi nhóm 3 chữ số; sau "tỷ" đọc lặp lại "nghìn tỷ", "triệu tỷ".
    private static final String[] SCALES = { "", "nghìn", "triệu", "tỷ", "nghìn tỷ", "triệu tỷ" };

    private VietnameseMoneyWords() {}

    static String of(BigDecimal amount) {
        if (amount == null) return null;
        long value = amount.setScale(0, RoundingMode.HALF_UP).longValueExact();
        if (value < 0) throw new IllegalArgumentException("Số tiền không được âm");
        if (value == 0) return "Không đồng.";

        List<Integer> groups = new ArrayList<>();
        for (long rest = value; rest > 0; rest /= 1000) groups.add((int) (rest % 1000));
        if (groups.size() > SCALES.length) throw new IllegalArgumentException("Số tiền quá lớn");

        List<String> words = new ArrayList<>();
        for (int index = groups.size() - 1; index >= 0; index--) {
            int group = groups.get(index);
            if (group == 0) continue;
            // Nhóm đứng đầu đọc gọn ("mười lăm"), các nhóm sau đọc đủ ("không trăm mười lăm").
            words.add(readGroup(group, index < groups.size() - 1));
            if (!SCALES[index].isEmpty()) words.add(SCALES[index]);
        }
        String text = String.join(" ", words);
        String ending = value % 1000 == 0 ? " đồng chẵn." : " đồng.";
        return Character.toUpperCase(text.charAt(0)) + text.substring(1) + ending;
    }

    private static String readGroup(int group, boolean full) {
        int hundreds = group / 100;
        int tens = (group / 10) % 10;
        int units = group % 10;
        List<String> words = new ArrayList<>();

        if (hundreds > 0 || full) {
            words.add(DIGITS[hundreds]);
            words.add("trăm");
        }
        if (tens == 0) {
            if (units > 0 && !words.isEmpty()) words.add("lẻ");
        } else if (tens == 1) {
            words.add("mười");
        } else {
            words.add(DIGITS[tens]);
            words.add("mươi");
        }
        if (units == 1 && tens > 1) words.add("mốt");
        else if (units == 4 && tens > 1) words.add("tư");
        else if (units == 5 && tens > 0) words.add("lăm");
        else if (units > 0) words.add(DIGITS[units]);

        return String.join(" ", words);
    }
}
