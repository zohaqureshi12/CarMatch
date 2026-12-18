package com.carmatch.service;

import com.carmatch.dto.request.SwipeRequest;
import com.carmatch.dto.response.SwipeResponse;
import com.carmatch.entity.Car;
import com.carmatch.entity.Session;
import com.carmatch.entity.Swipe;
import com.carmatch.entity.User;
import com.carmatch.enums.CarStatus;
import com.carmatch.enums.SessionStatus;
import com.carmatch.exception.ResourceNotFoundException;
import com.carmatch.exception.SessionAlreadyActiveException;
import com.carmatch.repository.CarRepository;
import com.carmatch.repository.SessionRepository;
import com.carmatch.repository.SwipeRepository;
import com.carmatch.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class SwipeService {

    private static final int MAX_SWIPES = 20;

    @Autowired
    private SwipeRepository swipeRepository;

    @Autowired
    private SessionRepository sessionRepository;

    @Autowired
    private CarRepository carRepository;

    @Autowired
    private UserRepository userRepository;

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext()
                .getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private SwipeResponse mapToSwipeResponse(Swipe swipe) {
        SwipeResponse response = new SwipeResponse();
        response.setId(swipe.getId());
        response.setCarId(swipe.getCar().getId());
        response.setCarBrand(swipe.getCar().getBrand());
        response.setCarModel(swipe.getCar().getModel());
        response.setDirection(swipe.getDirection());
        response.setSwipedAt(swipe.getSwipedAt());
        return response;
    }

    // Record a Swipe
    @Transactional
    public SwipeResponse recordSwipe(Long sessionId, SwipeRequest request) {

        User user = getCurrentUser();

        // Locked, so that of several fast swipes exactly one sees the final count
        Session session = sessionRepository
                .findAndLock(sessionId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Session not found with id: " + sessionId));

        // The app may repeat a swipe when the answer got lost. The first one counts.
        // Checked before the status, because that swipe may have completed the session.
        Optional<Swipe> existing = swipeRepository
                .findBySessionIdAndCarId(sessionId, request.getCarId());
        if (existing.isPresent()) {
            return mapToSwipeResponse(existing.get());
        }

        if (session.getStatus() == SessionStatus.COMPLETED) {
            throw new SessionAlreadyActiveException(
                    "This session is already completed. Start a new session.");
        }

        Car car = carRepository.findById(request.getCarId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Car not found with id: " + request.getCarId()));

        Swipe swipe = new Swipe();
        swipe.setSession(session);
        swipe.setCar(car);
        swipe.setDirection(request.getDirection());
        swipe.setSwipedAt(LocalDateTime.now());
        swipeRepository.save(swipe);

        // Recommendations show at most 20 cars, or fewer if the catalog is smaller
        long carsToSwipe = Math.min(MAX_SWIPES,
                carRepository.countByStatusAndIsDeletedFalse(CarStatus.APPROVED));
        if (swipeRepository.countBySessionId(sessionId) >= carsToSwipe) {
            session.complete();
            sessionRepository.save(session);
        }

        return mapToSwipeResponse(swipe);
    }

    // Get All Swipes for a Session
    public List<SwipeResponse> getSwipes(Long sessionId) {

        User user = getCurrentUser();

        // Verify session ownership
        sessionRepository.findByIdAndUserId(sessionId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Session not found with id: " + sessionId));

        return swipeRepository.findBySessionId(sessionId)
                .stream()
                .map(this::mapToSwipeResponse)
                .collect(Collectors.toList());
    }
}