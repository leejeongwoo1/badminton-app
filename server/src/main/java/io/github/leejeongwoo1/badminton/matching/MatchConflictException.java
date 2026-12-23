package io.github.leejeongwoo1.badminton.matching;

/**
 * 매칭·코트 배정 도중 다른 요청(매칭 취소, 체크아웃)이 먼저 상태를 바꿈 → 이번 시도를 롤백하고 다시 조회해서 시도한다.
 * 사용자에게 보이는 에러가 아니다.
 */
class MatchConflictException extends RuntimeException {

    MatchConflictException(String message) {
        super(message);
    }
}
