package com.fitmate.backend.routine.service;

import com.fitmate.backend.exercise.repository.ExerciseRepository;
import com.fitmate.backend.global.exception.CustomException;
import com.fitmate.backend.global.exception.ErrorCode;
import com.fitmate.backend.member.domain.WorkoutEnvironment;
import com.fitmate.backend.member.repository.WorkoutEnvironmentRepository;
import com.fitmate.backend.routine.ai.service.HardFilterService;
import com.fitmate.backend.routine.domain.WeeklyRoutine;
import com.fitmate.backend.routine.dto.request.WeeklyRoutineSaveRequestDto;
import com.fitmate.backend.routine.repository.DailyRoutineRepository;
import com.fitmate.backend.routine.repository.ExerciseRoutineAdjustmentRepository;
import com.fitmate.backend.routine.repository.ExerciseRoutineRepository;
import com.fitmate.backend.routine.repository.WeeklyRoutineRepository;
import com.fitmate.backend.workout.repository.WorkoutExerciseRecordRepository;
import com.fitmate.backend.workout.repository.WorkoutRecordRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class WeeklyRoutineRegenerationServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long ENVIRONMENT_ID = 1L;

    @Mock private WeeklyRoutineRepository weeklyRoutineRepository;
    @Mock private DailyRoutineRepository dailyRoutineRepository;
    @Mock private WorkoutRecordRepository workoutRecordRepository;
    @Mock private ExerciseRoutineRepository exerciseRoutineRepository;
    @Mock private ExerciseRepository exerciseRepository;
    @Mock private WorkoutEnvironmentRepository workoutEnvironmentRepository;
    @Mock private ExerciseRoutineAdjustmentRepository adjustmentRepository;
    @Mock private WorkoutExerciseRecordRepository workoutExerciseRecordRepository;
    @Mock private HardFilterService hardFilterService;
    @Spy private RoutineDurationCalculator routineDurationCalculator;

    @InjectMocks
    private WeeklyRoutineRegenerationService weeklyRoutineRegenerationService;

    @Test
    @DisplayName("AI 자동 재생성 저장 시 클라이언트가 작은 예상 시간을 보내도 처방 계산값이 초과하면 저장하지 않는다")
    void rejectsAutoRegenerationWhenCalculatedTimeExceeds() {
        // 요청 estimatedMinutes = 10분, 계산값 = 2310초 → 39분 > 30분 (일요일은 항상 변경 가능한 요일)
        WeeklyRoutineSaveRequestDto request =
                RoutineSaveFixtures.read("weekly-exceeds.json", WeeklyRoutineSaveRequestDto.class);
        given(weeklyRoutineRepository.findByMember_IdAndWeekStartDate(eq(MEMBER_ID), any()))
                .willReturn(Optional.of(mock(WeeklyRoutine.class)));
        given(workoutEnvironmentRepository.findWithEquipmentByIdAndMemberId(ENVIRONMENT_ID, MEMBER_ID))
                .willReturn(Optional.of(mock(WorkoutEnvironment.class)));
        given(hardFilterService.getEligibleExercises(eq(MEMBER_ID), any(), any()))
                .willReturn(List.of(RoutineSaveFixtures.squat()));

        assertThatThrownBy(() -> weeklyRoutineRegenerationService.saveAiRegeneratedRoutine(MEMBER_ID,
                                                                                          request))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ROUTINE_DURATION_EXCEEDED);

        // 기존 루틴을 지우거나 새 루틴을 저장하기 전에 거부
        verify(exerciseRoutineRepository, never()).deleteAllByDailyRoutineId(anyLong());
        verify(dailyRoutineRepository, never()).deleteAll(any());
        verify(dailyRoutineRepository, never()).save(any());
    }
}
