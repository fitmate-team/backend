package com.fitmate.backend.routine.service;

import com.fitmate.backend.routine.ai.dto.common.ExerciseRoutineOutputDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RoutineDurationCalculatorTest {

    private final RoutineDurationCalculator calculator = new RoutineDurationCalculator();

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

        // 210 + 90 = 300초 = 5분
        assertThat(calculator.totalSeconds(exercises)).isEqualTo(300L);
        assertThat(calculator.estimateMinutes(exercises)).isEqualTo(5);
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
}
