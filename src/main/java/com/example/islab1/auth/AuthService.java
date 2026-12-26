package com.example.islab1.auth;

import com.example.islab1.auth.dto.UserDto;
import com.example.islab1.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {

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

    /**
     * Загружает включённого пользователя по id из JWT; иначе {@code null}.
     */
    public AppUser loadById(Long id) {
        if (id == null) {
            return null;
        }
        return userRepository.findById(id).filter(AppUser::isEnabled).orElse(null);
    }

    /**
     * Пользователь текущего запроса из SecurityContext (его кладёт JwtAuthenticationFilter).
     */
    public AppUser currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AppUser user)) {
            return null;
        }
        return user;
    }

    public AppUser requireCurrentUser() {
        AppUser user = currentUser();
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
