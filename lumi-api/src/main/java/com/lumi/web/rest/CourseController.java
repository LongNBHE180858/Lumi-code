package com.lumi.web.rest;

import com.lumi.service.CourseService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.CourseBrowseRequest;
import com.lumi.service.dto.CourseBrowseResponse;
import com.lumi.service.dto.CourseCheckoutDTO;
import com.lumi.service.dto.CourseOverviewResponse;
import com.lumi.service.dto.CourseReviewsResponse;
import com.lumi.service.storage.CourseObjectStorage.Access;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/courses")
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class CourseController {
    //khi tham số gửi lên bị thiếu hoặc sai kiểu sẽ thả ra lỗi 400, theo format, hệ thống ưu tiên gọi ExceptionHandler ở trong controller trước hơn ở ngoài
    @ExceptionHandler({ MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class })
    public ResponseEntity<APIResponse<Void>> handleInvalidParameters(Exception exception) {
        return ResponseEntity.badRequest().body(APIResponse.<Void>builder()
            .status(400).code(400).message("Tham số yêu cầu bị thiếu hoặc không đúng kiểu dữ liệu.").build());
    }

    CourseService service;

    @Operation(summary = "Browse courses", description = "Search, filter and paginate public courses")
    @GetMapping("/browse")
    public ResponseEntity<APIResponse<CourseBrowseResponse>> browse(
        @Valid @ModelAttribute CourseBrowseRequest request,
        @ParameterObject @PageableDefault(size = 6) Pageable pageable
    ) {
        APIResponse<CourseBrowseResponse> response = APIResponse.<CourseBrowseResponse>builder()
            .code(1000)
            .status(HttpStatus.OK.value())
            .message("Lấy danh sách khóa học thành công")
            .data(service.browse(request, pageable))
            .build();

        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Get course overview", description = "Get public course information and full curriculum")
    @GetMapping("/{id}/overview")
    public ResponseEntity<APIResponse<CourseOverviewResponse>> overview(@PathVariable("id") Long id) {
        APIResponse<CourseOverviewResponse> response = APIResponse.<CourseOverviewResponse>builder()
            .code(1000)
            .status(HttpStatus.OK.value())
            .message("Lấy thông tin chi tiết khóa học thành công")
            .data(service.overview(id))
            .build();

        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @GetMapping("/{id}/intro-video/playback")
    public ResponseEntity<APIResponse<Access>> introVideoPlayback(@PathVariable("id") Long id) {
        var response = APIResponse.<Access>builder().code(1000).status(HttpStatus.OK.value()).data(service.introVideoPlayback(id)).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @Operation(summary = "Get course reviews", description = "Get paginated public course reviews and rating statistics")
    @GetMapping("/{id}/reviews")
    public ResponseEntity<APIResponse<CourseReviewsResponse>> reviews(
        @PathVariable("id") Long id,
        @ParameterObject @PageableDefault(size = 5, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        APIResponse<CourseReviewsResponse> response = APIResponse.<CourseReviewsResponse>builder()
            .code(1000)
            .status(HttpStatus.OK.value())
            .message("Lấy đánh giá khóa học thành công")
            .data(service.reviews(id, pageable))
            .build();

        return ResponseEntity.ok(response);
    }

    @Operation(summary = "Get course checkout", description = "Get checkout information for a linked child of the current parent without creating an order")
    @GetMapping("/{courseId}/checkout")
    @PreAuthorize("hasRole('PARENT')")
    public ResponseEntity<APIResponse<CourseCheckoutDTO>> getCheckout(
        @PathVariable("courseId") Long courseId,
        @RequestParam("studentId") Long studentId
    ) {
        APIResponse<CourseCheckoutDTO> response = APIResponse.<CourseCheckoutDTO>builder()
            .code(1000)
            .status(HttpStatus.OK.value())
            .message("Lấy thông tin đăng ký khóa học thành công")
            .data(service.getCheckout(courseId, studentId))
            .build();

        return ResponseEntity.ok(response);
    }

}
