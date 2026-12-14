package com.lumi.service.util;

import com.lumi.domain.ExamAnswer;
import com.lumi.domain.KnowledgeNode;
import com.lumi.domain.Lesson;
import com.lumi.domain.Question;
import com.lumi.domain.StudentKnowledgeProgress;
import com.lumi.service.dto.StudentPracticeDTO;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure calculation utilities for practice cluster evaluation and tiered (50/35/15) mastery scoring.
 */
public final class PracticeMasteryCalculator {

    public static final String CALCULATION_VERSION = "v2.0-tiered-50-35-15";
    public static final String CALCULATION_ROLLUP_VERSION = "v2.0-tiered-rollup";

    // config tính điểm câu hỏi Easy - Medium - Hardng
    public static final BigDecimal WEIGHT_EASY = BigDecimal.valueOf(50);
    public static final BigDecimal WEIGHT_MEDIUM = BigDecimal.valueOf(35);
    public static final BigDecimal WEIGHT_HARD = BigDecimal.valueOf(15);

    // config tính điểm câu hỏi chính và tương tự
    public static final BigDecimal FULL_CREDIT = new BigDecimal("1.00");
    public static final BigDecimal SIMILAR_RECOVERY_CREDIT = new BigDecimal("0.80");
    public static final BigDecimal ZERO_CREDIT = new BigDecimal("0.00");

    public static final BigDecimal BAYES_PRIOR_SAMPLES_M = BigDecimal.valueOf(5);
    public static final BigDecimal BAYES_PRIOR_MEAN_C = new BigDecimal("0.50");
    public static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private PracticeMasteryCalculator() {}

    public enum DifficultyTier {
        EASY(WEIGHT_EASY),
        MEDIUM(WEIGHT_MEDIUM),
        HARD(WEIGHT_HARD);

        private final BigDecimal weight;

        DifficultyTier(BigDecimal weight) {
            this.weight = weight;
        }

        public BigDecimal getWeight() {
            return weight;
        }
    }

    public record EvaluatedCluster(
        Long rootQuestionId,
        Set<Long> answeredQuestionIds,
        DifficultyTier tier,
        BigDecimal credit,
        Lesson lesson
    ) {}

    public record MasteryComputation(
        BigDecimal masteryScore,
        BigDecimal bayesianMasteryScore,
        BigDecimal deficitPercentage,
        int totalClusters,
        int easyCount,
        int mediumCount,
        int hardCount,
        BigDecimal easyCredit,
        BigDecimal mediumCredit,
        BigDecimal hardCredit,
        String confidenceLevel
    ) {}

    private static final class AttemptClusterBucket {

        final Long attemptId;
        boolean mainCorrect;
        boolean anySimilarCorrect;
        Instant latestAt = Instant.EPOCH;
        Lesson lesson;

        AttemptClusterBucket(Long attemptId) {
            this.attemptId = attemptId;
        }

        void record(ExamAnswer ans, boolean isSimilar) {
            boolean correct = Boolean.TRUE.equals(ans.getIsCorrect());
            if (isSimilar) {
                if (correct) {
                    this.anySimilarCorrect = true;
                }
            } else if (correct) {
                this.mainCorrect = true;
            }
            Instant ts = ans.getUpdatedAt();
            if (ts == null && ans.getAttempt() != null) {
                ts = ans.getAttempt().getStartTime();
            }
            if (ts != null && ts.isAfter(this.latestAt)) {
                this.latestAt = ts;
            }
            if (this.lesson == null && ans.getAttempt() != null && ans.getAttempt().getExam() != null) {
                this.lesson = ans.getAttempt().getExam().getLesson();
            }
        }

        BigDecimal resolveCredit() {
            if (mainCorrect) return FULL_CREDIT;
            if (anySimilarCorrect) return SIMILAR_RECOVERY_CREDIT;
            return ZERO_CREDIT;
        }
    }

    private static final class TierAccumulator {

        int count;
        BigDecimal credit = ZERO_CREDIT;

