package com.fitmate.backend.routine.ai.dto.daily;

import com.fitmate.backend.routine.ai.dto.common.ExerciseRoutineOutputDto;
import com.fitmate.backend.routine.domain.MainTarget;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

@Getter
@NoArgsConstructor
public class DailyRoutineOutputDto {

    private MainTarget mainTarget;
    private Integer estimatedMinutes;
    private List<ReplacementDto> replacements;

    // LLM이 준 값 대신 서버가 처방으로 계산한 예상 시간 설정
    public void updateEstimatedMinutes(Integer estimatedMinutes) {
        this.estimatedMinutes = estimatedMinutes;
    }

    @Getter
    @NoArgsConstructor
    public static class ReplacementDto {

        private String originalExerciseCode;
        private ExerciseRoutineOutputDto replacementExercise;
    }
}