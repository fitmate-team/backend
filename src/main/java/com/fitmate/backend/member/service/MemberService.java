package com.fitmate.backend.member.service;

import com.fitmate.backend.auth.token.RefreshTokenRepository;
import com.fitmate.backend.equipment.domain.Equipment;
import com.fitmate.backend.equipment.repository.EquipmentRepository;
import com.fitmate.backend.exercise.domain.Exercise;
import com.fitmate.backend.exercise.domain.ExerciseBaselineType;
import com.fitmate.backend.exercise.repository.ExerciseRepository;
import com.fitmate.backend.global.exception.CustomException;
import com.fitmate.backend.global.exception.ErrorCode;
import com.fitmate.backend.member.domain.*;
import com.fitmate.backend.member.domain.enums.ExerciseLocation;
import com.fitmate.backend.member.domain.enums.GoalStrategy;
import com.fitmate.backend.member.domain.enums.PrimaryGoal;
import com.fitmate.backend.member.dto.request.MemberProfileUpdateRequestDto;
import com.fitmate.backend.member.dto.request.RecentExerciseRecordRequestDto;
import com.fitmate.backend.member.dto.request.SignUpRequestDto;
import com.fitmate.backend.member.dto.response.LoginIdCheckResponseDto;
import com.fitmate.backend.member.dto.response.MemberResponseDto;
import com.fitmate.backend.member.dto.response.SignUpResponseDto;
import com.fitmate.backend.member.repository.*;
import com.fitmate.backend.routine.repository.DailyRoutineRepository;
import com.fitmate.backend.routine.repository.ExerciseRoutineAdjustmentRepository;
import com.fitmate.backend.routine.repository.ExerciseRoutineRepository;
import com.fitmate.backend.routine.repository.WeeklyRoutineRepository;
import com.fitmate.backend.workout.repository.WorkoutExerciseRecordRepository;
import com.fitmate.backend.workout.repository.WorkoutRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberService {
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenRepository refreshTokenRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final BodyCompositionRepository bodyCompositionRepository;
    private final EquipmentRepository equipmentRepository;
    private final WorkoutEnvironmentRepository workoutEnvironmentRepository;
    private final ExerciseRepository exerciseRepository;
    private final ExerciseBaselineRepository exerciseBaselineRepository;
    private final WorkoutExerciseRecordRepository workoutExerciseRecordRepository;
    private final WorkoutRecordRepository workoutRecordRepository;
    private final ExerciseRoutineRepository exerciseRoutineRepository;
    private final DailyRoutineRepository dailyRoutineRepository;
    private final WeeklyRoutineRepository weeklyRoutineRepository;
    private final ExerciseRoutineAdjustmentRepository exerciseRoutineAdjustmentRepository;


    @Transactional
    public SignUpResponseDto signUp(SignUpRequestDto requestDto) {
        if (memberRepository.existsByLoginId(requestDto.getLoginId())) {
            throw new CustomException(ErrorCode.DUPLICATE_LOGIN_ID);
        }
        Member member = requestDto.toMember(passwordEncoder.encode(requestDto.getPassword()));

        validateWorkoutEnvironment(requestDto);
        validateGoalStrategy(requestDto.getPrimaryGoal(), requestDto.getGoalStrategy());

        Member savedMember = memberRepository.save(member);


        memberProfileRepository.save(requestDto.toMemberProfile(savedMember));
        bodyCompositionRepository.save(requestDto.toBodyComposition(savedMember));

        Set<Equipment> equipmentSet = // 운동 기구 코드로 Equipment 조회
                equipmentRepository.findAllByEquipmentCodeIn(requestDto.getEquipmentCodes());
        if (requestDto.getEquipmentCodes().size() != equipmentSet.size()) {
            throw new CustomException(ErrorCode.INVALID_EQUIPMENT_CODE); // 개수 유효 검사
        }

        // 기본 운동 환경 생성
        List<WorkoutEnvironment> environments = new ArrayList<>();
        environments.add(WorkoutEnvironment.builder()
                                 .member(savedMember)
                                 .locationType(ExerciseLocation.HOME)
                                 .equipment(requestDto.getExerciseLocation() ==
                                                    ExerciseLocation.HOME ? equipmentSet : Set.of())
                                 .build());

        environments.add(WorkoutEnvironment.builder()
                                 .member(savedMember)
                                 .locationType(ExerciseLocation.OUTDOOR)
                                 .equipment(requestDto.getExerciseLocation() ==
                                                    ExerciseLocation.OUTDOOR ? equipmentSet :
                                                    Set.of())
                                 .build());

        // 헬스장 선택 시 추가 생성
        if (requestDto.getExerciseLocation() == ExerciseLocation.GYM) {
            environments.add(requestDto.toWorkoutEnvironment(savedMember, equipmentSet));
        }

        workoutEnvironmentRepository.saveAll(environments);

        Set<Exercise> excludedExerciseSet = // 제외 운동 코드로 Exercise 조회
                exerciseRepository.findAllByExerciseCodeIn(requestDto.getExcludedExerciseCodes());
        if (requestDto.getExcludedExerciseCodes().size() != excludedExerciseSet.size()) {
            throw new CustomException(ErrorCode.INVALID_EXERCISE_CODE); // 개수 유효 검사
        }
        savedMember.updateExcludedExercises(excludedExerciseSet);

        Set<String> exerciseCodes = requestDto.getRecentExerciseRecords()
                .stream()
                .map(RecentExerciseRecordRequestDto::getExerciseCode)
                .collect(Collectors.toSet()); // 최근 운동 기록 코드 수집
        if (requestDto.getRecentExerciseRecords().size() != exerciseCodes.size()) {
            throw new CustomException(ErrorCode.DUPLICATE_RECENT_EXERCISE);
        }

        Set<Exercise> exercises = exerciseRepository.findAllByExerciseCodeIn(exerciseCodes);
        if (exerciseCodes.size() != exercises.size()) {
            throw new CustomException(ErrorCode.INVALID_EXERCISE_CODE);
        }

        Map<String, Exercise> exerciseMap = exercises.stream()
                .collect(Collectors.toMap(Exercise::getExerciseCode, e -> e));

        List<ExerciseBaseline> exerciseBaselines = new ArrayList<>();
        for (RecentExerciseRecordRequestDto record : requestDto.getRecentExerciseRecords()) {
            Exercise exercise = exerciseMap.get(record.getExerciseCode());

            ExerciseBaselineType type = exercise.getBaselineRecordType();

            if (type == ExerciseBaselineType.WEIGHT_REPS_SETS &&
                    (record.getWeight() == null || record.getReps() == null ||
                            record.getSets() == null || record.getDurationSeconds() != null)) {

                throw new CustomException(ErrorCode.INVALID_EXERCISE_BASELINE);

            } else if (type == ExerciseBaselineType.REPS_SETS &&
                    (record.getWeight() != null || record.getReps() == null ||
                            record.getSets() == null || record.getDurationSeconds() != null)) {

                throw new CustomException(ErrorCode.INVALID_EXERCISE_BASELINE);

            } else if (type == ExerciseBaselineType.DURATION &&
                    (record.getWeight() != null || record.getReps() != null ||
                            record.getSets() != null || record.getDurationSeconds() == null)) {

                throw new CustomException(ErrorCode.INVALID_EXERCISE_BASELINE);
            }

            ExerciseBaseline exerciseBaseline = ExerciseBaseline.builder()
                    .member(savedMember)
                    .exercise(exercise)
                    .weight(record.getWeight())
                    .reps(record.getReps())
                    .sets(record.getSets())
                    .durationSeconds(record.getDurationSeconds())
                    .build();

            exerciseBaselines.add(exerciseBaseline);
        }

        exerciseBaselineRepository.saveAll(exerciseBaselines);

        return SignUpResponseDto.from(savedMember);
    }

    public LoginIdCheckResponseDto checkLoginId(String loginId) {
        boolean exists = memberRepository.existsByLoginId(loginId);
        return new LoginIdCheckResponseDto(!exists);
    }

    public MemberResponseDto getMember(Long memberId) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new CustomException(ErrorCode.MEMBER_NOT_FOUND));

        MemberProfile memberProfile = memberProfileRepository.findByMemberId(memberId)
                .orElseThrow(() -> new CustomException(ErrorCode.MEMBER_NOT_FOUND));

        BodyComposition bodyComposition =
                bodyCompositionRepository.findTopByMemberIdOrderByCreatedAtDesc(
                                memberId)
                        .orElseThrow(() -> new CustomException(ErrorCode.MEMBER_NOT_FOUND));

        return MemberResponseDto.from(member, memberProfile, bodyComposition);
    }

    @Transactional
    public MemberResponseDto updateMemberProfile(Long memberId,
                                                 MemberProfileUpdateRequestDto requestDto) {
        MemberProfile memberProfile = memberProfileRepository.findByMemberId(memberId)
                .orElseThrow(() -> new CustomException(ErrorCode.MEMBER_NOT_FOUND));
        Member member = memberProfile.getMember();

        validateGoalStrategy(requestDto.getPrimaryGoal(), requestDto.getGoalStrategy());

        Set<Exercise> excludedExercises =
                exerciseRepository.findAllByExerciseCodeIn(requestDto.getExcludedExerciseCodes());
        if (requestDto.getExcludedExerciseCodes().size() != excludedExercises.size()) {
            throw new CustomException(ErrorCode.INVALID_EXERCISE_CODE);
        }
        member.updateExcludedExercises(excludedExercises);


        memberProfile.updateMemberProfile(requestDto.getGender(),
                                          requestDto.getAge(),
                                          requestDto.getHeight(),
                                          requestDto.getExerciseLevel(),
                                          requestDto.getCurrentExerciseStatus(),
                                          requestDto.getPrimaryGoal(),
                                          requestDto.getGoalStrategy(),
                                          requestDto.getAvailableDays().size(),
                                          requestDto.getSessionMinutes(),
                                          requestDto.getAvailableDays(),
                                          requestDto.getAvoidBodyAreas());

        BodyComposition bodyComposition =
                bodyCompositionRepository.findTopByMemberIdOrderByCreatedAtDesc(
                                memberId)
                        .orElseThrow(() -> new CustomException(ErrorCode.MEMBER_NOT_FOUND));

        return MemberResponseDto.from(member, memberProfile, bodyComposition);

    }


    @Transactional
    public void deleteMember(Long memberId) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new CustomException(ErrorCode.MEMBER_NOT_FOUND));

        // 리프레시 토큰 삭제
        refreshTokenRepository.deleteByMemberId(memberId);

        // 운동별 수행 기록 삭제
        workoutExerciseRecordRepository
                .deleteAllByWorkoutRecord_DailyRoutine_WeeklyRoutine_Member_Id(memberId);
        workoutExerciseRecordRepository.flush();

        // 운동 수행 기록 및 루틴에 포함된 운동 삭제
        workoutRecordRepository
                .deleteAllByDailyRoutine_WeeklyRoutine_Member_Id(memberId);
        exerciseRoutineRepository
                .deleteAllByDailyRoutine_WeeklyRoutine_Member_Id(memberId);
        exerciseRoutineRepository.flush();

        // 일일 루틴 삭제
        dailyRoutineRepository.deleteAllByWeeklyRoutine_Member_Id(memberId);
        dailyRoutineRepository.flush();

        // 주간 루틴 삭제
        weeklyRoutineRepository.deleteAllByMember_Id(memberId);
        weeklyRoutineRepository.flush();

        // 운동 조정값 삭제
        exerciseRoutineAdjustmentRepository.deleteAllByMember_Id(memberId);

        // 회원 관련 데이터 삭제
        bodyCompositionRepository.deleteAllByMemberId(memberId);
        workoutEnvironmentRepository.deleteAllByMemberId(memberId);
        exerciseBaselineRepository.deleteAllByMemberId(memberId);
        memberProfileRepository.deleteByMemberId(memberId);
        memberRepository.flush();

        // 회원 삭제
        memberRepository.delete(member);
    }


    private void validateWorkoutEnvironment(SignUpRequestDto requestDto) {
        boolean hasGymName = StringUtils.hasText(requestDto.getGymName());

        if (requestDto.getExerciseLocation() == ExerciseLocation.GYM && !hasGymName) {
            throw new CustomException(ErrorCode.INVALID_WORKOUT_ENVIRONMENT);
        } else if (requestDto.getExerciseLocation() != ExerciseLocation.GYM && hasGymName) {
            throw new CustomException(ErrorCode.INVALID_WORKOUT_ENVIRONMENT);
        }
    }

    private void validateGoalStrategy(PrimaryGoal primaryGoal, GoalStrategy goalStrategy) {
        if (goalStrategy.getPrimaryGoal() != primaryGoal) {
            throw new CustomException(ErrorCode.INVALID_GOAL_STRATEGY);
        }
    }
}