        void add(BigDecimal clusterCredit) {
            count++;
            credit = credit.add(clusterCredit);
        }
    }

    public static Integer resolveEffectiveDifficulty(Question question) {
        if (question == null) return 3;
        if (question.getPreviousQuestion() != null && question.getPreviousQuestion().getDifficulty() != null) {
            return question.getPreviousQuestion().getDifficulty();
        }
        return question.getDifficulty() != null ? question.getDifficulty() : 3;
    }

    public static DifficultyTier resolveDifficultyTier(Integer difficulty) {
        if (difficulty != null && difficulty <= 2) return DifficultyTier.EASY;
        if (difficulty != null && difficulty >= 4) return DifficultyTier.HARD;
        return DifficultyTier.MEDIUM;
    }

    public static List<ExamAnswer> mergeAnswers(List<ExamAnswer> baseAnswers, List<ExamAnswer> extraAnswers) {
        Map<String, ExamAnswer> merged = new LinkedHashMap<>();
        putValidAnswers(merged, baseAnswers);
        putValidAnswers(merged, extraAnswers);
        return new ArrayList<>(merged.values());
    }

    private static void putValidAnswers(Map<String, ExamAnswer> target, List<ExamAnswer> answers) {
        if (answers == null) return;
        for (ExamAnswer a : answers) {
            if (a != null && a.getQuestion() != null && a.getQuestion().getId() != null) {
                target.put(answerKey(a), a);
            }
        }
    }

    private static String answerKey(ExamAnswer a) {
        Long attId = a.getAttempt() != null && a.getAttempt().getId() != null ? a.getAttempt().getId() : 0L;
        return attId + ":" + a.getQuestion().getId();
    }

    /**
     * Gom các câu trả lời đã chấm theo cụm (câu chính + câu tương tự) và lấy kết quả ở lượt làm gần nhất của mỗi cụm:
     * - Đúng câu chính: 1.00
     * - Sai câu chính nhưng đúng câu tương tự: 0.80
     * - Sai cả hai: 0.00 (chỉ tính 1 lần cụm câu chính, không phạt kép)
     */
    public static List<EvaluatedCluster> evaluateLatestClusters(List<ExamAnswer> gradedAnswers, Map<Long, Question> knownRootQuestions) {
        if (gradedAnswers == null || gradedAnswers.isEmpty()) return List.of();

        Map<Long, Map<Long, AttemptClusterBucket>> bucketsByRoot = new LinkedHashMap<>();
        Map<Long, Question> rootQuestionById = new HashMap<>();
        if (knownRootQuestions != null) {
            rootQuestionById.putAll(knownRootQuestions);
        }
        Map<Long, Set<Long>> answeredQuestionIdsByRoot = new HashMap<>();

        for (ExamAnswer ans : gradedAnswers) {
            if (ans == null || ans.getIsCorrect() == null || ans.getQuestion() == null || ans.getQuestion().getId() == null) {
                continue;
            }
            Question q = ans.getQuestion();
            boolean isSimilar = q.getPreviousQuestion() != null && q.getPreviousQuestion().getId() != null;
            Question rootQ = isSimilar ? q.getPreviousQuestion() : q;
            Long rootId = rootQ.getId();
            if (rootId == null) continue;

            if (!rootQuestionById.containsKey(rootId) || (!isSimilar && q.getDifficulty() != null)) {
                rootQuestionById.put(rootId, rootQ);
            }
            answeredQuestionIdsByRoot.computeIfAbsent(rootId, k -> new LinkedHashSet<>()).add(q.getId());
            answeredQuestionIdsByRoot.get(rootId).add(rootId);

            Long attemptId = ans.getAttempt() != null && ans.getAttempt().getId() != null ? ans.getAttempt().getId() : 0L;
            AttemptClusterBucket bucket = bucketsByRoot
                .computeIfAbsent(rootId, k -> new LinkedHashMap<>())
                .computeIfAbsent(attemptId, AttemptClusterBucket::new);
            bucket.record(ans, isSimilar);
        }

        List<EvaluatedCluster> results = new ArrayList<>(bucketsByRoot.size());
        for (Map.Entry<Long, Map<Long, AttemptClusterBucket>> entry : bucketsByRoot.entrySet()) {
            Long rootId = entry.getKey();
            AttemptClusterBucket latestBucket = selectLatestBucket(entry.getValue().values());
            if (latestBucket == null) continue;

            Question rootQ = rootQuestionById.get(rootId);
            Integer diff = rootQ != null ? rootQ.getDifficulty() : null;
            DifficultyTier tier = resolveDifficultyTier(diff);
            results.add(
                new EvaluatedCluster(
                    rootId,
                    answeredQuestionIdsByRoot.getOrDefault(rootId, Set.of(rootId)),
                    tier,
                    latestBucket.resolveCredit(),
                    latestBucket.lesson
                )
            );
        }
        return results;
    }

