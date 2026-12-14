package com.lumi.service;

import com.lumi.service.dto.ParentPracticeDTO;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

public interface ParentPracticeService {
    List<ParentPracticeDTO.TagOption> listSubjectTags(Long subjectId);

    ParentPracticeDTO.BankQuestionPage searchQuestionBank(
        Long subjectId,
        List<Long> nodeIds,
        String difficultyTier,
        String keyword,
        Long lastId,
        Integer size
    );

    List<ParentPracticeDTO.BankQuestionItem> getSimilarQuestions(List<Long> parentQuestionIds);

    ParentPracticeDTO.UploadedImageResponse uploadQuestionImage(MultipartFile file);

    ParentPracticeDTO.PracticeSummary createParentPractice(ParentPracticeDTO.CreatePracticeRequest request);

    ParentPracticeDTO.EditPracticeResponse getPracticeForEdit(Long examId);

    ParentPracticeDTO.PracticeSummary updateParentPractice(Long examId, ParentPracticeDTO.CreatePracticeRequest request);

    List<ParentPracticeDTO.PracticeSummary> listPractices(Long requestedStudentId, Long subjectId);

    ParentPracticeDTO.PracticeDetailResponse getPracticeDetail(Long examId, String mode);

    ParentPracticeDTO.PracticeDetailResponse submitPractice(Long examId, ParentPracticeDTO.SubmitPracticeRequest request);
}
