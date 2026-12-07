package com.fitmate.backend.routine.domain;

// 예상 운동 시간 계산에 필요한 처방값 (저장 요청 DTO의 운동 처방이 구현)
public interface RoutinePrescription {

    Integer getSets();

    Integer getReps();

    Integer getDurationSeconds();

    Integer getRestSeconds();
}
