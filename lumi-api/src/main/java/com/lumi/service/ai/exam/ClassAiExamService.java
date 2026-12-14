package com.lumi.service.ai.exam;

import com.lumi.service.ai.AiChatException;
import com.lumi.service.ai.exam.ExamAiModels.*;
import com.lumi.service.dto.studyClass.ClassAiExamDTO;
import com.lumi.service.dto.studyClass.ClassExamDTO;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Điều phối tạo đề AI. Không có transaction ở đây để lời gọi AI không giữ kết nối và khóa DB. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "lumi.ai.exam.enabled", havingValue = "true")
public class ClassAiExamService {

    private static final Logger LOG = LoggerFactory.getLogger(ClassAiExamService.class);
    /** Lần đầu và tối đa 2 vòng sinh bù. */
    static final int MAX_ROUNDS = 3;
    /** Nhóm nhỏ để một phản hồi hỏng chỉ mất vài câu. */
    static final int QUESTIONS_PER_CALL = 5;
    /** Nhỏ hơn timeout 180 giây của trang tạo đề. */
    private static final Duration TIME_BUDGET = Duration.ofSeconds(165);

    private final ClassAiExamDraftService drafts;
    private final ExamSourceService books;
    private final ExamUploadSourceService uploads;
    private final ExamQuestionGenerator generator;
    private final ExamAnswerVerifier verifier;
    private final AiExamProperties properties;

    public ClassAiExamDTO.Sources sources(Long classId) {
        int remaining = drafts.remainingToday(classId);
        return new ClassAiExamDTO.Sources(books.books(), remaining, properties.getMaxQuestions());
    }

    /** Có ít nhất một câu dùng được thì luôn lưu đề nháp, kể cả khi chưa đủ ma trận. */
    public ClassAiExamDTO.Review generate(Long classId, ClassAiExamDTO.GenerateRequest input, MultipartFile file) {
        boolean upload = "UPLOAD".equals(input.sourceType());
        if (upload) uploads.precheck(file);
        Long batchId = drafts.reserve(classId, input);
        Instant deadline = Instant.now().plus(TIME_BUDGET);
        Long examId;
        Map<String, Integer> rejections = new TreeMap<>();
        try {
            Source source = upload ? uploads.load(file) : books.load(input.documentId(), input.unitKeys());
            Map<Integer, Integer> blueprint = new TreeMap<>();
            input.blueprint().forEach(row -> blueprint.put(row.difficulty(), row.count()));
            List<CheckedQuestion> result = build(source, blueprint, List.of(), deadline, rejections);
            examId = drafts.saveDraft(classId, batchId, input, source, result);
        } catch (RuntimeException failure) {
            drafts.fail(batchId, rejections);
            throw failure;
        }
        return drafts.review(classId, examId);
    }

    public ClassAiExamDTO.Review review(Long classId, Long examId) {
        return drafts.review(classId, examId);
    }

    /** Bù các câu còn thiếu của đề nháp; không dùng thêm lượt tạo đề trong ngày. */
    public ClassAiExamDTO.Review complete(Long classId, Long examId) {
        var ticket = drafts.beginComplete(classId, examId);
        if (!ticket.missing().isEmpty()) {
            Source source = source(ticket.request(), ticket.uploadSource());
            List<CheckedQuestion> added = build(
                source,
                ticket.missing(),
                ticket.contents(),
                Instant.now().plus(TIME_BUDGET),
                new TreeMap<>()
            );
            drafts.finishComplete(classId, examId, source, added);
        }
        return drafts.review(classId, examId);
    }

    public ClassAiExamDTO.Review edit(Long classId, Long examId, Long questionId, ClassAiExamDTO.EditQuestion input) {
        drafts.edit(classId, examId, questionId, input);
        return drafts.review(classId, examId);
    }

