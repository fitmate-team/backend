package com.fitmate.backend.routine.ai.dto.custom.summary;

import com.fitmate.backend.routine.domain.MainTarget;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class CustomSummaryOutputDto {

    private MainTarget mainTarget;
    private Integer estimatedMinutes;

    // 예상 시간은 LLM이 아닌 서버가 처방으로 계산해서 설정
    public void updateEstimatedMinutes(Integer estimatedMinutes) {
        this.estimatedMinutes = estimatedMinutes;
    }
}
