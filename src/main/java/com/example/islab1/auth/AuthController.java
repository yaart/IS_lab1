package com.example.islab1.auth;

import com.example.islab1.auth.dto.LoginRequest;
import com.example.islab1.auth.dto.UserDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public UserDto login(@RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        AppUser user = authService.authenticate(request.getUsername(), request.getPassword());
        HttpSession existing = httpRequest.getSession(false);
        if (existing != null) {
            httpRequest.changeSessionId();
        }
        HttpSession session = httpRequest.getSession(true);
        session.setAttribute(AuthService.SESSION_USER_ID, user.getId());
        return authService.toDto(user);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public UserDto me(HttpSession session) {
        return authService.toDto(authService.requireCurrentUser(session));
    }
}
