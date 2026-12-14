package com.lumi.service.dto.ai;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatRequest(
    @NotBlank(message = "Câu hỏi không được để trống.")
    // Chốt kỹ thuật chặn chuỗi quá dài; giới hạn nghiệp vụ 3.000 từ (GB-67) vẫn do ChatContextService kiểm tra.
    @Size(max = ChatRequest.MAX_QUESTION_CHARACTERS, message = "Câu hỏi quá dài.")
    String question
) {
    public static final int MAX_QUESTION_CHARACTERS = 20_000;
}
