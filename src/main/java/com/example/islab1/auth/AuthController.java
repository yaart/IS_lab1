package com.example.islab1.auth;

import com.example.islab1.auth.dto.LoginRequest;
import com.example.islab1.auth.dto.LoginResponse;
import com.example.islab1.auth.dto.UserDto;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final JwtService jwtService;

    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest request) {
        AppUser user = authService.authenticate(request.getUsername(), request.getPassword());
        String token = jwtService.issue(user);
        return new LoginResponse(token, jwtService.getExpirationSeconds(), authService.toDto(user));
    }

    /**
     * JWT stateless: сервер не хранит сессий, поэтому клиент просто выбрасывает токен.
     */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public UserDto me() {
        return authService.toDto(authService.requireCurrentUser());
    }
}
