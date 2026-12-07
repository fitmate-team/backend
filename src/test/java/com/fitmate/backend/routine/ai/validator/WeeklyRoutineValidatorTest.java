package com.fitmate.backend.routine.ai.validator;

import com.fitmate.backend.exercise.domain.ExerciseBaselineType;
import com.fitmate.backend.exercise.domain.ExerciseType;
import com.fitmate.backend.exercise.domain.PrimaryMuscle;
import com.fitmate.backend.global.exception.CustomException;
import com.fitmate.backend.global.exception.ErrorCode;
import com.fitmate.backend.routine.ai.dto.common.AiEligibleExerciseDto;
import com.fitmate.backend.routine.ai.dto.common.AiUserProfileDto;
import com.fitmate.backend.routine.ai.dto.weekly.WeeklyRoutineInputDto;
import com.fitmate.backend.routine.ai.dto.weekly.WeeklyRoutineOutputDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.DayOfWeek;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 실패 픽스처는 모두 valid.json에서 한 곳만 바꾼 것이다.
 * 검증기는 어떤 검사에 걸려도 같은 오류 코드를 던지므로,
 * valid.json이 통과함을 먼저 확인해 실패 원인이 바꾼 한 곳임을 보장한다.
 */
@ExtendWith(MockitoExtension.class)
class WeeklyRoutineValidatorTest {

    // 운동 가능 시간 30분, 월·수 주 2회
    private static final int SESSION_MINUTES = 30;
    private static final List<DayOfWeek> AVAILABLE_DAYS = List.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY);

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    // 운동별 처방 형식·중량 규칙은 별도 검증기 책임이므로 이 테스트에서는 대체
    @Mock
    private ExercisePrescriptionValidator prescriptionValidator;

    @InjectMocks
    private WeeklyRoutineValidator weeklyRoutineValidator;

    @Test
    @DisplayName("기준 픽스처는 검증을 통과한다")
    void acceptsValidRoutine() throws IOException {
        WeeklyRoutineOutputDto output = readFixture("valid.json");

        assertThatCode(() -> weeklyRoutineValidator.validate(input(), output))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("후보 목록(eligibleExercises)에 없는 운동이 있으면 거부한다")
    void rejectsExerciseNotInCandidates() throws IOException {
        // valid.json에서 수요일 BENCH_PRESS만 후보에 없는 DEADLIFT로 변경
        WeeklyRoutineOutputDto output = readFixture("unknown-exercise.json");

        assertRejected(output);
    }

    @Test
    @DisplayName("같은 요일이 두 번 나오면 거부한다")
    void rejectsDuplicateDay() throws IOException {
        // valid.json에서 두 번째 운동일 WEDNESDAY만 MONDAY로 변경
        WeeklyRoutineOutputDto output = readFixture("duplicate-day.json");

        assertRejected(output);
    }

    @Test
    @DisplayName("운동일의 예상 시간이 운동 가능 시간을 초과하면 거부한다")
    void rejectsTimeExceedingSessionMinutes() throws IOException {
        // valid.json에서 월요일 estimatedMinutes만 14 → 31 (운동 가능 시간 30분)
        WeeklyRoutineOutputDto output = readFixture("time-exceeded.json");

        assertRejected(output);
    }

    private void assertRejected(WeeklyRoutineOutputDto output) {
        assertThatThrownBy(() -> weeklyRoutineValidator.validate(input(), output))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.OPENAI_INVALID_RESPONSE);

        // 운동별 처방 검사 전에 걸러졌는지 확인
        verify(prescriptionValidator, never()).validateFormat(any(), any());
    }

    // 검증기가 사용하는 값(주간 횟수, 가능 요일, 가능 시간, 후보 운동)만 채운 입력
    private WeeklyRoutineInputDto input() {
        AiUserProfileDto userProfile = new AiUserProfileDto(
                null, null, null, null, null, null, null,
                null, null, null, null,
                AVAILABLE_DAYS.size(),
                AVAILABLE_DAYS,
                SESSION_MINUTES,
                null);

        List<AiEligibleExerciseDto> eligibleExercises = List.of(
                new AiEligibleExerciseDto("SQUAT", "스쿼트", ExerciseType.STRENGTH,
                                          PrimaryMuscle.LEGS_GLUTES, null,
                                          ExerciseBaselineType.WEIGHT_REPS_SETS),
                new AiEligibleExerciseDto("BENCH_PRESS", "벤치프레스", ExerciseType.STRENGTH,
                                          PrimaryMuscle.CHEST, null,
                                          ExerciseBaselineType.WEIGHT_REPS_SETS),
                new AiEligibleExerciseDto("TREADMILL_WALK", "트레드밀 걷기", ExerciseType.CARDIO,
                                          PrimaryMuscle.CARDIO, null,
                                          ExerciseBaselineType.DURATION)
        );

        return WeeklyRoutineInputDto.of(userProfile, eligibleExercises, List.of());
    }

    private WeeklyRoutineOutputDto readFixture(String fileName) throws IOException {
        String path = "/fixtures/weekly-validator/" + fileName;
        try (InputStream inputStream = getClass().getResourceAsStream(path)) {
            assertThat(inputStream).as("픽스처 파일 " + path).isNotNull();
            return objectMapper.readValue(inputStream, WeeklyRoutineOutputDto.class);
        }
    }
}
