package com.example.islab1.config;

import com.example.islab1.auth.AppUser;
import com.example.islab1.auth.AppUserRepository;
import com.example.islab1.auth.Role;
import com.example.islab1.imports.ImportOperationRepository;
import com.example.islab1.imports.ImportStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class StartupDataInitializer implements ApplicationRunner {

    private final AppUserRepository userRepository;
    private final ImportOperationRepository importOperationRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.auth.admin-password:admin123}")
    private String adminPassword;

    @Value("${app.auth.user-password:user123}")
    private String userPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedUser("admin", adminPassword, Role.ADMIN);
        seedUser("admin2", adminPassword, Role.ADMIN);
        seedUser("user1", userPassword, Role.USER);
        seedUser("user2", userPassword, Role.USER);

        int stale = importOperationRepository.markInProgressAsFailed(
                ImportStatus.IN_PROGRESS,
                ImportStatus.FAILED,
                LocalDateTime.now(),
                "Импорт прерван: приложение было перезапущено");
        if (stale > 0) {
            log.warn("Marked {} stale IN_PROGRESS import operations as FAILED", stale);
        }
    }

    private void seedUser(String username, String password, Role role) {
        if (userRepository.existsByUsername(username)) {
            return;
        }
        AppUser user = AppUser.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(password))
                .role(role)
                .enabled(true)
                .createdAt(LocalDateTime.now())
                .build();
        userRepository.save(user);
        log.info("Seeded user '{}' with role {}", username, role);
    }
}
