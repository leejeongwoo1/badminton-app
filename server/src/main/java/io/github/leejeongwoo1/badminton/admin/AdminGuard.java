package io.github.leejeongwoo1.badminton.admin;

import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * ADMIN 확인. 토큰에는 역할을 넣지 않고 요청마다 DB를 본다 (DB에서 역할을 바꾸면 바로 반영, 토큰을 다시 받을 필요 없음).
 */
@Component
@RequiredArgsConstructor
public class AdminGuard {

    private final UserRepository userRepository;

    public void requireAdmin(Long userId) {
        boolean admin = userRepository.findById(userId).map(User::isAdmin).orElse(false);
        if (!admin) {
            throw new BusinessException(ErrorCode.NOT_ADMIN);
        }
    }
}
