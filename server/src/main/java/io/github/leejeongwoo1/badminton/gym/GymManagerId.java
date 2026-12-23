package io.github.leejeongwoo1.badminton.gym;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * gym_managers 테이블의 복합키 (user_id + gym_id)를 하나로 묶는 클래스
 */
@NoArgsConstructor       // 빈 생성자 (JPA가 필요로 함)
@AllArgsConstructor      // 모든 필드를 받는 생성자: new GymManagerId(1L, 3L)
@EqualsAndHashCode       // 두 상자가 "같은 키"인지 비교하는 방법을 자동으로 만들어줌
public class GymManagerId implements Serializable {

    private Long userId;
    private Long gymId;
}