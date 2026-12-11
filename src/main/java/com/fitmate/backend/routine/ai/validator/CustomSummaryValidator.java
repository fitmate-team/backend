package com.fitmate.backend.routine.ai.validator;

import com.fitmate.backend.global.exception.CustomException;
import com.fitmate.backend.global.exception.ErrorCode;
import com.fitmate.backend.routine.ai.dto.custom.summary.CustomSummaryInputDto;
import com.fitmate.backend.routine.ai.dto.custom.summary.CustomSummaryOutputDto;
import org.springframework.stereotype.Component;

@Component
public class CustomSummaryValidator {

    public void validate(CustomSummaryInputDto input, CustomSummaryOutputDto output) {

        // 1. AI 입력 운동 목록 검사
        if (input == null || input.getExercises() == null ||
                input.getExercises().isEmpty() ||
                input.getExercises().stream().anyMatch(exercise -> exercise == null)) {
            throw new CustomException(ErrorCode.OPENAI_INVALID_RESPONSE);
        }

        // 2. AI 응답 필수값 검사 (예상 운동 시간은 서버가 처방으로 계산하므로 검사하지 않음)
        if (output == null || output.getMainTarget() == null) {
            throw new CustomException(ErrorCode.OPENAI_INVALID_RESPONSE);
        }
    }
}