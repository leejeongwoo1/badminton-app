package io.github.leejeongwoo1.badminton.user;

/** 사용자 역할. ADMIN(체육관 승인)은 API로 줄 수 없고 DB에서 직접 지정한다 (server/README.md) */
public enum Role {
    USER,
    ADMIN
}
