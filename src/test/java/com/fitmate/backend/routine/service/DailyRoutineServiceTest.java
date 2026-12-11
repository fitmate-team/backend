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
import com.fitmate.backend.routine.domain.ExerciseRoutine;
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

    @Mock
    private DailyRoutineRepository dailyRoutineRepository;
    @Mock
    private ExerciseRoutineRepository exerciseRoutineRepository;
    @Mock
    private WorkoutEnvironmentRepository workoutEnvironmentRepository;
    @Mock
    private WorkoutRecordRepository workoutRecordRepository;
    @Mock
    private ExerciseRepository exerciseRepository;
    @Mock
    private ExerciseBaselineRepository exerciseBaselineRepository;
    @Mock
    private HardFilterService hardFilterService;
    @Mock
    private ExercisePrescriptionValidator prescriptionValidator;
    @Spy
    private RoutineDurationCalculator routineDurationCalculator;

    @InjectMocks
    private DailyRoutineService dailyRoutineService;

    @Test
    @DisplayName("당일 루틴 저장 시 클라이언트가 작은 예상 시간을 보내도 처방 계산값이 초과하면 저장하지 않는다")
    void rejectsWhenCalculatedTimeExceedsEvenIfClientSendsSmallValue() {
        // 요청 estimatedMinutes = 5분
        // 계산값 = 8×15×3 + 7×150 + 준비 1×60 + 워밍업 300 = 1770초 → 올림해서 30분 > 20분
        DailyRoutineSaveRequestDto request = RoutineSaveFixtures.read("daily-exceeds.json",
                                                                      DailyRoutineSaveRequestDto.class);
        DailyRoutine todayRoutine = mock(DailyRoutine.class);
        given(dailyRoutineRepository.findByWeeklyRoutine_Member_IdAndRoutineDate(eq(MEMBER_ID),
                                                                             any())).willReturn(
            Optional.of(todayRoutine));
        given(workoutEnvironmentRepository.findByIdAndMemberId(ENVIRONMENT_ID,
                                                               MEMBER_ID)).willReturn(Optional.of(
                mock(WorkoutEnvironment.class)));
        given(hardFilterService.getEligibleExercises(eq(MEMBER_ID),
                                                     eq(ENVIRONMENT_ID),
                                                     any())).willReturn(List.of(RoutineSaveFixtures.squat()));

        assertThatThrownBy(() -> dailyRoutineService.saveRoutine(MEMBER_ID, request)).isInstanceOf(
                        CustomException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ROUTINE_DURATION_EXCEEDED);

        // 기존 운동 삭제나 루틴 갱신 전에 거부
        verify(exerciseRoutineRepository, never()).deleteAll(any());
        verify(todayRoutine, never()).updateRoutine(any(), any(), anyInt());
    }

    @Test
    @DisplayName("계산된 시간이 한도와 정확히 같으면 저장된다")
    void saveWhenCalculatedTimeEqualsLimit() {
        // [요청] JSON 읽기. 스쿼트 4세트 x 10회, 휴식 240초 -> 계산값 1200초 = 정확히 20분
        DailyRoutineSaveRequestDto request = RoutineSaveFixtures.read("daily-at-limit.json",
                                                                      DailyRoutineSaveRequestDto.class);
        // [준비 1] 오늘 루틴 가짜 객체 (서비스가 마지막에 updateRoutine을 부를 대상)
        DailyRoutine todayRoutine = mock(DailyRoutine.class);
        // [준비 2] 서비스의 "오늘 루틴 조회"가 위 가짜를 돌려주게 함 (없으면 TODAY_ROUTINE_NOT_FOUND)
        given(dailyRoutineRepository.findByWeeklyRoutine_Member_IdAndRoutineDate(eq(MEMBER_ID),
                                                                                 any())).willReturn(Optional.of(todayRoutine));
        // [준비 3] 서비스의 "운동 환경 조회"가 성공하게 함 (없으면 WORKOUT_ENVIRONMENT_NOT_FOUND)
        given(workoutEnvironmentRepository.findByIdAndMemberId(ENVIRONMENT_ID,
                                                               MEMBER_ID)).willReturn(Optional.of(mock(WorkoutEnvironment.class)));
        // [준비 4] "추천 가능한 운동 목록"에 스쿼트 1개를 넣음 (요청의 스쿼트가 이 목록에 있어야 검사 통과)
        given(hardFilterService.getEligibleExercises(eq(MEMBER_ID),
                                                     eq(ENVIRONMENT_ID),
                                                     any())).willReturn(List.of(RoutineSaveFixtures.squat()));
        // [준비 5] DB에 원래 있던 운동 1개를 나타낼 가짜 ExerciseRoutine. getExercise()를 부르면 스쿼트를 돌려줌
        ExerciseRoutine exerciseRoutine = mock(ExerciseRoutine.class);
        given(exerciseRoutine.getExercise()).willReturn(RoutineSaveFixtures.squat());
        // [준비 6] 저장 단계에서 운동 코드 "SQUAT"로 Exercise를 찾아오는 부분을 가짜로 처리
        given(exerciseRepository.findByExerciseCode("SQUAT")).willReturn(Optional.of(RoutineSaveFixtures.squat()));
        // [준비 7] 서비스의 "기존 운동 목록 조회"가 준비 5의 가짜 1개짜리 리스트를 돌려줌 (요청의 replacements도 1개라서 크기가 같음)
        given(exerciseRoutineRepository.findByDailyRoutine_IdOrderByExerciseOrderAsc(any())).willReturn(List.of(exerciseRoutine));

        // [실행] 예외를 기대하지 않고 그냥 호출 (예외가 나면 테스트가 알아서 실패)
        dailyRoutineService.saveRoutine(MEMBER_ID, request);

        // [확인] 저장이 실제로 일어났는지 검증. save가 1번 호출됐는지 확인 (인자는 서비스 안에서 새로 만들어져서 any()로 받음)
        verify(exerciseRoutineRepository).save(any());
        verify(todayRoutine).updateRoutine(any(), any(), eq(20));
    }

    @Test
    @DisplayName("계산된 시간이 한도보다 1분 크면 거절된다")
    void rejectsWhenCalculatedTimeExceedsLimitByOneMinute() {
        DailyRoutineSaveRequestDto request = RoutineSaveFixtures.read(
                "daily-over-limit-by-one" + ".json", DailyRoutineSaveRequestDto.class);
        DailyRoutine todayRoutine = mock(DailyRoutine.class);
        given(dailyRoutineRepository.findByWeeklyRoutine_Member_IdAndRoutineDate(eq(MEMBER_ID),
                                                                                 any())).willReturn(
                Optional.of(todayRoutine));
        given(workoutEnvironmentRepository.findByIdAndMemberId(ENVIRONMENT_ID,
                                                               MEMBER_ID)).willReturn(Optional.of(
                mock(WorkoutEnvironment.class)));
        given(hardFilterService.getEligibleExercises(eq(MEMBER_ID),
                                                     eq(ENVIRONMENT_ID),
                                                     any())).willReturn(List.of(RoutineSaveFixtures.squat()));

        assertThatThrownBy(() -> dailyRoutineService.saveRoutine(MEMBER_ID, request)).isInstanceOf(
                        CustomException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ROUTINE_DURATION_EXCEEDED);

        // 기존 운동 삭제나 루틴 갱신 전에 거부
        verify(exerciseRoutineRepository, never()).deleteAll(any());
        verify(todayRoutine, never()).updateRoutine(any(), any(), anyInt());

    }
}
