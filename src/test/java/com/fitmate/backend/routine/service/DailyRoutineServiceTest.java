package com.fitmate.backend.routine.service;

import com.fitmate.backend.exercise.repository.ExerciseRepository;
import com.fitmate.backend.global.exception.CustomException;
import com.fitmate.backend.global.exception.ErrorCode;
import com.fitmate.backend.member.domain.WorkoutEnvironment;
import com.fitmate.backend.member.repository.ExerciseBaselineRepository;
import com.fitmate.backend.member.repository.WorkoutEnvironmentRepository;
import com.fitmate.backend.routine.ai.service.HardFilterService;
import com.fitmate.backend.routine.ai.validator.ExercisePrescriptionValidator;
import com.fitmate.backend.routine.domain.DailyRoutine;
import com.fitmate.backend.routine.dto.request.DailyRoutineSaveRequestDto;
import com.fitmate.backend.routine.repository.DailyRoutineRepository;
import com.fitmate.backend.routine.repository.ExerciseRoutineRepository;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class DailyRoutineServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long ENVIRONMENT_ID = 1L;

    @Mock private DailyRoutineRepository dailyRoutineRepository;
    @Mock private ExerciseRoutineRepository exerciseRoutineRepository;
    @Mock private WorkoutEnvironmentRepository workoutEnvironmentRepository;
    @Mock private WorkoutRecordRepository workoutRecordRepository;
    @Mock private ExerciseRepository exerciseRepository;
    @Mock private ExerciseBaselineRepository exerciseBaselineRepository;
    @Mock private HardFilterService hardFilterService;
    @Mock private ExercisePrescriptionValidator prescriptionValidator;
    @Spy private RoutineDurationCalculator routineDurationCalculator;

    @InjectMocks
    private DailyRoutineService dailyRoutineService;

    @Test
    @DisplayName("당일 루틴 저장 시 클라이언트가 작은 예상 시간을 보내도 처방 계산값이 초과하면 저장하지 않는다")
    void rejectsWhenCalculatedTimeExceedsEvenIfClientSendsSmallValue() {
        // 요청 estimatedMinutes = 5분
        // 계산값 = 8×15×3 + 7×150 + 준비 1×60 + 워밍업 300 = 1770초 → 올림해서 30분 > 20분
        DailyRoutineSaveRequestDto request =
                RoutineSaveFixtures.read("daily-exceeds.json", DailyRoutineSaveRequestDto.class);
        DailyRoutine todayRoutine = mock(DailyRoutine.class);
        given(dailyRoutineRepository.findByWeeklyRoutine_Member_IdAndRoutineDate(eq(MEMBER_ID), any()))
                .willReturn(Optional.of(todayRoutine));
        given(workoutEnvironmentRepository.findByIdAndMemberId(ENVIRONMENT_ID, MEMBER_ID))
                .willReturn(Optional.of(mock(WorkoutEnvironment.class)));
        given(hardFilterService.getEligibleExercises(eq(MEMBER_ID), eq(ENVIRONMENT_ID), any()))
                .willReturn(List.of(RoutineSaveFixtures.squat()));

        assertThatThrownBy(() -> dailyRoutineService.saveRoutine(MEMBER_ID, request))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ROUTINE_DURATION_EXCEEDED);

        // 기존 운동 삭제나 루틴 갱신 전에 거부
        verify(exerciseRoutineRepository, never()).deleteAll(any());
        verify(todayRoutine, never()).updateRoutine(any(), any(), anyInt());
    }
}
