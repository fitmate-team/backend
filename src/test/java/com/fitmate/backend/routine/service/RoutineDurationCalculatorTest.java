package com.fitmate.backend.routine.service;

import com.fitmate.backend.exercise.domain.ExerciseBaselineType;
import com.fitmate.backend.exercise.domain.ExerciseType;
import com.fitmate.backend.exercise.domain.PrimaryMuscle;
import com.fitmate.backend.routine.ai.dto.common.ExerciseRoutineOutputDto;
import com.fitmate.backend.routine.ai.dto.custom.summary.AiCustomSummaryExerciseDto;
import com.fitmate.backend.routine.ai.dto.daily.DailyRoutineOutputDto;
import com.fitmate.backend.routine.ai.dto.weekly.WeeklyRoutineOutputDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RoutineDurationCalculatorTest {

    private final RoutineDurationCalculator calculator = new RoutineDurationCalculator();

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    @DisplayName("반복 운동은 세트×횟수×3초 + (세트−1)×휴식으로 계산한다")
    void estimatesRepetitionExercise() {
        // 3 × 10 × 3 + 2 × 60 = 90 + 120
        assertThat(calculator.estimateSeconds(3, 10, null, 60)).isEqualTo(210L);
    }

    @Test
    @DisplayName("1세트 반복 운동에는 휴식 시간이 포함되지 않는다")
    void excludesRestForSingleSet() {
        assertThat(calculator.estimateSeconds(1, 10, null, 60)).isEqualTo(30L);
    }

    @Test
    @DisplayName("시간 기반(DURATION) 운동은 durationSeconds를 그대로 사용한다")
    void usesDurationSecondsForDurationExercise() {
        assertThat(calculator.estimateSeconds(3, null, 90, 30)).isEqualTo(90L);
    }

    @Test
    @DisplayName("하루 운동 목록의 합계를 초와 분으로 계산한다")
    void sumsExercisesOfDay() {
        List<ExerciseRoutineOutputDto> exercises = List.of(
                new ExerciseRoutineOutputDto("SQUAT", "스쿼트", 3, 10, null, 40, 60),
                new ExerciseRoutineOutputDto("PLANK", "플랭크", 3, null, 90, null, 30)
        );

        // 처방 210 + 90 = 300초, 준비 2×60 = 120초, 워밍업 300초 → 720초 = 12분
        assertThat(calculator.totalSeconds(exercises)).isEqualTo(720L);
        assertThat(calculator.estimateMinutes(exercises)).isEqualTo(12);
    }

    @Test
    @DisplayName("준비 시간 60초는 운동마다, 워밍업 5분은 하루에 한 번 더한다")
    void addsPreparationPerExerciseAndWarmUpOncePerDay() {
        ExerciseRoutineOutputDto squat =
                new ExerciseRoutineOutputDto("SQUAT", "스쿼트", 3, 10, null, 40, 60);
        ExerciseRoutineOutputDto lunge =
                new ExerciseRoutineOutputDto("LUNGE", "런지", 3, 10, null, 20, 60);

        // 운동 1개: 처방 210 + 준비 60 + 워밍업 300 = 570초
        // 운동 2개: 처방 420 + 준비 120 + 워밍업 300 = 840초
        assertThat(calculator.totalSeconds(List.of(squat))).isEqualTo(570L);
        assertThat(calculator.totalSeconds(List.of(squat, lunge))).isEqualTo(840L);
        // 운동을 하나 늘리면 처방 210초 + 준비 60초만 늘고 워밍업은 다시 더하지 않음
        assertThat(calculator.totalSeconds(List.of(squat, lunge))
                           - calculator.totalSeconds(List.of(squat))).isEqualTo(270L);
    }

    @Test
    @DisplayName("유산소만 하는 날에도 준비 시간과 워밍업 6분이 더해진다")
    void addsPreparationAndWarmUpToCardioOnlyDay() {
        ExerciseRoutineOutputDto treadmill =
                new ExerciseRoutineOutputDto("TREADMILL_WALK", "트레드밀 걷기", 1, null, 1200, null, 0);

        // 1200 + 60 + 300 = 1560초 = 26분 (트레드밀 20분 + 6분)
        assertThat(calculator.estimateMinutes(List.of(treadmill))).isEqualTo(26);
    }

    @Test
    @DisplayName("운동이 없으면 준비 시간과 워밍업을 더하지 않는다")
    void addsNothingWhenNoExercise() {
        assertThat(calculator.totalSeconds(List.of())).isZero();
    }

    @ParameterizedTest(name = "{0}초 → {1}분")
    @CsvSource({
            "0, 1",
            "1, 1",
            "59, 1",
            "60, 1",
            "61, 2",
            "1710, 29",
            "1800, 30"
    })
    @DisplayName("분 단위는 올림하고 최소 1분이다")
    void roundsUpToMinutesWithMinimumOne(long seconds, int expectedMinutes) {
        assertThat(calculator.toMinutes(seconds)).isEqualTo(expectedMinutes);
    }

    @Test
    @DisplayName("처방이 비어 있어 계산할 수 없으면 null을 반환한다")
    void returnsNullWhenPrescriptionIsIncomplete() {
        ExerciseRoutineOutputDto missingReps =
                new ExerciseRoutineOutputDto("SQUAT", "스쿼트", 3, null, null, 40, 60);

        assertThat(calculator.estimateMinutesOrNull(null)).isNull();
        assertThat(calculator.estimateMinutesOrNull(List.of())).isNull();
        assertThat(calculator.estimateMinutesOrNull(Arrays.asList((ExerciseRoutineOutputDto) null))).isNull();
        assertThat(calculator.estimateMinutesOrNull(List.of(missingReps))).isNull();
    }

    @Test
    @DisplayName("주간 LLM 응답의 estimatedMinutes를 처방 기반 계산값으로 덮어쓴다")
    void overwritesWeeklyEstimatedMinutes() {
        // LLM은 3분이라고 했지만 처방 210 + 300 + 준비 2×60 + 워밍업 300 = 930초 → 올림해서 16분
        // 처방이 비어 있는 날은 null이 되어 이후 validator가 거부한다
        WeeklyRoutineOutputDto output = objectMapper.readValue("""
                {
                  "weeklyPlan": [
                    {
                      "day": "MONDAY",
                      "estimatedMinutes": 3,
                      "exercises": [
                        {"exerciseCode": "SQUAT", "sets": 3, "reps": 10, "restSeconds": 60},
                        {"exerciseCode": "TREADMILL_WALK", "sets": 1, "durationSeconds": 300, "restSeconds": 0}
                      ]
                    },
                    {
                      "day": "WEDNESDAY",
                      "estimatedMinutes": 20,
                      "exercises": [
                        {"exerciseCode": "SQUAT", "sets": 3, "restSeconds": 60}
                      ]
                    }
                  ]
                }
                """, WeeklyRoutineOutputDto.class);

        calculator.overwriteEstimatedMinutes(output);

        assertThat(output.getWeeklyPlan().get(0).getEstimatedMinutes()).isEqualTo(16);
        assertThat(output.getWeeklyPlan().get(1).getEstimatedMinutes()).isNull();
    }

    @Test
    @DisplayName("당일 교체 LLM 응답의 estimatedMinutes를 교체 운동 처방 기반 계산값으로 덮어쓴다")
    void overwritesDailyEstimatedMinutes() {
        // LLM은 1분이라고 했지만 교체 운동 처방 210 + 90 + 준비 2×60 + 워밍업 300 = 720초 → 12분
        DailyRoutineOutputDto output = objectMapper.readValue("""
                {
                  "mainTarget": "LEGS_GLUTES",
                  "estimatedMinutes": 1,
                  "replacements": [
                    {
                      "originalExerciseCode": "LEG_PRESS",
                      "replacementExercise": {"exerciseCode": "SQUAT", "sets": 3, "reps": 10, "restSeconds": 60}
                    },
                    {
                      "originalExerciseCode": "PLANK",
                      "replacementExercise": {"exerciseCode": "PLANK", "sets": 3, "durationSeconds": 90, "restSeconds": 30}
                    }
                  ]
                }
                """, DailyRoutineOutputDto.class);

        calculator.overwriteEstimatedMinutes(output);

        assertThat(output.getEstimatedMinutes()).isEqualTo(12);
    }

    @Test
    @DisplayName("당일 교체 응답에 교체 운동이 없으면 estimatedMinutes를 null로 둔다")
    void clearsDailyEstimatedMinutesWhenReplacementsMissing() {
        DailyRoutineOutputDto output = objectMapper.readValue("""
                {"mainTarget": "LEGS_GLUTES", "estimatedMinutes": 10}
                """, DailyRoutineOutputDto.class);

        calculator.overwriteEstimatedMinutes(output);

        assertThat(output.getEstimatedMinutes()).isNull();
    }

    @Test
    @DisplayName("직접 만들기 처방 목록의 예상 시간을 계산한다")
    void estimatesCustomSummaryMinutes() {
        List<AiCustomSummaryExerciseDto> exercises = List.of(
                new AiCustomSummaryExerciseDto("스쿼트", ExerciseType.STRENGTH,
                                               PrimaryMuscle.LEGS_GLUTES,
                                               ExerciseBaselineType.WEIGHT_REPS_SETS,
                                               "SQUAT", 40, 10, 3, null, 60),
                new AiCustomSummaryExerciseDto("트레드밀 걷기", ExerciseType.CARDIO,
                                               PrimaryMuscle.CARDIO,
                                               ExerciseBaselineType.DURATION,
                                               "TREADMILL_WALK", null, null, 1, 600, 0)
        );

        // 처방 210 + 600 + 준비 2×60 + 워밍업 300 = 1230초 → 올림해서 21분
        assertThat(calculator.estimateCustomMinutes(exercises)).isEqualTo(21);
    }
}
