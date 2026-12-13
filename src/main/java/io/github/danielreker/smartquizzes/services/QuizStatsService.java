package io.github.danielreker.smartquizzes.services;

import io.github.danielreker.smartquizzes.dao.entities.answers.AnswerEntity;
import io.github.danielreker.smartquizzes.dao.entities.questions.QuestionEntity;
import io.github.danielreker.smartquizzes.dao.entities.quiz.QuizEntity;
import io.github.danielreker.smartquizzes.dao.entities.submission.SubmissionEntity;
import io.github.danielreker.smartquizzes.dao.repositories.QuizRepository;
import io.github.danielreker.smartquizzes.dao.repositories.SubmissionRepository;
import io.github.danielreker.smartquizzes.mappers.UserMapper;
import io.github.danielreker.smartquizzes.web.dtos.stats.QuizOverallStatsDto;
import io.github.danielreker.smartquizzes.web.dtos.stats.QuizQuestionStatsDto;
import io.github.danielreker.smartquizzes.web.dtos.stats.QuizStatsResponse;
import io.github.danielreker.smartquizzes.web.dtos.stats.QuizUserStatsDto;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Transactional(readOnly = true)
@RequiredArgsConstructor
@Service
public class QuizStatsService {

    private static final int SCORE_SCALE = 3;

    private static final int PERCENT_SCALE = 2;

    private final QuizRepository quizRepository;

    private final SubmissionRepository submissionRepository;

    private final UserMapper userMapper;


    @PreAuthorize("hasRole('ROLE_ADMIN') or @quizSecurityService.isUserQuizOwner(authentication.principal.id, #quizId)")
    public QuizStatsResponse getQuizStats(UUID quizId) {
        final QuizEntity quiz = findQuizEntityById(quizId);

        final List<SubmissionEntity> submissions = submissionRepository
                .findByQuizIdOrderByStartedAtAsc(quizId);

        final BigDecimal maxTotalScore = quiz
                .getQuestions()
                .stream()
                .map(QuestionEntity::getMaxScore)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return QuizStatsResponse
                .builder()
                .userStats(buildUserStats(submissions, maxTotalScore))
                .questionStats(buildQuestionStats(quiz, submissions))
                .overallStats(buildOverallStats(submissions))
                .build();
    }

