package com.keepsense.identity.service;

import com.keepsense.shared.error.ApiException;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** Политика паролей (раздел 3.7): минимум 10 символов, проверка по списку распространённых, не равен e-mail. */
@Component
public class PasswordPolicy {

    public static final int MIN_LENGTH = 10;

    private static final List<String> COMMON_PASSWORDS = List.of(
            "1234567890", "12345678901", "qwerty12345", "password123", "password1234", "qwertyuiop",
            "1q2w3e4r5t", "qazwsxedcrfvtgb", "admin123456", "welcome1234", "letmein1234", "iloveyou123",
            "123456789a", "aaaaaaaaaa", "1111111111", "qwerty1234", "password1", "p@ssw0rd123");

    public void validate(String password, String email) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw ApiException.validation("password", "Пароль должен быть не короче " + MIN_LENGTH + " символов");
        }
        if (password.length() > 200) {
            throw ApiException.validation("password", "Пароль слишком длинный");
        }
        String normalized = password.toLowerCase(Locale.ROOT);
        if (COMMON_PASSWORDS.contains(normalized)) {
            throw ApiException.validation("password", "Такой пароль слишком распространён — выберите другой");
        }
        if (email != null && normalized.equals(email.toLowerCase(Locale.ROOT))) {
            throw ApiException.validation("password", "Пароль не должен совпадать с адресом почты");
        }
    }
}
