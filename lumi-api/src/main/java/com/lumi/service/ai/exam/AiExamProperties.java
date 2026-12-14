package com.lumi.service.ai.exam;

import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "lumi.ai.exam")
public class AiExamProperties {

    private boolean enabled;
    /** Số lần tạo đề thành công tối đa của một giáo viên trong ngày (giờ Việt Nam). */
    private int dailyLimit = 10;
    private int maxQuestions = 30;
    /** Số lần kiểm lại hoặc sinh lại câu tối đa trong một đề nháp. */
    private int maxQuestionOperations = 30;
    private int maxSourceChars = 60_000;
    /** file_object_key của các sách được phép dùng để ra đề. */
    private List<String> allowedBooks = List.of();
}
