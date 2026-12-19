package com.carmatch.service;

import com.carmatch.dto.request.ChangePasswordRequest;
import com.carmatch.dto.request.UpdateProfileRequest;
import com.carmatch.dto.response.UserProfileResponse;
import com.carmatch.entity.User;
import com.carmatch.exception.BadRequestException;
import com.carmatch.exception.ResourceNotFoundException;
import com.carmatch.exception.UserAlreadyExistsException;
import com.carmatch.repository.UserRepository;
import com.carmatch.util.Emails;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private RefreshTokenService refreshTokenService;

    private User getCurrentUser() {
        String email = SecurityContextHolder.getContext()
                .getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "User not found"));
    }

    private UserProfileResponse mapToResponse(User user) {
        UserProfileResponse response = new UserProfileResponse();
        response.setId(user.getId());
        response.setName(user.getName());
        response.setEmail(user.getEmail());
        response.setRole(user.getRole().name());
        response.setIsActive(user.getIsActive());
        response.setIsEmailVerified(Boolean.TRUE.equals(user.getIsEmailVerified())); // the column allows null
        response.setCreatedAt(user.getCreatedAt());
        return response;
    }

    public UserProfileResponse getProfile() {
        return mapToResponse(getCurrentUser());
    }

    public UserProfileResponse updateProfile(UpdateProfileRequest request) {
        User user = getCurrentUser();

        String email = Emails.normalize(request.getEmail());

        if (!user.getEmail().equals(email) &&
                userRepository.existsByEmail(email)) {
            throw new UserAlreadyExistsException(
                    "Email already in use: " + request.getEmail());
        }

        user.setName(request.getName());
        user.setEmail(email);
        userRepository.save(user);

        return mapToResponse(user);
    }

    @Transactional
    public void changePassword(ChangePasswordRequest request) {
        User user = getCurrentUser();

        if (!passwordEncoder.matches(
                request.getCurrentPassword(), user.getPassword())) {
            throw new BadRequestException(
                    "Current password is incorrect");
        }

        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new BadRequestException(
                    "New password and confirm password do not match");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);
        refreshTokenService.revokeAll(user);
    }
}