    public ClassAiExamDTO.Review regenerate(Long classId, Long examId, Long questionId) {
        var ticket = drafts.beginRegenerate(classId, examId, questionId);
        Map<Integer, Integer> one = new TreeMap<>(Map.of(ticket.difficulty(), 1));
        CheckedQuestion replacement = build(
            source(ticket.request(), ticket.uploadSource()),
            one,
            ticket.otherContents(),
            Instant.now().plus(TIME_BUDGET),
            new TreeMap<>()
        ).getFirst();
        // Không thay câu đang có bằng một câu chưa đạt.
        if (!replacement.check().passed()) {
            throw new ResponseStatusException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "AI chưa tạo được câu thay thế đạt kiểm tra. Câu cũ được giữ nguyên"
            );
        }
        drafts.finishRegenerate(classId, examId, questionId, ticket.version(), replacement);
        return drafts.review(classId, examId);
    }

    public ClassAiExamDTO.Review confirm(Long classId, Long examId, Long questionId) {
        drafts.confirm(classId, examId, questionId);
        return drafts.review(classId, examId);
    }

    public ClassExamDTO.Summary approve(Long classId, Long examId, ClassAiExamDTO.ApproveRequest input) {
        return drafts.approve(classId, examId, input);
    }

    public void delete(Long classId, Long examId) {
        drafts.delete(classId, examId);
    }

    private Source source(ClassAiExamDTO.GenerateRequest request, Source upload) {
        return upload != null ? upload : books.load(request.documentId(), request.unitKeys());
    }

    /**
     * Soạn dư rồi lấy đủ câu, ưu tiên câu đạt kiểm tra. Một nhóm hỏng không làm mất nhóm khác; dịch vụ AI dừng giữa chừng
     * thì trả những câu đã có. Chỉ ném lỗi khi không có câu nào.
     */
    private List<CheckedQuestion> build(
        Source source,
        Map<Integer, Integer> required,
        List<String> existing,
        Instant deadline,
        Map<String, Integer> rejections
    ) {
        List<CheckedQuestion> pool = new ArrayList<>();
        List<String> known = new ArrayList<>(existing);
        Set<String> keys = existing.stream().map(ExamQuestionValidator::duplicateKey).collect(Collectors.toCollection(HashSet::new));
        AiChatException failure = null;

        rounds: for (int round = 0; round < MAX_ROUNDS; round++) {
            Map<Integer, Integer> missing = missing(pool, required);
            if (missing.isEmpty()) break;
            for (Map<Integer, Integer> part : parts(withSpares(missing))) {
                List<GeneratedQuestion> ready = new ArrayList<>();
                try {
                    GeneratedBatch batch = generator.generate(source, part, known, deadline);
                    if (!batch.supported()) {
                        rejections.merge("AI báo nguồn không đủ", 1, Integer::sum);
                        continue;
                    }
                    for (GeneratedQuestion raw : batch.questions()) {
                        GeneratedQuestion question = repair(raw);
                        String reason = ExamQuestionValidator.rejectReason(question, source, keys);
                        if (reason != null) {
                            reject(rejections, round, reason);
                            continue;
                        }
                        keys.add(ExamQuestionValidator.duplicateKey(question.content()));
                        known.add(question.content());
                        // Xét trước khi xáo để không giữ lời giải nhắc tới vị trí đáp án.
                        String defect = ExamQuestionValidator.defect(question);
                        GeneratedQuestion shuffled = shuffleOptions(question);
                        if (defect == null) {
                            ready.add(shuffled);
                        } else {
                            reject(rejections, round, defect);
                            pool.add(checked(source, shuffled, new CheckResult(false, defect)));
                        }
                    }
                } catch (AiChatException error) {
                    if (!error.isMalformedResponse()) {
                        failure = error;
                        break rounds;
                    }
                    reject(rejections, round, "AI trả dữ liệu sai định dạng");
                    failure = error;
                    continue;
                }
                if (ready.isEmpty()) continue;

                Map<Integer, CheckResult> results;
                try {
                    results = check(source, ready, deadline);
                } catch (AiChatException error) {
                    // Câu đã soạn không bị mất, nhưng chưa kiểm thì chưa thể xác nhận.
                    ready.forEach(item -> pool.add(checked(source, item, new CheckResult(false, "AI chưa kiểm được câu này"))));
                    reject(rejections, round, "AI chưa kiểm được câu này");
                    failure = error;
                    if (!error.isMalformedResponse()) break rounds;
                    continue;
                }
                for (int index = 0; index < ready.size(); index++) {
                    GeneratedQuestion question = ready.get(index);
                    CheckResult result = results.getOrDefault(index + 1, new CheckResult(false, "AI không giải được câu này"));
                    if (!result.passed()) reject(rejections, round, result.message());
                    if (!result.ungrounded()) pool.add(checked(source, question, result));
                }
            }
        }

        List<CheckedQuestion> selected = select(pool, required);
        if (selected.isEmpty()) {
            if (failure != null) throw failure;
            throw new ResponseStatusException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "AI chưa tạo được câu nào dùng được từ nội dung này. Vui lòng thử lại hoặc chọn thêm bài"
            );
        }
        selected.sort(Comparator.comparing(item -> item.question().difficulty()));
        return selected;
    }

    private Map<Integer, CheckResult> check(Source source, List<GeneratedQuestion> questions, Instant deadline) {
        List<Unsolved> unsolved = new ArrayList<>();
        Map<Integer, Integer> expected = new HashMap<>();
        for (int index = 0; index < questions.size(); index++) {
            GeneratedQuestion question = questions.get(index);
            unsolved.add(new Unsolved(index + 1, question.content(), question.options(), source.segment(question.sourceNumber()).text()));
            expected.put(index + 1, question.correctIndex());
        }
        return verifier.verify(unsolved, expected, deadline);
    }

    private CheckedQuestion checked(Source source, GeneratedQuestion question, CheckResult result) {
        return new CheckedQuestion(question, source.segment(question.sourceNumber()), result);
    }

    /** Đủ số câu từng mức, ưu tiên câu đạt; thiếu thì lấy câu cần giáo viên xem. */
    private List<CheckedQuestion> select(List<CheckedQuestion> pool, Map<Integer, Integer> required) {
        List<CheckedQuestion> selected = new ArrayList<>();
        required.forEach((level, count) ->
            pool
                .stream()
                .filter(item -> level.equals(item.question().difficulty()))
                .sorted(Comparator.comparing((CheckedQuestion item) -> !item.check().passed()))
                .limit(count)
                .forEach(selected::add)
        );
        return selected;
    }

    private Map<Integer, Integer> missing(List<CheckedQuestion> pool, Map<Integer, Integer> required) {
        Map<Integer, Integer> missing = new TreeMap<>(required);
        for (CheckedQuestion item : pool) {
            if (item.check().passed()) {
                missing.computeIfPresent(item.question().difficulty(), (level, count) -> count > 1 ? count - 1 : null);
            }
        }
        return missing;
    }

    private Map<Integer, Integer> withSpares(Map<Integer, Integer> missing) {
        Map<Integer, Integer> result = new TreeMap<>();
        missing.forEach((level, count) -> result.put(level, count + (int) Math.ceil(count * 0.3)));
        return result;
    }

    private List<Map<Integer, Integer>> parts(Map<Integer, Integer> remaining) {
        List<Map<Integer, Integer>> parts = new ArrayList<>();
        Map<Integer, Integer> part = new TreeMap<>();
        int size = 0;
        for (var entry : remaining.entrySet()) {
            for (int i = 0; i < entry.getValue(); i++) {
                part.merge(entry.getKey(), 1, Integer::sum);
                if (++size == QUESTIONS_PER_CALL) {
                    parts.add(part);
                    part = new TreeMap<>();
                    size = 0;
                }
            }
        }
        if (!part.isEmpty()) parts.add(part);
        return parts;
    }

    private void reject(Map<String, Integer> rejections, int round, String reason) {
        rejections.merge(reason, 1, Integer::sum);
        LOG.info("AI exam question not accepted: round={}, reason={}", round, reason);
    }

    private GeneratedQuestion repair(GeneratedQuestion question) {
        if (question == null) return null;
        return new GeneratedQuestion(
            ExamQuestionValidator.repairLatex(question.content()),
            question.options() == null ? null : question.options().stream().map(ExamQuestionValidator::repairOption).toList(),
            question.correctIndex(),
            ExamQuestionValidator.repairLatex(question.explanation()),
            question.difficulty(),
            question.sourceNumber()
        );
    }

    /** Model hay đặt đáp án đúng ở cùng vị trí, nên xáo lại ở server. */
    private GeneratedQuestion shuffleOptions(GeneratedQuestion question) {
        List<Integer> order = new ArrayList<>(List.of(0, 1, 2, 3));
        Collections.shuffle(order);
        return new GeneratedQuestion(
            question.content(),
            order.stream().map(question.options()::get).toList(),
            order.indexOf(question.correctIndex()),
            question.explanation(),
            question.difficulty(),
            question.sourceNumber()
        );
    }
}
