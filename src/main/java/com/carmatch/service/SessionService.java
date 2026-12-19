package com.carmatch.service;

import com.carmatch.dto.request.SubmitResponsesRequest;
import com.carmatch.dto.response.SessionResponse;
import com.carmatch.entity.Session;
import com.carmatch.entity.User;
import com.carmatch.entity.UserResponse;
import com.carmatch.enums.SessionStatus;
import com.carmatch.exception.InvalidAnswerException;
import com.carmatch.exception.ResourceNotFoundException;
import com.carmatch.exception.SessionAlreadyActiveException;
import com.carmatch.repository.SessionRepository;
import com.carmatch.repository.UserRepository;
import com.carmatch.repository.UserResponseRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class SessionService {

    // The frontend recognises this text and continues the existing session
    private static final String ALREADY_ACTIVE =
            "You already have an active session. Complete it before starting a new one.";

    @Autowired
    private SessionRepository sessionRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserResponseRepository userResponseRepository;

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext()
                .getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private SessionResponse mapToSessionResponse(Session session) {
        SessionResponse response = new SessionResponse();
        response.setId(session.getId());
        response.setStatus(session.getStatus());
        response.setStartedAt(session.getStartedAt());
        response.setCompletedAt(session.getCompletedAt());


        List<UserResponse> responses =
                userResponseRepository.findBySessionId(session.getId());
        response.setResponseCount(responses.size());

        response.setSwipeCount(
                session.getSwipes() != null ? session.getSwipes().size() : 0);
        return response;
    }


    public List<Map<String, Object>> getQuestions() {
        List<Map<String, Object>> questions = new ArrayList<>();

        questions.add(createQuestion("budget", "What is your total budget?",
                List.of("UNDER_500K", "500K_TO_1M", "1M_TO_2M", "ABOVE_2M")));

        questions.add(createQuestion("fuel_type", "Which fuel type do you prefer?",
                List.of("PETROL", "DIESEL", "ELECTRIC", "HYBRID", "NO_PREFERENCE")));

        questions.add(createQuestion("car_type", "What type of car are you looking for?",
                List.of("SEDAN", "SUV", "HATCHBACK", "COUPE", "TRUCK", "VAN", "NO_PREFERENCE")));

        questions.add(createQuestion("seating", "How many seats do you need?",
                List.of("2", "4", "5", "7_OR_MORE")));

        questions.add(createQuestion("usage", "How will you mainly use this car?",
                List.of("CITY", "HIGHWAY", "MIXED")));

        questions.add(createQuestion("transmission", "Transmission preference?",
                List.of("MANUAL", "AUTOMATIC", "NO_PREFERENCE")));

        return questions;
    }

    private Map<String, Object> createQuestion(
            String key, String text, List<String> options) {
        Map<String, Object> question = new LinkedHashMap<>();
        question.put("questionKey", key);
        question.put("questionText", text);
        question.put("options", options);
        return question;
    }


    public SessionResponse startSession() {
        User user = getCurrentUser();

        if (sessionRepository.existsByUserIdAndStatus(user.getId(), SessionStatus.ACTIVE)) {
            throw new SessionAlreadyActiveException(ALREADY_ACTIVE);
        }

        Session session = new Session();
        session.setUser(user);
        session.setStatus(SessionStatus.ACTIVE);
        session.setStartedAt(LocalDateTime.now());
        try {
            sessionRepository.saveAndFlush(session);
        } catch (DataIntegrityViolationException e) {
            // Another request started one after the check above (uk_sessions_one_active_per_user)
            throw new SessionAlreadyActiveException(ALREADY_ACTIVE);
        }

        return mapToSessionResponse(session);
    }


    public SessionResponse submitResponses(
            Long sessionId, SubmitResponsesRequest request) {

        User user = getCurrentUser();

        //
        Session session = sessionRepository.findByIdAndUserId(sessionId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Session not found with id: " + sessionId));


        if (session.getStatus() != SessionStatus.ACTIVE) {
            throw new SessionAlreadyActiveException(
                    "This session is already completed");
        }


        if (request.getResponses().size() != 6) {
            throw new SessionAlreadyActiveException(
                    "You must answer exactly 6 questions. Received: "
                            + request.getResponses().size());
        }


        List<String> requiredKeys = List.of(
                "budget", "fuel_type", "car_type", "seating", "usage", "transmission");

        List<String> submittedKeys = request.getResponses()
                .stream()
                .map(qa -> qa.getQuestionKey())
                .collect(Collectors.toList());

        for (String key : requiredKeys) {
            if (!submittedKeys.contains(key)) {
                throw new SessionAlreadyActiveException(
                        "Missing answer for question: " + key);
            }
        }

        validateAnswerValues(request.getResponses());

        // Delete existing responses if resubmitting
        userResponseRepository.deleteAll(
                userResponseRepository.findBySessionId(sessionId));


        for (SubmitResponsesRequest.QuestionAnswer qa : request.getResponses()) {
            UserResponse response = new UserResponse();
            response.setSession(session);
            response.setQuestionKey(qa.getQuestionKey());
            response.setAnswerValue(qa.getAnswerValue());
            userResponseRepository.save(response);
        }


        Session updatedSession = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Session not found with id: " + sessionId));
        return mapToSessionResponse(updatedSession);
    }

    // Only values offered by getQuestions() are accepted. An unknown value would
    // otherwise be saved and silently score nothing in the recommendations.
    private void validateAnswerValues(List<SubmitResponsesRequest.QuestionAnswer> answers) {
        Map<String, List<?>> allowed = new LinkedHashMap<>();
        for (Map<String, Object> question : getQuestions()) {
            allowed.put((String) question.get("questionKey"), (List<?>) question.get("options"));
        }

        for (SubmitResponsesRequest.QuestionAnswer answer : answers) {
            List<?> options = allowed.get(answer.getQuestionKey());
            String value = answer.getAnswerValue();
            if (value == null || !options.contains(value)) {
                throw new InvalidAnswerException(
                        "Invalid answer for '" + answer.getQuestionKey() + "': " + value
                                + ". Allowed values: " + options);
            }
        }
    }

    // Finish early. Calling it again returns the same completed session.
    @Transactional
    public SessionResponse completeSession(Long sessionId) {
        Session session = sessionRepository.findAndLock(sessionId, getCurrentUser().getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Session not found with id: " + sessionId));
        session.complete();
        return mapToSessionResponse(session);
    }

    public SessionResponse getSession(Long sessionId) {
        User user = getCurrentUser();

        Session session = sessionRepository.findByIdAndUserId(sessionId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Session not found with id: " + sessionId));

        return mapToSessionResponse(session);
    }
}