    private static AttemptClusterBucket selectLatestBucket(Collection<AttemptClusterBucket> candidates) {
        AttemptClusterBucket latest = null;
        for (AttemptClusterBucket candidate : candidates) {
            if (latest == null) {
                latest = candidate;
                continue;
            }
            int cmp = candidate.latestAt.compareTo(latest.latestAt);
            if (cmp > 0 || (cmp == 0 && candidate.attemptId >= latest.attemptId)) {
                latest = candidate;
            }
        }
        return latest;
    }

    /**
     * Tính % thành thạo theo Phân tầng Độ khó (Dễ = 50%, TB = 35%, Khó = 15%):
     * 1) masteryScore: Trung bình cộng có trọng số thuần trên các tầng đã làm (đúng hết đạt tròn 100%).
     * 2) bayesianMasteryScore: Làm mượt Bayes từng tầng p_t = (k_t + m*C) / (n_t + m) với m = 5, C = 0.5 cho AI phân tích.
     */
    public static MasteryComputation computeTieredMastery(Collection<EvaluatedCluster> clusters) {
        if (clusters == null || clusters.isEmpty()) {
            return new MasteryComputation(null, null, null, 0, 0, 0, 0, ZERO_CREDIT, ZERO_CREDIT, ZERO_CREDIT, "NEW");
        }

        TierAccumulator easy = new TierAccumulator();
        TierAccumulator medium = new TierAccumulator();
        TierAccumulator hard = new TierAccumulator();

        for (EvaluatedCluster c : clusters) {
            switch (c.tier()) {
                case EASY -> easy.add(c.credit());
                case MEDIUM -> medium.add(c.credit());
                case HARD -> hard.add(c.credit());
            }
        }

        int totalClusters = easy.count + medium.count + hard.count;
        BigDecimal activeWeightSum = BigDecimal.ZERO;
        BigDecimal weightedRawSum = BigDecimal.ZERO;
        BigDecimal weightedBayesSum = BigDecimal.ZERO;
        BigDecimal bayesPriorNumerator = BAYES_PRIOR_SAMPLES_M.multiply(BAYES_PRIOR_MEAN_C); // 2.50

        Map<DifficultyTier, TierAccumulator> byTier = Map.of(
            DifficultyTier.EASY,
            easy,
            DifficultyTier.MEDIUM,
            medium,
            DifficultyTier.HARD,
            hard
        );
        int tiersAttempted = 0;
        for (DifficultyTier tier : DifficultyTier.values()) {
            TierAccumulator acc = byTier.get(tier);
            if (acc.count <= 0) continue;
            tiersAttempted++;
            BigDecimal countBd = BigDecimal.valueOf(acc.count);
            BigDecimal rawP = acc.credit.divide(countBd, 10, RoundingMode.HALF_UP);
            BigDecimal bayesP = acc.credit.add(bayesPriorNumerator).divide(countBd.add(BAYES_PRIOR_SAMPLES_M), 10, RoundingMode.HALF_UP);
            activeWeightSum = activeWeightSum.add(tier.getWeight());
            weightedRawSum = weightedRawSum.add(tier.getWeight().multiply(rawP));
            weightedBayesSum = weightedBayesSum.add(tier.getWeight().multiply(bayesP));
        }

        BigDecimal masteryScore = weightedRawSum
            .multiply(HUNDRED)
            .divide(activeWeightSum, 2, RoundingMode.HALF_UP)
            .max(BigDecimal.ZERO)
            .min(HUNDRED);
        BigDecimal bayesianMasteryScore = weightedBayesSum
            .multiply(HUNDRED)
            .divide(activeWeightSum, 2, RoundingMode.HALF_UP)
            .max(BigDecimal.ZERO)
            .min(HUNDRED);
        BigDecimal deficitPercentage = HUNDRED.subtract(masteryScore).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        String confidenceLevel = resolveConfidenceLevel(totalClusters, tiersAttempted);

        return new MasteryComputation(
            masteryScore,
            bayesianMasteryScore,
            deficitPercentage,
            totalClusters,
            easy.count,
            medium.count,
            hard.count,
            easy.credit.setScale(2, RoundingMode.HALF_UP),
            medium.credit.setScale(2, RoundingMode.HALF_UP),
            hard.credit.setScale(2, RoundingMode.HALF_UP),
            confidenceLevel
        );
    }

