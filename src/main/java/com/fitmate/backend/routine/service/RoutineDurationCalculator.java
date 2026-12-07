package com.fitmate.backend.routine.service;

import com.fitmate.backend.routine.ai.dto.common.ExerciseRoutineOutputDto;
import org.springframework.stereotype.Component;

import java.util.List;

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
}
