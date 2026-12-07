package com.fitmate.backend.routine.service;

import com.fitmate.backend.exercise.domain.Exercise;
import com.fitmate.backend.exercise.domain.ExerciseBaselineType;
import com.fitmate.backend.exercise.domain.ExerciseType;
import com.fitmate.backend.exercise.domain.PrimaryMuscle;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

// 저장 서비스 테스트에서 함께 쓰는 JSON 픽스처 읽기와 운동 마스터 생성
final class RoutineSaveFixtures {

    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder().build();

    private RoutineSaveFixtures() {
    }

    static <T> T read(String fileName, Class<T> type) {
        String path = "/fixtures/routine-save/" + fileName;
        try (InputStream inputStream = RoutineSaveFixtures.class.getResourceAsStream(path)) {
            if (inputStream == null) {
                throw new IllegalStateException("픽스처 파일이 없습니다: " + path);
            }
            return OBJECT_MAPPER.readValue(inputStream, type);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Exercise squat() {
        return Exercise.builder()
                .exerciseCode("SQUAT")
                .nameKo("스쿼트")
                .exerciseType(ExerciseType.STRENGTH)
                .primaryMuscle(PrimaryMuscle.LEGS_GLUTES)
                .baselineRecordType(ExerciseBaselineType.WEIGHT_REPS_SETS)
                .build();
    }

    static Exercise treadmillWalk() {
        return Exercise.builder()
                .exerciseCode("TREADMILL_WALK")
                .nameKo("트레드밀 걷기")
                .exerciseType(ExerciseType.CARDIO)
                .primaryMuscle(PrimaryMuscle.CARDIO)
                .baselineRecordType(ExerciseBaselineType.DURATION)
                .build();
    }
}
