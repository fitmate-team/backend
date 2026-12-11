package com.fitmate.backend.routine.service;

import com.fitmate.backend.exercise.repository.ExerciseRepository;
import com.fitmate.backend.global.exception.CustomException;
import com.fitmate.backend.global.exception.ErrorCode;
import com.fitmate.backend.member.domain.Member;
import com.fitmate.backend.member.domain.WorkoutEnvironment;
import com.fitmate.backend.member.repository.MemberRepository;
import com.fitmate.backend.member.repository.WorkoutEnvironmentRepository;
import com.fitmate.backend.routine.domain.DailyRoutine;
import com.fitmate.backend.routine.dto.request.WeeklyRoutineSaveRequestDto;
import com.fitmate.backend.routine.repository.DailyRoutineRepository;
import com.fitmate.backend.routine.repository.ExerciseRoutineAdjustmentRepository;
import com.fitmate.backend.routine.repository.ExerciseRoutineRepository;
import com.fitmate.backend.routine.repository.WeeklyRoutineRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class WeeklyRoutineServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long ENVIRONMENT_ID = 1L;

    @Mock private MemberRepository memberRepository;
    @Mock private WorkoutEnvironmentRepository workoutEnvironmentRepository;
    @Mock private ExerciseRepository exerciseRepository;
    @Mock private WeeklyRoutineRepository weeklyRoutineRepository;
    @Mock private DailyRoutineRepository dailyRoutineRepository;
    @Mock private ExerciseRoutineRepository exerciseRoutineRepository;
    @Mock private ExerciseRoutineAdjustmentRepository adjustmentRepository;
    @Spy private RoutineDurationCalculator routineDurationCalculator;

    @InjectMocks
    private WeeklyRoutineService weeklyRoutineService;

    @BeforeEach
    void setUp() {
        given(memberRepository.findById(MEMBER_ID)).willReturn(Optional.of(mock(Member.class)));
        given(workoutEnvironmentRepository.findByIdAndMemberId(ENVIRONMENT_ID, MEMBER_ID))
                .willReturn(Optional.of(mock(WorkoutEnvironment.class)));
        given(weeklyRoutineRepository.existsByMember_IdAndWeekStartDate(eq(MEMBER_ID), any()))
                .willReturn(false);
    }

    @Test
    @DisplayName("클라이언트가 작은 예상 시간을 보내도 처방으로 계산한 시간이 운동 가능 시간을 넘으면 저장하지 않는다")
    void rejectsWhenCalculatedTimeExceedsEvenIfClientSendsSmallValue() {
        // 요청 estimatedMinutes = 10분
        // 계산값 = 10×20×3 + 9×150 + 준비 1×60 + 워밍업 300 = 2310초 → 39분 > 30분
        WeeklyRoutineSaveRequestDto request =
                RoutineSaveFixtures.read("weekly-exceeds.json", WeeklyRoutineSaveRequestDto.class);

        assertThatThrownBy(() -> weeklyRoutineService.saveRoutine(MEMBER_ID, request))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ROUTINE_DURATION_EXCEEDED);

        verify(weeklyRoutineRepository, never()).save(any());
        verify(dailyRoutineRepository, never()).save(any());
    }

    @Test
    @DisplayName("저장되는 일일 루틴의 예상 시간은 요청 값이 아니라 처방으로 계산한 값이다")
    void savesCalculatedEstimatedMinutesInsteadOfRequestValue() {
        // 요청 estimatedMinutes = 25분
        // 계산값 = 스쿼트 210 + 트레드밀 900 + 준비 2×60 + 워밍업 300 = 1530초 → 올림해서 26분
        WeeklyRoutineSaveRequestDto request =
                RoutineSaveFixtures.read("weekly-within-limit.json", WeeklyRoutineSaveRequestDto.class);
        given(exerciseRepository.findByExerciseCode("SQUAT"))
                .willReturn(Optional.of(RoutineSaveFixtures.squat()));
        given(exerciseRepository.findByExerciseCode("TREADMILL_WALK"))
                .willReturn(Optional.of(RoutineSaveFixtures.treadmillWalk()));

        weeklyRoutineService.saveRoutine(MEMBER_ID, request);

        ArgumentCaptor<DailyRoutine> savedDailyRoutine = ArgumentCaptor.forClass(DailyRoutine.class);
        verify(dailyRoutineRepository).save(savedDailyRoutine.capture());
        assertThat(savedDailyRoutine.getValue().getEstimatedDurationMinutes()).isEqualTo(26);
    }
}
