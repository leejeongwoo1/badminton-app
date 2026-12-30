package io.github.leejeongwoo1.badminton.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * users 테이블과 연결되는 엔티티 (V1__init_schema.sql 참고)
 */
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)   // JPA용 기본 생성자. 외부에서 new User()로 만들지 못하게 막는다
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)   // DB의 IDENTITY 컬럼이 번호를 매김
    private Long id;

    // email·passwordHash·nickname은 탈퇴하면 NULL (V6, 익명화)
    @Column(unique = true)
    private String email;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(unique = true)
    private String nickname;

    @Enumerated(EnumType.STRING)   // DB에 'MALE'처럼 이름으로 저장 (숫자로 저장하면 enum 순서가 바뀔 때 데이터가 꼬임)
    @Column(nullable = false)
    private Gender gender;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Grade grade;

    @Column(nullable = false)
    private int mmr;

    /** 출생연도 (V10). 기존 회원·탈퇴한 사람은 null */
    @Column(name = "birth_year")
    private Integer birthYear;

    /** 역할 (V7). 가입하면 USER, ADMIN은 DB에서만 바꾼다 */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** 탈퇴한 시각 (탈퇴 안 했으면 null) */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** 탈퇴한 사람의 닉네임 대신 보여 줄 이름 */
    public static final String DELETED_NICKNAME = "탈퇴한 사용자";

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    /** 다른 사람에게 보여 줄 닉네임 (탈퇴했으면 "탈퇴한 사용자") */
    public String getDisplayNickname() {
        return isDeleted() ? DELETED_NICKNAME : nickname;
    }

    /** 회원가입용 생성 메서드: 초기 MMR은 급수로 정한다 */
    public static User create(String email, String passwordHash, String nickname, Gender gender, Grade grade,
                              Integer birthYear) {
        User user = new User();
        user.email = email;
        user.passwordHash = passwordHash;
        user.nickname = nickname;
        user.gender = gender;
        user.grade = grade;
        user.mmr = grade.getInitialMmr();
        user.birthYear = birthYear;
        user.role = Role.USER;
        user.createdAt = Instant.now();
        return user;
    }
}
