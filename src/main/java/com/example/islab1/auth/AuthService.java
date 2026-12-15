package com.example.islab1.auth;

import com.example.islab1.auth.dto.UserDto;
import com.example.islab1.exception.UnauthorizedException;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {

    public static final String SESSION_USER_ID = "ISLAB_USER_ID";

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AppUser authenticate(String username, String password) {
        if (username == null || password == null) {
            throw new UnauthorizedException("Неверное имя пользователя или пароль");
        }
        String normalizedUsername = username.trim();
        AppUser user = userRepository.findByUsername(normalizedUsername).orElse(null);
        if (user == null || !user.isEnabled()
                || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new UnauthorizedException("Неверное имя пользователя или пароль");
        }
        return user;
    }

    public AppUser findSessionUser(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object attr = session.getAttribute(SESSION_USER_ID);
        if (attr == null) {
            return null;
        }
        Long userId;
        if (attr instanceof Number number) {
            userId = number.longValue();
        } else {
            try {
                userId = Long.valueOf(attr.toString());
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        AppUser user = userRepository.findById(userId).orElse(null);
        if (user == null || !user.isEnabled()) {
            return null;
        }
        return user;
    }

    public AppUser requireCurrentUser(HttpSession session) {
        AppUser user = findSessionUser(session);
        if (user == null) {
            throw new UnauthorizedException("Требуется аутентификация");
        }
        return user;
    }

    public boolean isAdmin(AppUser user) {
        return user != null && user.getRole() == Role.ADMIN;
    }

    public UserDto toDto(AppUser user) {
        return UserDto.from(user);
    }
}
