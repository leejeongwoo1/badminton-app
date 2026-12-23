package io.github.leejeongwoo1.badminton.gym.dto;

import io.github.leejeongwoo1.badminton.gym.Gym;

public record GymCreateResponse(Long gymId, String name, int courtCount) {

    /** 저장된 체육관과 코트 수로 응답을 만든다 */
    public static GymCreateResponse of(Gym gym, int courtCount) {
        return new GymCreateResponse(gym.getId(), gym.getName(), courtCount);
    }
}