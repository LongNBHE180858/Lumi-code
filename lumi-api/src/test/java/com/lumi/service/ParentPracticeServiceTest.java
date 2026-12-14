package com.lumi.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.lumi.domain.*;
import com.lumi.repository.*;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.service.dto.ParentPracticeDTO;
import com.lumi.service.impl.ParentPracticeServiceImpl;
import com.lumi.service.storage.CourseFileValidator;
import com.lumi.service.storage.CourseObjectStorage;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class ParentPracticeServiceTest {

    @Mock
    UserRepository userRepository;

    @Mock
    ParentStudentLinkRepository parentStudentLinkRepository;

    @Mock
    SubjectRepository subjectRepository;

    @Mock
    KnowledgeNodeRepository knowledgeNodeRepository;

    @Mock
    QuestionRepository questionRepository;

    @Mock
    QuestionOptionRepository questionOptionRepository;

    @Mock
    QuestionKnowledgeLinkRepository questionKnowledgeLinkRepository;

    @Mock
    ExamRepository examRepository;

    @Mock
    ExamQuestionRepository examQuestionRepository;

    @Mock
    ExamAttemptRepository examAttemptRepository;

    @Mock
    ExamAnswerRepository examAnswerRepository;

    @Mock
    StudentKnowledgeProgressRepository studentKnowledgeProgressRepository;

    @Mock
    CourseFileValidator courseFileValidator;

    @Mock
    CourseObjectStorage courseObjectStorage;

    private ParentPracticeServiceImpl service;
    private User parentUser;
    private User studentUser;
    private Subject mathSubject;
    private KnowledgeNode tagNode;

    @BeforeEach
    void setUp() {
        service = new ParentPracticeServiceImpl(
            userRepository,
            parentStudentLinkRepository,
            subjectRepository,
            knowledgeNodeRepository,
            questionRepository,
            questionOptionRepository,
            questionKnowledgeLinkRepository,
            examRepository,
            examQuestionRepository,
            examAttemptRepository,
            examAnswerRepository,
            studentKnowledgeProgressRepository,
            courseFileValidator,
            courseObjectStorage,
            JsonMapper.builder().build()
        );

        Authority parentAuth = new Authority();
        parentAuth.setName(AuthoritiesConstants.PARENT);
        parentUser = new User();
        parentUser.setId(10L);
        parentUser.setLogin("parent01");
        parentUser.setFirstName("Phu");
        parentUser.setLastName("Huynh");
        parentUser.setAuthorities(Set.of(parentAuth));

        Authority studentAuth = new Authority();
        studentAuth.setName(AuthoritiesConstants.STUDENT);
        studentUser = new User();
        studentUser.setId(20L);
        studentUser.setLogin("student01");
        studentUser.setFirstName("Binh");
        studentUser.setLastName("NT");
        studentUser.setAuthorities(Set.of(studentAuth));

        mathSubject = new Subject().id(1L).name("Toán");
        Grade g2 = new Grade().id(2L).level(2).name("Lớp 2");
        tagNode = new KnowledgeNode().id(101L).title("Bài 2: Tia số").subject(mathSubject).grade(g2).semester(1);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void mockAuth(String login, String role) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(login, "token", List.of(new SimpleGrantedAuthority(role)))
        );
    }

    @Test
    void createParentPracticeSavesExamWithManualQuestionAndTags() {
        mockAuth("parent01", AuthoritiesConstants.PARENT);
        when(userRepository.findOneWithAuthoritiesByLogin("parent01")).thenReturn(Optional.of(parentUser));

        ParentStudentLink link = new ParentStudentLink().parent(parentUser).student(studentUser).status("LINKED");
        when(parentStudentLinkRepository.findByParentIdWithStudent(10L)).thenReturn(List.of(link));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(mathSubject));
        when(knowledgeNodeRepository.findAllById(anyCollection())).thenReturn(List.of(tagNode));
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> {
            Question q = inv.getArgument(0);
            q.setId(500L);
            return q;
        });
        when(questionKnowledgeLinkRepository.findByQuestionIdInWithNode(anyCollection())).thenReturn(
            List.of(new QuestionKnowledgeLink().question(new Question().id(500L)).knowledgeNode(tagNode))
        );
        when(examRepository.save(any(Exam.class))).thenAnswer(inv -> {
            Exam e = inv.getArgument(0);
            e.setId(900L);
            return e;
        });
        ExamQuestionRepository.AssessmentQuestionCount cnt = new ExamQuestionRepository.AssessmentQuestionCount() {
            @Override
            public Long getExamId() {
                return 900L;
            }

            @Override
            public Long getQuestionCount() {
                return 1L;
            }
        };
        when(examQuestionRepository.countCourseAssessmentQuestions(List.of(900L))).thenReturn(List.of(cnt));
        when(examAttemptRepository.findByExamIdInAndStudentIdOrderByStartTimeDesc(List.of(900L), 20L)).thenReturn(List.of());

        ParentPracticeDTO.CreatePracticeRequest req = ParentPracticeDTO.CreatePracticeRequest.builder()
            .studentId(20L)
            .subjectId(1L)
            .title("Ôn tập Tia số")
            .focusType("WEAKNESS")
            .durationMinutes(15)
            .knowledgeNodeIds(List.of(101L))
            .manualQuestions(
                List.of(
                    ParentPracticeDTO.ManualQuestionInput.builder()
                        .content("Số liền sau của 9 là bao nhiêu?")
                        .difficulty(2)
                        .options(
                            List.of(
                                new ParentPracticeDTO.ManualOptionInput("8", false),
                                new ParentPracticeDTO.ManualOptionInput("10", true)
                            )
                        )
                        .build()
                )
            )
            .build();

        ParentPracticeDTO.PracticeSummary summary = service.createParentPractice(req);

        assertThat(summary.getExamId()).isEqualTo(900L);
        assertThat(summary.getTitle()).isEqualTo("Ôn tập Tia số");
        assertThat(summary.getQuestionCount()).isEqualTo(1);
        assertThat(summary.getTags()).extracting(ParentPracticeDTO.TagOption::getNodeId).containsExactly(101L);
        verify(examQuestionRepository, times(1)).save(any(ExamQuestion.class));
    }

    @Test
    void submitPracticeGradesAnswersAndUpdatesKnowledgeProgress() {
        mockAuth("student01", AuthoritiesConstants.STUDENT);
        when(userRepository.findOneWithAuthoritiesByLogin("student01")).thenReturn(Optional.of(studentUser));

        Exam exam = new Exam()
            .id(900L)
            .title("Ôn tập Tia số")
            .durationMinutes(15)
            .assessmentType(ParentPracticeServiceImpl.ASSESSMENT_TYPE_PARENT_PRACTICE)
            .assessmentConfig("{\"subjectId\":1,\"focusType\":\"WEAKNESS\",\"knowledgeNodeIds\":[101]}")
            .createdBy(parentUser)
            .assignedStudent(studentUser);
        when(examRepository.findOneWithEagerRelationships(900L)).thenReturn(Optional.of(exam));

        Question q = new Question().id(500L).content("Số liền sau của 9?").difficulty(2);
        ExamQuestion eq = new ExamQuestion().id(1L).exam(exam).question(q).orderIndex(1).score(BigDecimal.ONE);
        when(examQuestionRepository.findByExamIdOrderByOrderIndexAsc(900L)).thenReturn(List.of(eq));

        QuestionOption optWrong = new QuestionOption().id(1001L).question(q).content("8").isCorrect(false).orderIndex(0);
        QuestionOption optRight = new QuestionOption().id(1002L).question(q).content("10").isCorrect(true).orderIndex(1);
        when(questionOptionRepository.findByQuestionIdInOrderByOrderIndexAsc(anyCollection())).thenReturn(List.of(optWrong, optRight));

        when(examAttemptRepository.save(any(ExamAttempt.class))).thenAnswer(inv -> {
            ExamAttempt a = inv.getArgument(0);
            if (a.getId() == null) a.setId(700L);
            return a;
        });
        when(examAnswerRepository.save(any(ExamAnswer.class))).thenAnswer(inv -> {
            ExamAnswer ans = inv.getArgument(0);
            ans.setId(800L);
            return ans;
        });

        QuestionKnowledgeLink qLink = new QuestionKnowledgeLink().question(q).knowledgeNode(tagNode).weight(BigDecimal.ONE);
        when(questionKnowledgeLinkRepository.findByQuestionIdInWithNode(anyCollection())).thenReturn(List.of(qLink));
        when(examAnswerRepository.findGradedLearningAnswersByStudentId(20L)).thenReturn(List.of());
        when(studentKnowledgeProgressRepository.findFirstByStudentIdAndKnowledgeNodeId(20L, 101L)).thenReturn(Optional.empty());

        ExamAttempt submittedAttempt = new ExamAttempt()
            .id(700L)
            .exam(exam)
            .student(studentUser)
            .status("SUBMITTED")
            .score(new BigDecimal("100.00"));
        when(examAttemptRepository.findByExamIdAndStudentIdOrderByStartTimeDesc(900L, 20L)).thenReturn(List.of(submittedAttempt));
        when(examAttemptRepository.findByExamIdInAndStudentIdOrderByStartTimeDesc(List.of(900L), 20L)).thenReturn(
            List.of(submittedAttempt)
        );
        when(examAnswerRepository.findByAttemptId(700L)).thenReturn(
            List.of(new ExamAnswer().id(800L).attempt(submittedAttempt).question(q).option(optRight).isCorrect(true))
        );
        when(knowledgeNodeRepository.findAllById(anyCollection())).thenReturn(List.of(tagNode));
        when(examQuestionRepository.countCourseAssessmentQuestions(List.of(900L))).thenReturn(List.of());

        ParentPracticeDTO.SubmitPracticeRequest submitReq = ParentPracticeDTO.SubmitPracticeRequest.builder()
            .answers(List.of(new ParentPracticeDTO.AnswerInput(500L, 1002L)))
            .build();

        ParentPracticeDTO.PracticeDetailResponse res = service.submitPractice(900L, submitReq);

        assertThat(res.isRevealAnswers()).isTrue();
        assertThat(res.getSummary().getLatestScore()).isEqualByComparingTo("100.00");
        verify(studentKnowledgeProgressRepository, times(1)).save(
            argThat(p -> p.getMasteryScore().compareTo(new BigDecimal("100.00")) == 0)
        );
    }

    @Test
    void createParentPracticeRequiresAtLeastOneTagAndRejectsInlineBase64() {
        mockAuth("parent01", AuthoritiesConstants.PARENT);
        when(userRepository.findOneWithAuthoritiesByLogin("parent01")).thenReturn(Optional.of(parentUser));
        ParentStudentLink link = new ParentStudentLink().parent(parentUser).student(studentUser).status("LINKED");
        when(parentStudentLinkRepository.findByParentIdWithStudent(10L)).thenReturn(List.of(link));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(mathSubject));

        ParentPracticeDTO.CreatePracticeRequest missingTagReq = ParentPracticeDTO.CreatePracticeRequest.builder()
            .studentId(20L)
            .subjectId(1L)
            .title("Thiếu tag")
            .knowledgeNodeIds(List.of())
            .bankQuestionIds(List.of(1L))
            .build();

        assertThatThrownBy(() -> service.createParentPractice(missingTagReq)).hasMessageContaining(
            "Vui lòng chọn ít nhất 1 đơn vị kiến thức"
        );

        when(knowledgeNodeRepository.findAllById(anyCollection())).thenReturn(List.of(tagNode));
        ParentPracticeDTO.CreatePracticeRequest base64Req = ParentPracticeDTO.CreatePracticeRequest.builder()
            .studentId(20L)
            .subjectId(1L)
            .title("Chứa base64")
            .knowledgeNodeIds(List.of(101L))
            .manualQuestions(
                List.of(
                    ParentPracticeDTO.ManualQuestionInput.builder()
                        .content("![img](data:image/png;base64,AAAA)")
                        .difficulty(2)
                        .options(
                            List.of(new ParentPracticeDTO.ManualOptionInput("A", true), new ParentPracticeDTO.ManualOptionInput("B", false))
                        )
                        .build()
                )
            )
            .build();

        assertThatThrownBy(() -> service.createParentPractice(base64Req)).hasMessageContaining("tải lên cloud");
    }
}
