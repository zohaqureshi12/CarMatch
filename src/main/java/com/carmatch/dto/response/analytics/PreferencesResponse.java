package com.carmatch.dto.response.analytics;

import com.carmatch.enums.AnalyticsPeriod;

import java.time.Instant;
import java.util.List;

/** Every question and every possible answer, in the order of the questionnaire. */
public record PreferencesResponse(Instant generatedAt, AnalyticsPeriod period, List<Question> questions) {

    public record Question(String key, String text, long answered, List<Answer> answers) {}

    public record Answer(String value, long count, double percent) {}
}