    public static String resolveConfidenceLevel(int totalClusters, int tiersAttempted) {
        if (totalClusters >= 20 && tiersAttempted >= 3) return "HIGH";
        if (totalClusters >= 5 && tiersAttempted >= 2) return "DEVELOPING";
        return "NEW";
    }

    public static StudentPracticeDTO.KnowledgeNodeProgress toKnowledgeNodeProgressDto(
        KnowledgeNode kn,
        StudentKnowledgeProgress progress,
        MasteryComputation dynamicComp
    ) {
        BigDecimal mastery =
            progress != null && progress.getMasteryScore() != null
                ? progress.getMasteryScore()
                : dynamicComp != null
                  ? dynamicComp.masteryScore()
                  : null;
        if (mastery == null) {
            return StudentPracticeDTO.KnowledgeNodeProgress.builder().knowledgeNodeId(kn.getId()).knowledgeNodeTitle(kn.getTitle()).build();
        }
        BigDecimal bayesian =
            progress != null && progress.getBayesianMasteryScore() != null
                ? progress.getBayesianMasteryScore()
                : dynamicComp != null
                  ? dynamicComp.bayesianMasteryScore()
                  : null;
        BigDecimal deficit = HUNDRED.subtract(mastery).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        boolean hasDynamicStats = dynamicComp != null && dynamicComp.totalClusters() > 0;
        Integer easyCount = hasDynamicStats ? dynamicComp.easyCount() : null;
        Integer mediumCount = hasDynamicStats ? dynamicComp.mediumCount() : null;
        Integer hardCount = hasDynamicStats ? dynamicComp.hardCount() : null;
        BigDecimal easyCredit = hasDynamicStats ? dynamicComp.easyCredit() : null;
        BigDecimal mediumCredit = hasDynamicStats ? dynamicComp.mediumCredit() : null;
        BigDecimal hardCredit = hasDynamicStats ? dynamicComp.hardCredit() : null;
        int total = hasDynamicStats
            ? dynamicComp.totalClusters()
            : progress != null && progress.getEvidenceCount() != null
              ? progress.getEvidenceCount()
              : 0;
        String confidence = hasDynamicStats ? dynamicComp.confidenceLevel() : resolveConfidenceLevel(total, total > 0 ? 1 : 0);

        return StudentPracticeDTO.KnowledgeNodeProgress.builder()
            .knowledgeNodeId(kn.getId())
            .knowledgeNodeTitle(kn.getTitle())
            .masteryScore(mastery)
            .bayesianMasteryScore(bayesian)
            .deficitPercentage(deficit)
            .evidenceCount(total)
            .easyCount(easyCount)
            .mediumCount(mediumCount)
            .hardCount(hardCount)
            .easyCredit(easyCredit)
            .mediumCredit(mediumCredit)
            .hardCredit(hardCredit)
            .confidenceLevel(confidence)
            .build();
    }
}
