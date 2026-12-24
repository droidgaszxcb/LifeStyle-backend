package com.team.lifestyle.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.regex.Pattern;

import com.team.lifestyle.dto.ErrorResponseDto.FieldErrorDto;

// 회원 정보 입력 규칙 (회원가입 F-MEM-02와 내 정보 수정 F-MYP-02가 같이 쓴다)
// 프론트 profileRules.js와 같은 규칙: 닉네임 2~12자, 이메일 형식, 휴대전화(01로 시작), 생년월일(미래 X)
final class MemberRules {

    static final int NICKNAME_MIN = 2;
    static final int NICKNAME_MAX = 12;
    private static final int NAME_MAX = 50;
    private static final int EMAIL_MAX = 254;
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    private static final LocalDate BIRTH_MIN = LocalDate.of(1900, 1, 1);

    private MemberRules() {
    }

    // 검사를 통과한 값 (앞뒤 공백 제거, 전화번호는 010-1234-5678 모양)
    record Profile(String email, String name, String nickname, String phone, LocalDate birthDate) {
    }

    // 틀린 칸은 errors에 모으고, 통과한 칸만 값이 들어간다 (errors가 비어 있을 때만 결과를 쓰면 된다)
    static Profile profile(String email, String name, String nickname, String phone, String birthDate,
            List<FieldErrorDto> errors) {
        // 화면의 칸 순서대로 검사한다 (이름 → 닉네임 → 이메일 → 휴대전화 → 생년월일). 화면이 첫 번째 오류 칸으로 커서를 보낸다
        String validName = AddressService.required(name, "name", "이름", NAME_MAX, errors);
        String validNickname = nickname(nickname, errors);
        String validEmail = email(email, errors);
        String validPhone = phone(phone, errors);
        LocalDate validBirthDate = birthDate(birthDate, errors);
        return new Profile(validEmail, validName, validNickname, validPhone, validBirthDate);
    }

    static String nickname(String value, List<FieldErrorDto> errors) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty()) {
            errors.add(new FieldErrorDto("nickname", "닉네임을 입력해 주세요."));
            return null;
        }
        if (text.length() < NICKNAME_MIN || text.length() > NICKNAME_MAX) {
            errors.add(new FieldErrorDto("nickname", "닉네임은 " + NICKNAME_MIN + "~" + NICKNAME_MAX + "자로 입력해 주세요."));
            return null;
        }
        return text;
    }

    static String email(String value, List<FieldErrorDto> errors) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty()) {
            errors.add(new FieldErrorDto("email", "이메일을 입력해 주세요."));
            return null;
        }
        if (text.length() > EMAIL_MAX || !EMAIL.matcher(text).matches()) {
            errors.add(new FieldErrorDto("email", "이메일 형식을 확인해 주세요."));
            return null;
        }
        return text;
    }

    // 휴대전화만 받는다. 저장 모양은 배송지와 같게 010-1234-5678
    static String phone(String value, List<FieldErrorDto> errors) {
        if (value == null || value.isBlank()) {
            errors.add(new FieldErrorDto("phone", "휴대전화 번호를 입력해 주세요."));
            return null;
        }
        String normalized = AddressService.normalizePhone(value);
        if (normalized == null || !normalized.startsWith("01")) {
            errors.add(new FieldErrorDto("phone", "휴대전화 번호 형식을 확인해 주세요. (예: 010-1234-5678)"));
            return null;
        }
        return normalized;
    }

    static LocalDate birthDate(String value, List<FieldErrorDto> errors) {
        if (value == null || value.isBlank()) {
            errors.add(new FieldErrorDto("birthDate", "생년월일을 입력해 주세요."));
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value.strip());
            if (date.isAfter(LocalDate.now()) || date.isBefore(BIRTH_MIN)) {
                errors.add(new FieldErrorDto("birthDate", "생년월일을 확인해 주세요."));
                return null;
            }
            return date;
        } catch (DateTimeParseException e) {
            errors.add(new FieldErrorDto("birthDate", "생년월일은 2000-01-31 형식으로 입력해 주세요."));
            return null;
        }
    }
}
