package com.carmatch.service;

import com.carmatch.dto.request.LoginRequest;
import com.carmatch.dto.request.RefreshTokenRequest;
import com.carmatch.dto.request.RegisterRequest;
import com.carmatch.dto.response.AuthResponse;
import com.carmatch.dto.response.RefreshTokenResponse;
import com.carmatch.entity.RefreshToken;
import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import com.carmatch.exception.ConflictException;
import com.carmatch.exception.InvalidCredentialsException;
import com.carmatch.exception.ResourceNotFoundException;
import com.carmatch.exception.TokenRefreshException;
import com.carmatch.exception.UserAlreadyExistsException;
import com.carmatch.repository.UserRepository;
import com.carmatch.security.JwtUtil;
import com.carmatch.util.Emails;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.carmatch.dto.request.ResendOtpRequest;
import com.carmatch.dto.request.VerifyOtpRequest;

import java.security.SecureRandom;

@Service
public class AuthService {

    // Not java.util.Random: its next numbers can be predicted from earlier ones.
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_OTP_ATTEMPTS = 5;
    private static final String ALREADY_VERIFIED = "Email is already verified. Please log in.";
    private static final String TOO_MANY_WRONG_CODES =
            "Too many wrong codes. Please request a new one.";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private EmailService emailService;

    @Autowired
    private RefreshTokenService refreshTokenService;

    // No tokens here: the address is not verified yet. verifyOtp() returns them.
    public void register(RegisterRequest request) {

        if (userRepository.existsByEmail(Emails.normalize(request.getEmail()))) {
            throw new UserAlreadyExistsException(
                    "Email already registered: " + request.getEmail());
        }

        User user = new User();
        user.setName(request.getName());
        user.setEmail(Emails.normalize(request.getEmail()));
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setRole(Role.USER);
        user.setIsActive(true);
        user.setIsEmailVerified(false);

        String otp = generateOtp();
        user.startOtp(otp, java.time.LocalDateTime.now().plusMinutes(10));

        userRepository.save(user);

        emailService.sendOtpEmail(user.getEmail(), otp);
    }

    private String generateOtp() {
        int otp = 100000 + RANDOM.nextInt(900000);
        return String.valueOf(otp);
    }

    // noRollbackFor: a wrong code throws, but the attempt must still be saved
    @Transactional(noRollbackFor = InvalidCredentialsException.class)
    public AuthResponse verifyOtp(VerifyOtpRequest request) {
        User user = userRepository.findAndLockByEmail(Emails.normalize(request.getEmail()))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "User not found with email: " + request.getEmail()));

        // Never return tokens here: knowing an email address would be enough to log in
        if (user.getIsEmailVerified()) {
            throw new ConflictException(ALREADY_VERIFIED);
        }

        if (!user.getIsActive() || user.getIsDeleted()) {
            throw new InvalidCredentialsException(
                    "Your account has been deactivated");
        }

        if (user.getOtpAttempts() >= MAX_OTP_ATTEMPTS) {
            throw new InvalidCredentialsException(TOO_MANY_WRONG_CODES);
        }

        if (user.getOtp() == null || !user.getOtp().equals(request.getOtp())) {
            user.setOtpAttempts(user.getOtpAttempts() + 1);
            userRepository.save(user);
            throw new InvalidCredentialsException(
                    user.getOtpAttempts() >= MAX_OTP_ATTEMPTS ? TOO_MANY_WRONG_CODES : "Invalid OTP");
        }

        if (user.getOtpExpiry().isBefore(java.time.LocalDateTime.now())) {
            throw new InvalidCredentialsException(
                    "OTP has expired. Please request a new one.");
        }

        user.setIsEmailVerified(true);
        user.startOtp(null, null);
        userRepository.save(user);

        return issueTokens(user);
    }

    public String resendOtp(ResendOtpRequest request) {
        User user = userRepository.findByEmail(Emails.normalize(request.getEmail()))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "User not found with email: " + request.getEmail()));

        if (user.getIsEmailVerified()) {
            throw new ConflictException(ALREADY_VERIFIED);
        }

        String otp = generateOtp();
        user.startOtp(otp, java.time.LocalDateTime.now().plusMinutes(10));
        userRepository.save(user);

        emailService.sendOtpEmail(user.getEmail(), otp);

        // The email goes out in the background, so this cannot promise that it arrived.
        return "A new code is on its way. If it doesn't arrive in a minute, request another.";
    }

    public AuthResponse login(LoginRequest request) {

        User user = userRepository.findByEmail(Emails.normalize(request.getEmail()))
                .orElseThrow(() -> new InvalidCredentialsException(
                        "Invalid email or password"));

        // Password first: without it, nobody learns anything about the account's status
        if (user.getIsDeleted() || !passwordEncoder.matches(
                request.getPassword(), user.getPassword())) {
            throw new InvalidCredentialsException(
                    "Invalid email or password");
        }

        if (!user.getIsActive()) {
            throw new InvalidCredentialsException(
                    "Your account has been deactivated");
        }

        if (!user.canLogIn()) {
            throw new InvalidCredentialsException(
                    "Please verify your email before logging in. Check your inbox for the OTP.");
        }

        return issueTokens(user);
    }

    private AuthResponse issueTokens(User user) {
        AuthResponse response = new AuthResponse(
                jwtUtil.generateToken(user),
                user.getId(),
                user.getRole().name(),
                user.getName()
        );
        // The refresh token lets the client renew access after the JWT expires.
        response.setRefreshToken(refreshTokenService.createRefreshToken(user).getToken());
        return response;
    }

    // Exchanges a valid, unexpired refresh token for a new access token.
    // The old refresh token is destroyed and replaced (rotation) —
    // see RefreshTokenService.rotateToken() for why.
    public RefreshTokenResponse refreshToken(RefreshTokenRequest request) {
        RefreshToken oldToken = refreshTokenService.findByToken(request.getRefreshToken());
        refreshTokenService.verifyExpiration(oldToken);

        User user = oldToken.getUser();
        if (!user.canLogIn()) {
            throw new TokenRefreshException(
                    "This account can no longer log in.");
        }

        RefreshToken newRefreshToken = refreshTokenService.rotateToken(oldToken);
        return new RefreshTokenResponse(jwtUtil.generateToken(user), newRefreshToken.getToken());
    }

    // Logs out just this one device/session by deleting its refresh token.
    public void logout(RefreshTokenRequest request) {
        refreshTokenService.revokeToken(request.getRefreshToken());
    }
}