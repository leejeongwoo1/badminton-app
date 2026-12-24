package io.github.leejeongwoo1.badminton.dev.dto;

/** checkedOut: 체크아웃한 봇 수, skipped: 게임 중 등이라 나가지 못한 봇 수 */
public record BotRemoveResponse(int checkedOut, int skipped) {
}
