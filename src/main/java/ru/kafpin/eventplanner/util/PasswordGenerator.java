package ru.kafpin.eventplanner.util;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Утилита для быстрой генерации BCrypt-хешей паролей.
 * Используется разработчиком для подготовки SQL-миграций и тестовых данных.
 */
public class PasswordGenerator {

    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();

    public static void main(String[] args) {
        generateHash("admin123");
        generateHash("user123");
    }

    private static void generateHash(String rawPassword) {
        String encoded = ENCODER.encode(rawPassword);
        System.out.printf("Пароль: %-10s -> Хеш: %s%n", rawPassword, encoded);
    }
}