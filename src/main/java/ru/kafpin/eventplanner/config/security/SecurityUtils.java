package ru.kafpin.eventplanner.config.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.UserRepository;
import org.springframework.http.HttpStatus;

@Component
public class SecurityUtils {

    private static UserRepository staticUserRepository;

    public SecurityUtils(UserRepository userRepository) {
        SecurityUtils.staticUserRepository = userRepository;
    }

    public static User getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AppException("Пользователь не авторизован", HttpStatus.UNAUTHORIZED);
        }
        Object principal = authentication.getPrincipal();
        String email;
        if (principal instanceof UserDetails) {
            email = ((UserDetails) principal).getUsername();
        } else {
            email = principal.toString();
        }
        return staticUserRepository.findByEmail(email)
                .orElseThrow(() -> new AppException("Авторизованный пользователь не найден в БД", HttpStatus.UNAUTHORIZED));
    }
}
