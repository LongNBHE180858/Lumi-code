package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.lumi.service.dto.StudentCourseLearningResponseDTO.LessonItem;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class StudentLessonDetailResponseDTO {

    private Long courseId;
    private Long courseVersion;
    private Long chapterId;
    private String chapterTitle;
    private int lessonNumber;
    private int totalLessons;
    private LessonItem lesson;
    private StudentLessonProgressDTO progress;
    private Long previousLessonId;
    private Long nextLessonId;
    private String defaultTab;
}
