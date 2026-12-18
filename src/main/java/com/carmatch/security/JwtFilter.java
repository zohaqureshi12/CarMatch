package com.carmatch.security;

import com.carmatch.entity.User;
import com.carmatch.repository.UserRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class JwtFilter extends OncePerRequestFilter {

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        final String token = authHeader.substring(7);

        try {
            // Loaded on every request, so deactivating a user takes effect immediately
            User user = userRepository.findById(jwtUtil.extractUserId(token))
                    .filter(User::canLogIn)
                    .orElse(null);

            if (user != null &&
                    SecurityContextHolder.getContext().getAuthentication() == null) {  // avoids redoing this if somehow already set earlier in the chain

                UserDetails userDetails = CustomUserDetailsService.toUserDetails(user);
                UsernamePasswordAuthenticationToken authToken =
                        new UsernamePasswordAuthenticationToken(
                                userDetails,
                                null,
                                userDetails.getAuthorities()
                        );
                authToken.setDetails(
                        new WebAuthenticationDetailsSource()
                                .buildDetails(request)
                );
                SecurityContextHolder.getContext()
                        .setAuthentication(authToken);
            }
        } catch (JwtException | IllegalArgumentException e) {
            // Not a valid token: carry on without a login, the endpoint then answers 401
            SecurityContextHolder.clearContext();
        } catch (DataAccessException | TransactionException e) {
            // Not a 401: the user is still logged in, the database is just not reachable
            logger.error("Could not load the user for a token", e);
            JsonErrors.write(response, 503, "The service is temporarily unavailable. Please try again.");
            return;
        }

        filterChain.doFilter(request, response);
    }
}