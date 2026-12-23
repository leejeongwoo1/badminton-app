package io.github.leejeongwoo1.badminton.global.error;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 서비스 전체에서 쓰는 에러 목록. API 명세의 에러 코드와 1:1로 맞춘다.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // 공통
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않아요."),

    // 회원
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 가입된 이메일이에요."),
    DUPLICATE_NICKNAME(HttpStatus.CONFLICT, "이미 사용 중인 닉네임이에요."),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없어요."),

    // 인증
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요해요."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "권한이 없어요."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 맞지 않아요."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "로그인이 만료됐어요. 다시 로그인해 주세요."),

    //체육관
    GYM_NOT_FOUND(HttpStatus.NOT_FOUND, "체육관을 찾을 수 없어요."),
    DUPLICATE_GYM(HttpStatus.CONFLICT, "같은 위치에 체육관이 등록되어 있어요."),

    // 체크인
    OUTSIDE_OPERATING_HOURS(HttpStatus.FORBIDDEN, "지금은 체육관 운영 시간이 아니에요."),
    OUT_OF_RANGE(HttpStatus.FORBIDDEN, "체육관 근처에서만 체크인할 수 있어요."),
    ALREADY_CHECKED_IN(HttpStatus.CONFLICT, "이미 체크인되어 있어요."),
    NOT_CHECKED_IN(HttpStatus.NOT_FOUND, "체크인되어 있지 않아요."),
    CANNOT_CHECK_OUT(HttpStatus.CONFLICT, "지금 상태에서는 나갈 수 없어요. (게임 중 등)");

    private final HttpStatus status;
    private final String message;
}
