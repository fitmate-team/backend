package com.fitmate.backend.routine.ai.service;

import com.fitmate.backend.exercise.domain.Exercise;
import com.fitmate.backend.routine.ai.dto.common.ExerciseRoutineOutputDto;
import com.fitmate.backend.routine.ai.dto.weekly.WeeklyRoutineDayOutputDto;
import com.fitmate.backend.routine.ai.dto.weekly.WeeklyRoutineOutputDto;
import com.fitmate.backend.routine.domain.ExerciseRoutineAdjustment;
import com.fitmate.backend.routine.repository.ExerciseRoutineAdjustmentRepository;
import com.fitmate.backend.routine.service.RoutineDurationCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.DayOfWeek;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class WeeklyAdjustmentApplyServiceTest {

    private static final Long MEMBER_ID = 1L;

    // 하루 운동 가능 시간 30분 = 1800초
    // 하루 시간 = 처방 합 + 운동 개수 × 준비 60초 + 워밍업 300초 (트레드밀은 시간을 맞추는 채움 운동)
    private static final int SESSION_MINUTES = 30;

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Mock
    private ExerciseRoutineAdjustmentRepository adjustmentRepository;

    @Spy private RoutineDurationCalculator routineDurationCalculator;

    @InjectMocks
    private WeeklyAdjustmentApplyService weeklyAdjustmentApplyService;

    @Test
    @DisplayName("조정 후 예상 시간이 운동 가능 시간을 초과하면 원래 처방을 유지한다")
    void keepsOriginalPrescriptionWhenAdjustedTimeExceedsLimit() throws IOException {
        // given: 월요일 28분(스쿼트 210 + 트레드밀 1050 + 준비 2×60 + 워밍업 300 = 1680초)
        //        + 스쿼트 조정 증가분 210초 = 1890초 > 1800초
        WeeklyRoutineOutputDto output = readFixture("single-day-exceeds.json");
        given(adjustmentRepository.findAllByMember_Id(MEMBER_ID))
                .willReturn(List.of(squatAdjustment()));

        // when
        weeklyAdjustmentApplyService.applyPendingAdjustments(MEMBER_ID, output, SESSION_MINUTES);

        // then
        WeeklyRoutineDayOutputDto monday = day(output, DayOfWeek.MONDAY);
        assertOriginalSquat(exercise(monday, "SQUAT"));
        assertThat(monday.getEstimatedMinutes()).isEqualTo(28);
    }

    @Test
    @DisplayName("같은 운동이 여러 날에 있을 때 하루라도 시간을 초과하면 모든 날에 조정을 적용하지 않는다")
    void skipsAdjustmentOnAllDaysWhenAnyDayExceedsLimit() throws IOException {
        // given: 월요일 1200초(210 + 570 + 2×60 + 300) + 210 = 1410초로 여유
        //        수요일 1680초(210 + 1050 + 2×60 + 300) + 210 = 1890초로 초과
        WeeklyRoutineOutputDto output = readFixture("multi-day-one-exceeds.json");
        given(adjustmentRepository.findAllByMember_Id(MEMBER_ID))
                .willReturn(List.of(squatAdjustment()));

        // when
        weeklyAdjustmentApplyService.applyPendingAdjustments(MEMBER_ID, output, SESSION_MINUTES);

        // then: 초과하지 않는 월요일도 원래 처방 유지
        WeeklyRoutineDayOutputDto monday = day(output, DayOfWeek.MONDAY);
        WeeklyRoutineDayOutputDto wednesday = day(output, DayOfWeek.WEDNESDAY);

        assertOriginalSquat(exercise(monday, "SQUAT"));
        assertOriginalSquat(exercise(wednesday, "SQUAT"));
        assertThat(monday.getEstimatedMinutes()).isEqualTo(20);
        assertThat(wednesday.getEstimatedMinutes()).isEqualTo(28);
    }

    @Test
    @DisplayName("조정 적용에 성공하면 처방을 바꾸고 appliedAdjustmentId를 설정한다")
    void setsAppliedAdjustmentIdWhenAdjustmentIsApplied() throws IOException {
        // given
        WeeklyRoutineOutputDto output = readFixture("applicable.json");
        given(adjustmentRepository.findAllByMember_Id(MEMBER_ID))
                .willReturn(List.of(squatAdjustment(), plankAdjustment()));

        // when
        weeklyAdjustmentApplyService.applyPendingAdjustments(MEMBER_ID, output, SESSION_MINUTES);

        // then
        WeeklyRoutineDayOutputDto monday = day(output, DayOfWeek.MONDAY);
        WeeklyRoutineDayOutputDto wednesday = day(output, DayOfWeek.WEDNESDAY);

        for (ExerciseRoutineOutputDto squat : List.of(exercise(monday, "SQUAT"),
                                                      exercise(wednesday, "SQUAT"))) {
            assertThat(squat.getAppliedAdjustmentId()).isEqualTo(10L);
            assertThat(squat.getSets()).isEqualTo(5);
            assertThat(squat.getReps()).isEqualTo(12);
            assertThat(squat.getWeightKg()).isEqualTo(60);
            // 휴식 시간은 조정 대상이 아님
            assertThat(squat.getRestSeconds()).isEqualTo(60);
        }

        ExerciseRoutineOutputDto plank = exercise(monday, "PLANK");
        assertThat(plank.getAppliedAdjustmentId()).isEqualTo(11L);
        assertThat(plank.getDurationSeconds()).isEqualTo(90);

        // 월요일: 1200초(스쿼트 210 + 플랭크 60 + 트레드밀 450 + 준비 3×60 + 워밍업 300)
        //        + 210(스쿼트) + 30(플랭크) = 1440초 = 24분
        // 수요일: 1500초(스쿼트 210 + 트레드밀 870 + 준비 2×60 + 워밍업 300)
        //        + 210(스쿼트) = 1710초 → 올림해서 29분
        assertThat(monday.getEstimatedMinutes()).isEqualTo(24);
        assertThat(wednesday.getEstimatedMinutes()).isEqualTo(29);
    }

    // 스쿼트 3세트 × 10회(휴식 60초) = 210초 → 5세트 × 12회 = 420초 (210초 증가)
    private ExerciseRoutineAdjustment squatAdjustment() {
        return adjustment(10L, "SQUAT", 60, 12, 5, null);
    }

    // 플랭크 60초 → 90초 (30초 증가)
    private ExerciseRoutineAdjustment plankAdjustment() {
        return adjustment(11L, "PLANK", null, null, 3, 90);
    }

    private ExerciseRoutineAdjustment adjustment(Long id,
                                                 String exerciseCode,
                                                 Integer weight,
                                                 Integer reps,
                                                 Integer setCount,
                                                 Integer durationSeconds) {
        Exercise exercise = Exercise.builder()
                .exerciseCode(exerciseCode)
                .build();

        ExerciseRoutineAdjustment adjustment = ExerciseRoutineAdjustment.builder()
                .exercise(exercise)
                .weight(weight)
                .reps(reps)
                .setCount(setCount)
                .durationSeconds(durationSeconds)
                .build();

        // id는 DB가 채우는 값이라 테스트에서 직접 설정
        ReflectionTestUtils.setField(adjustment, "id", id);
        return adjustment;
    }

    private void assertOriginalSquat(ExerciseRoutineOutputDto squat) {
        assertThat(squat.getAppliedAdjustmentId()).isNull();
        assertThat(squat.getSets()).isEqualTo(3);
        assertThat(squat.getReps()).isEqualTo(10);
        assertThat(squat.getWeightKg()).isEqualTo(40);
    }

    private WeeklyRoutineOutputDto readFixture(String fileName) throws IOException {
        String path = "/fixtures/weekly-adjustment/" + fileName;
        try (InputStream inputStream = getClass().getResourceAsStream(path)) {
            assertThat(inputStream).as("픽스처 파일 " + path).isNotNull();
            return objectMapper.readValue(inputStream, WeeklyRoutineOutputDto.class);
        }
    }

    private WeeklyRoutineDayOutputDto day(WeeklyRoutineOutputDto output, DayOfWeek dayOfWeek) {
        return output.getWeeklyPlan()
                .stream()
                .filter(day -> day.getDay() == dayOfWeek)
                .findFirst()
                .orElseThrow();
    }

    private ExerciseRoutineOutputDto exercise(WeeklyRoutineDayOutputDto day, String exerciseCode) {
        return day.getExercises()
                .stream()
                .filter(exercise -> exercise.getExerciseCode().equals(exerciseCode))
                .findFirst()
                .orElseThrow();
    }
}
