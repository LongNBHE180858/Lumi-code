package com.lumi.web.rest;

import com.lumi.service.criteria.CourseCriteria;
import com.lumi.service.dto.InstructorCourseDTOs.*;
import com.lumi.service.impl.InstructorCourseServiceImpl;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tech.jhipster.web.util.PaginationUtil;

@RestController
@org.springframework.security.access.prepost.PreAuthorize("@instructorAccessService.canUseInstructorFeatures()")
@Validated
@RequestMapping("/api/instructor/courses")
public class InstructorCourseResource {

    private final InstructorCourseServiceImpl service;

    public InstructorCourseResource(InstructorCourseServiceImpl service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<ManageCourse>> list(
        CourseCriteria criteria,
        @org.springdoc.core.annotations.ParameterObject @PageableDefault(
            size = 20,
            sort = { "updatedAt", "id" },
            direction = Sort.Direction.DESC
        ) Pageable pageable
    ) {
        var page = service.list(criteria, pageable);
        return ResponseEntity.ok()
            .headers(PaginationUtil.generatePaginationHttpHeaders(ServletUriComponentsBuilder.fromCurrentRequest(), page))
            .body(page.getContent());
    }

    @GetMapping("/system")
    public ResponseEntity<List<ManageCourse>> listSystem(
        CourseCriteria criteria,
        @org.springdoc.core.annotations.ParameterObject @PageableDefault(
            size = 20,
            sort = { "updatedAt", "id" },
            direction = Sort.Direction.DESC
        ) Pageable pageable
    ) {
        var page = service.listSystemCourses(criteria, pageable);
        return ResponseEntity.ok()
            .headers(PaginationUtil.generatePaginationHttpHeaders(ServletUriComponentsBuilder.fromCurrentRequest(), page))
            .body(page.getContent());
    }

    @PostMapping("/{courseId}/publish-system")
    public Builder publishSystem(@PathVariable Long courseId, @Valid @RequestBody PublishSystemCourse input) {
        return service.publishSystemCourse(courseId, input.version());
    }

    @PostMapping("/{courseId}/unpublish-system")
    public Builder unpublishSystem(@PathVariable Long courseId, @Valid @RequestBody PublishSystemCourse input) {
        return service.unpublishSystemCourse(courseId, input.version());
    }

    @PostMapping("/{courseId}/init-from-curriculum")
    public Builder initFromCurriculum(
        @PathVariable Long courseId,
        @RequestParam(name = "overwrite", defaultValue = "false") boolean overwrite,
        @RequestParam(name = "semester", required = false) Integer semester,
        @RequestParam(name = "includeTags", required = false, defaultValue = "true") Boolean includeTags
    ) {
        return service.initFromCurriculum(courseId, overwrite, semester, includeTags);
    }

    @DeleteMapping("/{courseId}")
    public ResponseEntity<Void> delete(@PathVariable Long courseId, @RequestParam @Min(0) Long version) {
        service.delete(courseId, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping
    public ResponseEntity<Builder> create(@Valid @RequestBody(required = false) CreateDraft input) {
        Builder result = service.create(input);
        return ResponseEntity.created(URI.create("/api/instructor/courses/" + result.course().getId() + "/builder")).body(result);
    }

    @GetMapping("/{courseId}/builder")
    public Builder get(@PathVariable Long courseId) {
        return service.get(courseId);
    }

    @GetMapping("/{courseId}/sgk-options")
    public List<SgkChapterOption> sgkOptions(@PathVariable Long courseId) {
        return service.getSgkOptions(courseId);
    }

    @PutMapping("/{courseId}/basic-info")
    public Builder basicInfo(@PathVariable Long courseId, @Valid @RequestBody BasicInfo input) {
        return service.basicInfo(courseId, input);
    }

    @GetMapping("/{courseId}/review")
    public ReviewState review(@PathVariable Long courseId) {
        return service.get(courseId).review();
    }

    @PostMapping("/{courseId}/review-requests")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Builder submitReview(@PathVariable Long courseId, @Valid @RequestBody SubmitReview input) {
        return service.submitReview(courseId, input);
    }

    @PostMapping("/{courseId}/review-requests/withdraw")
    public Builder withdrawReview(@PathVariable Long courseId, @Valid @RequestBody WithdrawReview input) {
        return service.withdrawReview(courseId, input);
    }

    @PostMapping("/{courseId}/request-edit")
    public Builder requestEdit(@PathVariable Long courseId, @RequestBody(required = false) java.util.Map<String, String> body) {
        String reason = body != null ? body.get("reason") : null;
        return service.requestEdit(courseId, reason);
    }

    @PutMapping("/{courseId}/pricing")
    public Builder pricing(@PathVariable Long courseId, @Valid @RequestBody Pricing input) {
        return service.pricing(courseId, input);
    }

    @PostMapping("/{courseId}/chapters")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Builder addChapter(@PathVariable Long courseId, @Valid @RequestBody ChapterInput input) {
        return service.addChapter(courseId, input);
    }

    @PutMapping("/{courseId}/chapters/{chapterId}")
    public Builder updateChapter(@PathVariable Long courseId, @PathVariable Long chapterId, @Valid @RequestBody ChapterInput input) {
        return service.updateChapter(courseId, chapterId, input);
    }

    @DeleteMapping("/{courseId}/chapters/{chapterId}")
    public Builder deleteChapter(@PathVariable Long courseId, @PathVariable Long chapterId, @RequestParam @Min(0) Long version) {
        return service.deleteChapter(courseId, chapterId, version);
    }

    @PostMapping("/{courseId}/chapters/{chapterId}/lessons")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Builder addLesson(@PathVariable Long courseId, @PathVariable Long chapterId, @Valid @RequestBody LessonInput input) {
        return service.addLesson(courseId, chapterId, input);
    }

    @PutMapping("/{courseId}/lessons/{lessonId}")
    public Builder updateLesson(@PathVariable Long courseId, @PathVariable Long lessonId, @Valid @RequestBody LessonInput input) {
        return service.updateLesson(courseId, lessonId, input);
    }

    @DeleteMapping("/{courseId}/lessons/{lessonId}")
    public Builder deleteLesson(@PathVariable Long courseId, @PathVariable Long lessonId, @RequestParam @Min(0) Long version) {
        return service.deleteLesson(courseId, lessonId, version);
    }

    @PutMapping("/{courseId}/curriculum/order")
    public Builder reorder(@PathVariable Long courseId, @Valid @RequestBody CurriculumOrder input) {
        return service.reorder(courseId, input);
    }

    @PutMapping("/{courseId}/lessons/{lessonId}/move")
    public Builder moveLesson(@PathVariable Long courseId, @PathVariable Long lessonId, @Valid @RequestBody MoveLesson input) {
        return service.moveLesson(courseId, lessonId, input);
    }

    @PutMapping("/{courseId}/lessons/{lessonId}/materials/{materialId}")
    public Builder renameMaterial(
        @PathVariable Long courseId,
        @PathVariable Long lessonId,
        @PathVariable Long materialId,
        @Valid @RequestBody MaterialInput input
    ) {
        return service.renameMaterial(courseId, lessonId, materialId, input);
    }

    @PutMapping("/{courseId}/lessons/{lessonId}/materials/order")
    public Builder reorderMaterials(@PathVariable Long courseId, @PathVariable Long lessonId, @Valid @RequestBody MaterialOrder input) {
        return service.reorderMaterials(courseId, lessonId, input);
    }

    @DeleteMapping("/{courseId}/lessons/{lessonId}/materials/{materialId}")
    public Builder deleteMaterial(
        @PathVariable Long courseId,
        @PathVariable Long lessonId,
        @PathVariable Long materialId,
        @RequestParam @Min(0) Long version
    ) {
        return service.deleteMaterial(courseId, lessonId, materialId, version);
    }
}
