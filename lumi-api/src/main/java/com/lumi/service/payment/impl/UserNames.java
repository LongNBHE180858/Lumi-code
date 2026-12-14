package com.lumi.service.payment.impl;

import com.lumi.domain.User;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.util.StringUtils;

// Dùng chung cho biên nhận và lịch sử mua hàng.
final class UserNames {

    private UserNames() {}

    // Quy ước dự án: firstName = họ và tên đệm, lastName = tên (giống CourseMapper.userDisplayName).
    // Thiếu cả hai thì dùng login.
    static String fullName(User user) {
        String name = Stream.of(user.getFirstName(), user.getLastName())
            .filter(StringUtils::hasText)
            .map(String::trim)
            .collect(Collectors.joining(" "));
        return name.isEmpty() ? user.getLogin() : name;
    }
}
