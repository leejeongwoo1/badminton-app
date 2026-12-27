package io.github.leejeongwoo1.badminton.user.dto;

import jakarta.validation.constraints.NotBlank;

/** 회원 탈퇴: 본인 확인용 비밀번호 */
public record DeleteAccountRequest(@NotBlank String password) {
}