    private List<QuizUserStatsDto> buildUserStats(
            List<SubmissionEntity> submissions,
            BigDecimal maxTotalScore
    ) {
        final Map<UUID, List<SubmissionEntity>> submissionsByUser = submissions
                .stream()
                .collect(Collectors.groupingBy(
                        submission -> submission.getOwner().getId(),
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        final List<QuizUserStatsDto> userStats = submissionsByUser
                .entrySet()
                .stream()
                .map(entry -> buildUserStatsEntry(
                        entry.getKey(), entry.getValue(), maxTotalScore
                ))
                .sorted(Comparator
                        .comparing(
                                QuizUserStatsDto::totalScore,
                                Comparator.nullsLast(Comparator.reverseOrder())
                        )
                        .thenComparing(QuizUserStatsDto::userId))
                .toList();

        return assignPlaces(userStats);
    }

    private QuizUserStatsDto buildUserStatsEntry(
            UUID userId,
            List<SubmissionEntity> userSubmissions,
            BigDecimal maxTotalScore
    ) {
        final Optional<SubmissionEntity> bestSubmission = userSubmissions
                .stream()
                .filter(QuizStatsService::isFullyScored)
                .max(Comparator.comparing(QuizStatsService::calculateTotalScore));

        final QuizUserStatsDto.QuizUserStatsDtoBuilder builder = QuizUserStatsDto
                .builder()
                .userId(userId)
                .fullName(userMapper
                        .toDto(userSubmissions
                        .getFirst()
                        .getOwner()
                        .getFullName()))
                .attemptsCount((long) userSubmissions.size())
                .bestSubmissionId(bestSubmission.map(SubmissionEntity::getId).orElse(null))
                .totalScore(bestSubmission.map(QuizStatsService::calculateTotalScore).orElse(null))
                .totalScorePercent(bestSubmission
                        .flatMap(submission -> calculatePercent(
                                calculateTotalScore(submission), maxTotalScore
                        ))
                        .orElse(null))
                .hintsUsedCount(bestSubmission.map(submission ->
                        (long) submission.getRevealedHints().size()).orElse(null));

        bestSubmission.ifPresent(submission -> {
            final List<AnswerEntity<?>> answers = submission.getAnswers();

            builder
                    .zeroScoreAnswersPercent(calculateAnswersPercent(answers,
                            answer -> answer.getScore().compareTo(BigDecimal.ZERO) == 0))
                    .maxScoreAnswersPercent(calculateAnswersPercent(answers,
                            answer -> answer.getScore()
                                    .compareTo(answer.getQuestion().getMaxScore()) == 0));
        });

        return builder.build();
    }

    // Competition ranking: equal scores share a place, the following places are shifted.
    // Expects userStats sorted by totalScore descending (users without a score go last)
    private List<QuizUserStatsDto> assignPlaces(List<QuizUserStatsDto> userStats) {
        final List<QuizUserStatsDto> rankedUserStats = new ArrayList<>(userStats.size());

        BigDecimal previousScore = null;
        int currentPlace = 1;

        for (int i = 0; i < userStats.size(); i++) {
            final QuizUserStatsDto userStat = userStats.get(i);

            if (userStat.totalScore() == null) {
                rankedUserStats.add(userStat);
                continue;
            }

            if (previousScore != null &&
                    previousScore.compareTo(userStat.totalScore()) != 0) {
                currentPlace = i + 1;
            }

            rankedUserStats
                    .add(userStat
                    .toBuilder()
                    .place(currentPlace)
                    .build());
            previousScore = userStat.totalScore();
        }

        return rankedUserStats;
    }

    private List<QuizQuestionStatsDto> buildQuestionStats(
            QuizEntity quiz,
            List<SubmissionEntity> submissions
    ) {
        return quiz
                .getQuestions()
                .stream()
                .map(question ->
                        buildQuestionStatsEntry(question, submissions))
                .toList();
    }

    private QuizQuestionStatsDto buildQuestionStatsEntry(
            QuestionEntity question,
            List<SubmissionEntity> submissions
    ) {
        final List<BigDecimal> scoredAnswers = submissions
                .stream()
                .flatMap(submission -> submission.getAnswers().stream())
                .filter(answer -> Objects.equals(answer.getQuestion().getId(), question.getId()))
                .map(AnswerEntity::getScore)
                .filter(Objects::nonNull)
                .toList();

        final Optional<BigDecimal> averageScore = calculateAverage(scoredAnswers, SCORE_SCALE);

        final Optional<BigDecimal> medianScore = calculateMedian(scoredAnswers, SCORE_SCALE);

        final Optional<BigDecimal> averageHintsUsedCount = submissions.isEmpty() ?
                Optional.empty() :
                Optional.of(BigDecimal.valueOf(
                        submissions
                                .stream()
                                .mapToLong(submission -> countQuestionHints(submission, question))
                                .sum()
                ).divide(
                        BigDecimal.valueOf(submissions.size()),
                        PERCENT_SCALE,
                        RoundingMode.HALF_UP
                ));

        return QuizQuestionStatsDto
                .builder()
                .questionId(question.getId())
                .name(question.getName())
                .description(question.getDescription())
                .maxScore(question.getMaxScore())
                .averageScore(averageScore.orElse(null))
                .medianScore(medianScore.orElse(null))
                .averageScorePercent(averageScore
                        .flatMap(score -> calculatePercent(score, question.getMaxScore()))
                        .orElse(null))
                .medianScorePercent(medianScore
                        .flatMap(score -> calculatePercent(score, question.getMaxScore()))
                        .orElse(null))
                .averageHintsUsedCount(averageHintsUsedCount.orElse(null))
                .zeroScoreAnswersPercent(calculateScoredAnswersPercent(
                        scoredAnswers, score -> score.compareTo(BigDecimal.ZERO) == 0))
                .maxScoreAnswersPercent(calculateScoredAnswersPercent(
                        scoredAnswers, score -> score.compareTo(question.getMaxScore()) == 0))
                .build();
    }

    private QuizOverallStatsDto buildOverallStats(List<SubmissionEntity> submissions) {
        final Map<UUID, Long> submissionsCountByUser = submissions
                .stream()
                .collect(Collectors.groupingBy(
                        submission -> submission.getOwner().getId(),
                        Collectors.counting()
                ));

        final List<BigDecimal> submissionsPerUser = submissionsCountByUser
                .values()
                .stream()
                .map(BigDecimal::valueOf)
                .toList();

        return QuizOverallStatsDto
                .builder()
                .submissionsCount((long) submissions.size())
                .averageSubmissionsPerUser(calculateAverage(submissionsPerUser, PERCENT_SCALE).orElse(null))
                .medianSubmissionsPerUser(calculateMedian(submissionsPerUser, PERCENT_SCALE).orElse(null))
                .build();
    }

    private static Optional<BigDecimal> calculateAverage(
            List<BigDecimal> values,
            int scale
    ) {
        if (values.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(values
                .stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(values.size()), scale, RoundingMode.HALF_UP));
    }

    private static Optional<BigDecimal> calculateMedian(
            List<BigDecimal> values,
            int scale
    ) {
        if (values.isEmpty()) {
            return Optional.empty();
        }

        final List<BigDecimal> sorted = values
                .stream()
                .sorted()
                .toList();

        final int middle = sorted.size() / 2;

        if (sorted.size() % 2 == 1) {
            return Optional.of(sorted.get(middle));
        }

        return Optional.of(sorted
                .get(middle - 1)
                .add(sorted.get(middle))
                .divide(BigDecimal.valueOf(2), scale, RoundingMode.HALF_UP));
    }

    private static Optional<BigDecimal> calculatePercent(
            BigDecimal value,
            BigDecimal total
    ) {
        if (total.compareTo(BigDecimal.ZERO) == 0) {
            return Optional.empty();
        }

        return Optional.of(value
                .multiply(BigDecimal.valueOf(100))
                .divide(total, PERCENT_SCALE, RoundingMode.HALF_UP));
    }

    private static BigDecimal calculateAnswersPercent(
            List<AnswerEntity<?>> answers,
            Predicate<AnswerEntity<?>> predicate
    ) {
        if (answers.isEmpty()) {
            return null;
        }

        final long matchedCount = answers
                .stream()
                .filter(predicate)
                .count();

        return BigDecimal.valueOf(matchedCount)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(answers.size()), PERCENT_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal calculateScoredAnswersPercent(
            List<BigDecimal> scoredAnswers,
            Predicate<BigDecimal> predicate
    ) {
        if (scoredAnswers.isEmpty()) {
            return null;
        }

        final long matchedCount = scoredAnswers
                .stream()
                .filter(predicate)
                .count();

        return BigDecimal.valueOf(matchedCount)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(scoredAnswers.size()), PERCENT_SCALE, RoundingMode.HALF_UP);
    }

    private static long countQuestionHints(
            SubmissionEntity submission,
            QuestionEntity question
    ) {
        return submission
                .getRevealedHints()
                .stream()
                .filter(hint -> Objects.equals(hint.getQuestion().getId(), question.getId()))
                .count();
    }

    private static boolean isFullyScored(SubmissionEntity submission) {
        return submission
                .getAnswers()
                .stream()
                .allMatch(answer -> answer.getScoredAt() != null);
    }

    private static BigDecimal calculateTotalScore(SubmissionEntity submission) {
        return submission
                .getAnswers()
                .stream()
                .map(AnswerEntity::getScore)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private QuizEntity findQuizEntityById(UUID quizId) {
        return quizRepository
                .findById(quizId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "Quiz with id " + quizId + " not found"
                ));
    }

}
