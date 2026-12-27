package io.github.leejeongwoo1.badminton.user;

import io.github.leejeongwoo1.badminton.auth.RefreshTokenRepository;
import io.github.leejeongwoo1.badminton.checkin.CheckInRepository;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.GymManagerRepository;
import io.github.leejeongwoo1.badminton.push.PushTokenRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 탈퇴 = 익명화 (#39). 앱(DELETE /users/me)과 웹 페이지(/account/delete)가 같이 쓴다.
 * - 체크인 중이면 거부 (게임 중 갑자기 빠져 다른 사람이 피해 보지 않게)
 * - 이메일·닉네임·비밀번호를 지우고(NULL) 로그인 토큰·푸시 토큰·체육관 관리자 권한을 없앤다
 * - 게임·점수·체크인 기록은 "탈퇴한 사용자"로 남는다 (함께 친 사람들의 기록이기도 함)
 * - 이미 발급된 access 토큰은 SecurityConfig의 검사로 바로 401이 된다
 */
@Service
@RequiredArgsConstructor
public class AccountDeletionService {

    private final UserRepository userRepository;
    private final CheckInRepository checkInRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PushTokenRepository pushTokenRepository;
    private final GymManagerRepository gymManagerRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    /** 앱: 로그인한 사용자가 비밀번호를 다시 입력해서 탈퇴. 비밀번호가 틀리면 400 WRONG_PASSWORD */
    @Transactional
    public void delete(Long userId, String password) {
        User user = userRepository.findById(userId)
                .filter(u -> !u.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.WRONG_PASSWORD);
        }
        anonymize(user.getId());
    }

    /** 웹 페이지: 이메일+비밀번호로 탈퇴. 어느 쪽이 틀렸는지 알려주지 않는다 (401 INVALID_CREDENTIALS) */
    @Transactional
    public void deleteByEmail(String email, String password) {
        User user = userRepository.findByEmail(email)
                .filter(u -> passwordEncoder.matches(password, u.getPasswordHash()))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        anonymize(user.getId());
    }

    private void anonymize(Long userId) {
        // 1차 검사: 친절한 에러를 위해. 최종 보장은 아래 조건부 UPDATE
        if (checkInRepository.existsByUserIdAndCheckedOutAtIsNull(userId)
                || userRepository.anonymize(userId, clock.instant()) == 0) {
            throw new BusinessException(ErrorCode.CHECKED_IN_CANNOT_DELETE);
        }
        refreshTokenRepository.deleteByUserId(userId);
        pushTokenRepository.deleteByUserId(userId);
        gymManagerRepository.deleteByUserId(userId);
    }
}
