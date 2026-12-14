package com.lumi.web.rest;

import com.lumi.service.QuestionBankService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.studyClass.QuestionBankDTO;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/instructor/question-banks")
@PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
public class QuestionBankResource {

    private final QuestionBankService questionBankService;

    public QuestionBankResource(QuestionBankService questionBankService) {
        this.questionBankService = questionBankService;
    }

    private <T> ResponseEntity<APIResponse<T>> result(HttpStatus status, T data) {
        return ResponseEntity.status(status).body(
            APIResponse.<T>builder().status(status.value()).code(1000).message("Thành công").data(data).build()
        );
    }

    @Operation(summary = "Lấy danh sách ngân hàng câu hỏi")
    @GetMapping
    public ResponseEntity<APIResponse<List<QuestionBankDTO.BankSummary>>> listBanks(@RequestParam(required = false) Long classId) {
        return result(HttpStatus.OK, questionBankService.listBanks(classId));
    }

    @Operation(summary = "Tạo ngân hàng câu hỏi")
    @PostMapping
    public ResponseEntity<APIResponse<QuestionBankDTO.BankSummary>> createBank(@Valid @RequestBody QuestionBankDTO.CreateBank input) {
        return result(HttpStatus.CREATED, questionBankService.createBank(input));
    }

    @Operation(summary = "Cập nhật tên hoặc phạm vi kho câu hỏi (PRACTICE / EXAM_ONLY)")
    @PatchMapping("/{bankId}")
    public ResponseEntity<APIResponse<QuestionBankDTO.BankSummary>> updateBank(
        @PathVariable Long bankId,
        @Valid @RequestBody QuestionBankDTO.UpdateBank input
    ) {
        return result(HttpStatus.OK, questionBankService.updateBank(bankId, input));
    }

    @Operation(summary = "Lấy câu hỏi trong ngân hàng")
    @GetMapping("/{bankId}/questions")
    public ResponseEntity<APIResponse<List<QuestionBankDTO.QuestionItem>>> listQuestions(
        @PathVariable Long bankId,
        @RequestParam(required = false) String topic,
        @RequestParam(required = false) Integer difficulty
    ) {
        return result(HttpStatus.OK, questionBankService.listQuestions(bankId, topic, difficulty));
    }

    @Operation(summary = "Thêm câu hỏi vào ngân hàng")
    @PostMapping("/{bankId}/questions")
    public ResponseEntity<APIResponse<QuestionBankDTO.QuestionItem>> addQuestion(
        @PathVariable Long bankId,
        @Valid @RequestBody QuestionBankDTO.CreateQuestion input
    ) {
        return result(HttpStatus.CREATED, questionBankService.addQuestion(bankId, input));
    }

    @Operation(summary = "Cập nhật câu hỏi trong ngân hàng")
    @PutMapping("/{bankId}/questions/{questionId}")
    public ResponseEntity<APIResponse<QuestionBankDTO.QuestionItem>> updateQuestion(
        @PathVariable Long bankId,
        @PathVariable Long questionId,
        @Valid @RequestBody QuestionBankDTO.CreateQuestion input
    ) {
        return result(HttpStatus.OK, questionBankService.updateQuestion(bankId, questionId, input));
    }

    @Operation(summary = "Tải mẫu Excel nhập câu hỏi")
    @GetMapping("/template")
    public ResponseEntity<byte[]> downloadTemplate() {
        byte[] excelBytes = questionBankService.generateExcelTemplate();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        headers.setContentDisposition(ContentDisposition.attachment().filename("Mau_Cau_Hoi_Lumi.xlsx").build());
        return new ResponseEntity<>(excelBytes, headers, HttpStatus.OK);
    }

    @Operation(summary = "Nhập câu hỏi từ tệp Excel")
    @PostMapping(value = "/{bankId}/import-excel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<APIResponse<QuestionBankDTO.ImportResult>> importExcel(
        @PathVariable Long bankId,
        @RequestParam("file") MultipartFile file,
        @RequestParam(value = "defaultTopic", required = false) String defaultTopic
    ) {
        QuestionBankDTO.ImportResult importResult = questionBankService.importExcel(bankId, file, defaultTopic);
        if (!importResult.errors().isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                APIResponse.<QuestionBankDTO.ImportResult>builder()
                    .status(HttpStatus.BAD_REQUEST.value())
                    .code(1001)
                    .message("File Excel có " + importResult.errors().size() + " lỗi. Vui lòng sửa lại theo danh sách.")
                    .data(importResult)
                    .build()
            );
        }
        return result(HttpStatus.OK, importResult);
    }

    @Operation(summary = "Lấy danh sách chủ đề trong ngân hàng câu hỏi")
    @GetMapping("/{bankId}/topics")
    public ResponseEntity<APIResponse<List<QuestionBankDTO.TopicSummary>>> getTopics(@PathVariable Long bankId) {
        return result(HttpStatus.OK, questionBankService.getTopicsSummary(bankId));
    }

    @Operation(summary = "Tổng hợp chủ đề và độ khó từ nhiều kho câu hỏi (đã khử trùng)")
    @GetMapping("/topics")
    public ResponseEntity<APIResponse<List<QuestionBankDTO.TopicSummary>>> getTopicsForBanks(@RequestParam("bankIds") List<Long> bankIds) {
        return result(HttpStatus.OK, questionBankService.getTopicsSummaryForBanks(bankIds));
    }

    @Operation(summary = "Lấy danh sách nhãn chủ đề riêng của lớp")
    @GetMapping("/classes/{classId}/topics")
    public ResponseEntity<APIResponse<List<QuestionBankDTO.ClassTopicItem>>> listClassTopics(@PathVariable Long classId) {
        return result(HttpStatus.OK, questionBankService.listClassTopics(classId));
    }

    @Operation(summary = "Đổi tên hoặc gộp nhãn chủ đề trong lớp")
    @PostMapping("/classes/{classId}/topics/manage")
    public ResponseEntity<APIResponse<List<QuestionBankDTO.ClassTopicItem>>> manageClassTopic(
        @PathVariable Long classId,
        @Valid @RequestBody QuestionBankDTO.ManageTopicRequest input
    ) {
        return result(HttpStatus.OK, questionBankService.renameOrMergeClassTopic(classId, input));
    }
}
