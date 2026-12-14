package io.github.danielreker.smartquizzes.services;

import io.github.danielreker.smartquizzes.dao.entities.answers.AnswerEntity;
import io.github.danielreker.smartquizzes.dao.entities.questions.QuestionEntity;
import io.github.danielreker.smartquizzes.dao.entities.quiz.QuizEntity;
import io.github.danielreker.smartquizzes.dao.entities.submission.SubmissionEntity;
import io.github.danielreker.smartquizzes.dao.entities.submission.SubmissionStatus;
import io.github.danielreker.smartquizzes.dao.repositories.SubmissionRepository;
import io.github.danielreker.smartquizzes.mappers.UserMapper;
import io.github.danielreker.smartquizzes.util.StatisticsUtils;
import io.github.danielreker.smartquizzes.web.dtos.stats.QuizOverallStatsDto;
import io.github.danielreker.smartquizzes.web.dtos.stats.QuizQuestionStatsDto;
import io.github.danielreker.smartquizzes.web.dtos.stats.QuizStatsResponse;
import io.github.danielreker.smartquizzes.web.dtos.stats.QuizUserStatsDto;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Transactional(readOnly = true)
@RequiredArgsConstructor
@Service
public class QuizStatsService {

    private static final int SCORE_SCALE = 3;

    private static final int PERCENT_SCALE = 2;

    private final QuizService quizService;

    private final SubmissionRepository submissionRepository;

    private final SubmissionService submissionService;

    private final UserMapper userMapper;


    @PreAuthorize("hasRole('ROLE_ADMIN') or @quizSecurityService.isUserQuizOwner(authentication.principal.id, #quizId)")
    public QuizStatsResponse getQuizStats(UUID quizId) {
        final QuizEntity quiz = quizService.findQuizEntityById(quizId);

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
                .filter(submission -> submissionService.getStatus(submission) == SubmissionStatus.FINISHED)
                .max(Comparator.comparing(submissionService::calculateTotalScore));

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
                .totalScore(bestSubmission.map(submissionService::calculateTotalScore).orElse(null))
                .totalScorePercent(bestSubmission
                        .flatMap(submission -> StatisticsUtils.percent(
                                submissionService.calculateTotalScore(submission), maxTotalScore, PERCENT_SCALE
                        ))
                        .orElse(null))
                .hintsUsedCount(bestSubmission.map(submission ->
                        (long) submission.getRevealedHints().size()).orElse(null));

        bestSubmission.ifPresent(submission -> {
            final List<AnswerEntity<?>> answers = submission.getAnswers();

            builder
                    .zeroScoreAnswersPercent(StatisticsUtils.matchedPercent(answers,
                            answer -> answer.getScore().compareTo(BigDecimal.ZERO) == 0,
                            PERCENT_SCALE).orElse(null))
                    .maxScoreAnswersPercent(StatisticsUtils.matchedPercent(answers,
                            answer -> answer.getScore()
                                    .compareTo(answer.getQuestion().getMaxScore()) == 0,
                            PERCENT_SCALE).orElse(null));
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

        final Optional<BigDecimal> averageScore = StatisticsUtils.average(scoredAnswers, SCORE_SCALE);

        final Optional<BigDecimal> medianScore = StatisticsUtils.median(scoredAnswers, SCORE_SCALE);

        final List<BigDecimal> hintsUsedCounts = submissions
                .stream()
                .map(submission -> BigDecimal.valueOf(countQuestionHints(submission, question)))
                .toList();

        final Optional<BigDecimal> averageHintsUsedCount = StatisticsUtils.average(
                hintsUsedCounts,
                PERCENT_SCALE
        );

        return QuizQuestionStatsDto
                .builder()
                .questionId(question.getId())
                .name(question.getName())
                .description(question.getDescription())
                .maxScore(question.getMaxScore())
                .averageScore(averageScore.orElse(null))
                .medianScore(medianScore.orElse(null))
                .averageScorePercent(averageScore
                        .flatMap(score -> StatisticsUtils.percent(score, question.getMaxScore(), PERCENT_SCALE))
                        .orElse(null))
                .medianScorePercent(medianScore
                        .flatMap(score -> StatisticsUtils.percent(score, question.getMaxScore(), PERCENT_SCALE))
                        .orElse(null))
                .averageHintsUsedCount(averageHintsUsedCount.orElse(null))
                .zeroScoreAnswersPercent(StatisticsUtils.matchedPercent(
                        scoredAnswers, score -> score.compareTo(BigDecimal.ZERO) == 0, PERCENT_SCALE)
                        .orElse(null))
                .maxScoreAnswersPercent(StatisticsUtils.matchedPercent(
                        scoredAnswers, score -> score.compareTo(question.getMaxScore()) == 0, PERCENT_SCALE)
                        .orElse(null))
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
                .averageSubmissionsPerUser(StatisticsUtils.average(submissionsPerUser, PERCENT_SCALE).orElse(null))
                .medianSubmissionsPerUser(StatisticsUtils.median(submissionsPerUser, PERCENT_SCALE).orElse(null))
                .build();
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

}
