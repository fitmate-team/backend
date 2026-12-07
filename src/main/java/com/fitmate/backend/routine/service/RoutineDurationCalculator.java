package com.fitmate.backend.routine.service;

import com.fitmate.backend.routine.ai.dto.common.ExerciseRoutineOutputDto;
import com.fitmate.backend.routine.ai.dto.custom.summary.AiCustomSummaryExerciseDto;
import com.fitmate.backend.routine.ai.dto.daily.DailyRoutineOutputDto;
import com.fitmate.backend.routine.ai.dto.weekly.WeeklyRoutineOutputDto;
import com.fitmate.backend.routine.domain.RoutinePrescription;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

// 운동 처방으로부터 예상 수행 시간을 계산 (LLM·클라이언트가 보낸 예상 시간을 신뢰하지 않음)
@Component
public class RoutineDurationCalculator {

    // 반복 운동 1회당 예상 소요 시간
    private static final int SECONDS_PER_REP = 3;

    // 반복 운동과 시간 기반 운동의 예상 수행 시간(초)
    public long estimateSeconds(Integer sets,
                                Integer reps,
                                Integer durationSeconds,
                                Integer restSeconds) {
        // DURATION은 운동 전체 수행 시간
        if (durationSeconds != null) {
            return durationSeconds;
        }

        long exerciseSeconds = (long) sets * reps * SECONDS_PER_REP;

        long restTime = (long) (sets - 1) * restSeconds;

        return exerciseSeconds + restTime;
    }

    public long estimateSeconds(ExerciseRoutineOutputDto exercise) {
        return estimateSeconds(exercise.getSets(),
                               exercise.getReps(),
                               exercise.getDurationSeconds(),
                               exercise.getRestSeconds());
    }

    // 하루 운동 목록의 예상 수행 시간 합계(초)
    public long totalSeconds(List<ExerciseRoutineOutputDto> exercises) {
        return exercises.stream()
                .mapToLong(this::estimateSeconds)
                .sum();
    }

    // 초를 분으로 변환 (올림, 최소 1분)
    public int toMinutes(long seconds) {
        long minutes = (seconds + 59) / 60;
        return (int) Math.max(1L, minutes);
    }

    // 하루 운동 목록의 예상 수행 시간(분)
    public int estimateMinutes(List<ExerciseRoutineOutputDto> exercises) {
        return toMinutes(totalSeconds(exercises));
    }

    // 검증 전 LLM 응답용: 처방이 비어 있어 계산할 수 없으면 null (이후 validator가 거부)
    public Integer estimateMinutesOrNull(List<ExerciseRoutineOutputDto> exercises) {
        if (exercises == null || exercises.isEmpty() ||
                !exercises.stream().allMatch(this::isComputable)) {
            return null;
        }
        return estimateMinutes(exercises);
    }

    // 주간 LLM 응답의 운동일별 estimatedMinutes를 처방 기반 계산값으로 덮어쓰기
    public void overwriteEstimatedMinutes(WeeklyRoutineOutputDto output) {
        if (output == null || output.getWeeklyPlan() == null) {
            return;
        }
        output.getWeeklyPlan()
                .stream()
                .filter(Objects::nonNull)
                .forEach(day -> day.updateEstimatedMinutes(estimateMinutesOrNull(day.getExercises())));
    }

    // 당일 교체 LLM 응답의 estimatedMinutes를 교체 운동 처방 기반 계산값으로 덮어쓰기
    public void overwriteEstimatedMinutes(DailyRoutineOutputDto output) {
        if (output == null) {
            return;
        }
        if (output.getReplacements() == null || output.getReplacements().contains(null)) {
            output.updateEstimatedMinutes(null);
            return;
        }
        List<ExerciseRoutineOutputDto> exercises = output.getReplacements()
                .stream()
                .map(DailyRoutineOutputDto.ReplacementDto::getReplacementExercise)
                .toList();
        output.updateEstimatedMinutes(estimateMinutesOrNull(exercises));
    }

    // 서버가 검증을 마친 직접 만들기 처방 목록의 예상 수행 시간(분)
    public int estimateCustomMinutes(List<AiCustomSummaryExerciseDto> exercises) {
        long seconds = exercises.stream()
                .mapToLong(exercise -> estimateSeconds(exercise.getSets(),
                                                       exercise.getReps(),
                                                       exercise.getDurationSeconds(),
                                                       exercise.getRestSeconds()))
                .sum();
        return toMinutes(seconds);
    }

    // 저장 요청 처방 목록의 예상 수행 시간(분). 처방이 비어 있어 계산할 수 없으면 null
    public Integer estimatePrescriptionMinutesOrNull(List<? extends RoutinePrescription> prescriptions) {
        if (prescriptions == null || prescriptions.isEmpty() ||
                !prescriptions.stream().allMatch(this::isComputable)) {
            return null;
        }
        long seconds = prescriptions.stream()
                .mapToLong(prescription -> estimateSeconds(prescription.getSets(),
                                                           prescription.getReps(),
                                                           prescription.getDurationSeconds(),
                                                           prescription.getRestSeconds()))
                .sum();
        return toMinutes(seconds);
    }

    private boolean isComputable(RoutinePrescription prescription) {
        if (prescription == null) {
            return false;
        }
        if (prescription.getDurationSeconds() != null) {
            return true;
        }
        return prescription.getSets() != null && prescription.getReps() != null &&
                prescription.getRestSeconds() != null;
    }

    // DURATION 운동은 durationSeconds, 반복 운동은 세트·횟수·휴식이 모두 있어야 계산 가능
    private boolean isComputable(ExerciseRoutineOutputDto exercise) {
        if (exercise == null) {
            return false;
        }
        if (exercise.getDurationSeconds() != null) {
            return true;
        }
        return exercise.getSets() != null && exercise.getReps() != null &&
                exercise.getRestSeconds() != null;
    }
}
