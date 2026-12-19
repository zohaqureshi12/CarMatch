package com.carmatch.controller;

import com.carmatch.dto.request.LoginRequest;
import com.carmatch.dto.request.RegisterRequest;
import com.carmatch.dto.response.ApiResponse;
import com.carmatch.dto.response.AuthResponse;
import com.carmatch.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.carmatch.dto.request.ResendOtpRequest;
import com.carmatch.dto.request.VerifyOtpRequest;
import com.carmatch.dto.request.RefreshTokenRequest;
import com.carmatch.dto.response.RefreshTokenResponse;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Authentication", description = "Register and Login endpoints")
public class AuthController {

    @Autowired
    private AuthService authService;

    @PostMapping("/register")
    @Operation(summary = "Register a new user")
    public ResponseEntity<ApiResponse<Object>> register(
            @Valid @RequestBody RegisterRequest request) {

        authService.register(request);
        return ResponseEntity.ok(
                ApiResponse.success("User registered successfully", null));
    }

    @PostMapping("/login")
    @Operation(summary = "Login with email and password")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request) {

        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(
                ApiResponse.success("Login successful", response));
    }
    @PostMapping("/verify-otp")
    @Operation(summary = "Verify email using OTP sent during registration")
    public ResponseEntity<ApiResponse<AuthResponse>> verifyOtp(
            @Valid @RequestBody VerifyOtpRequest request) {

        AuthResponse response = authService.verifyOtp(request);
        return ResponseEntity.ok(
                ApiResponse.success("Email verified successfully", response));
    }

    @PostMapping("/resend-otp")
    @Operation(summary = "Resend OTP if the previous one expired")
    public ResponseEntity<ApiResponse<String>> resendOtp(
            @Valid @RequestBody ResendOtpRequest request) {

        String message = authService.resendOtp(request);
        return ResponseEntity.ok(
                ApiResponse.success(message, null));
    }
    @PostMapping("/refresh")
    @Operation(summary = "Exchange a refresh token for a new access token")
    public ResponseEntity<ApiResponse<RefreshTokenResponse>> refreshToken(
            @Valid @RequestBody RefreshTokenRequest request) {

        RefreshTokenResponse response = authService.refreshToken(request);
        return ResponseEntity.ok(
                ApiResponse.success("Token refreshed successfully", response));
    }

    @PostMapping("/logout")
    @Operation(summary = "Log out and revoke this device's refresh token")
    public ResponseEntity<ApiResponse<String>> logout(
            @Valid @RequestBody RefreshTokenRequest request) {

        authService.logout(request);
        return ResponseEntity.ok(
                ApiResponse.success("Logged out successfully", null));
    }
}