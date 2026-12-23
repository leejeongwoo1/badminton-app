package io.github.leejeongwoo1.badminton.game.dto;

import java.util.List;

/** 불참 신고: 오지 않은 참가자들 */
public record NoShowRequest(List<Long> userIds) {
}
