package io.github.leejeongwoo1.badminton.game;

import io.github.leejeongwoo1.badminton.game.dto.GameDetailResponse;
import io.github.leejeongwoo1.badminton.game.dto.GameSummary;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.Court;
import io.github.leejeongwoo1.badminton.gym.CourtRepository;
import io.github.leejeongwoo1.badminton.matching.MatchingProperties;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 게임 조회 (읽기 전용) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GameQueryService {

    private final GameRepository gameRepository;
    private final GamePlayerRepository gamePlayerRepository;
    private final GameResultService gameResultService;
    private final CourtRepository courtRepository;
    private final UserRepository userRepository;
    private final MatchingProperties matchingProperties;

    /** 게임 상세: 그 게임 참가자만 */
    public GameDetailResponse getDetail(Long userId, Long gameId) {
        Game game = findGame(gameId);
        List<GamePlayer> players = players(gameId);
        if (players.stream().noneMatch(p -> p.getUserId().equals(userId))) {
            throw new BusinessException(ErrorCode.NOT_PARTICIPANT);
        }
        Map<Long, User> users = users(players);
        boolean revealed = game.getTeamConfirmedAt() != null;
        Function<GamePlayer, GameDetailResponse.Player> view = p -> {
            boolean visible = revealed || p.getUserId().equals(userId);
            User u = users.get(p.getUserId());
            return new GameDetailResponse.Player(
                    visible ? p.getUserId() : null, visible ? u.getDisplayNickname() : null,
                    visible ? u.getGrade() : null, p.getTeamConfirmedAt() != null, p.isNoShow(),
                    p.getReportedResult(), p.getMmrBefore(), p.getMmrAfter());
        };

        return new GameDetailResponse(game.getId(), game.getMode(), game.getStatus(), courtNumber(game),
                game.getStartedAt(), game.getEndedAt(), confirmDeadline(game),
                game.getStatus() == GameStatus.ENDED ? gameResultService.resultDeadline(game) : null,
                game.getStatus() == GameStatus.CONFIRMED ? game.getWinnerTeam() : null,
                team(players, Team.A, view), team(players, Team.B, view));
    }

    /** /me/current용 요약 (참가 여부는 호출하는 쪽에서 이미 확인). viewerId = 보는 사람 (확인 전에는 나만 보인다) */
    public GameSummary getSummary(Long gameId, Long viewerId) {
        Game game = findGame(gameId);
        List<GamePlayer> players = players(gameId);
        Map<Long, User> users = users(players);
        boolean revealed = game.getTeamConfirmedAt() != null;
        Function<GamePlayer, GameSummary.Player> view = p -> {
            boolean visible = revealed || p.getUserId().equals(viewerId);
            User u = users.get(p.getUserId());
            return new GameSummary.Player(visible ? p.getUserId() : null, visible ? u.getDisplayNickname() : null,
                    visible ? u.getGrade() : null, p.getTeamConfirmedAt() != null);
        };
        return new GameSummary(game.getId(), game.getMode(), game.getStatus(), courtNumber(game), game.getStartedAt(),
                confirmDeadline(game), team(players, Team.A, view), team(players, Team.B, view));
    }

    private Instant confirmDeadline(Game game) {
        return game.getStatus() == GameStatus.CONFIRMING
                ? game.getMatchedAt().plus(matchingProperties.confirmTimeout()) : null;
    }

    private Game findGame(Long gameId) {
        return gameRepository.findById(gameId).orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
    }

    private List<GamePlayer> players(Long gameId) {
        return gamePlayerRepository.findByGameId(gameId).stream()
                .sorted(Comparator.comparing(GamePlayer::getUserId))
                .toList();
    }

    private Map<Long, User> users(List<GamePlayer> players) {
        return userRepository.findAllById(players.stream().map(GamePlayer::getUserId).toList()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));   // 탈퇴한 사람은 닉네임 "탈퇴한 사용자"
    }

    private Integer courtNumber(Game game) {
        return game.getCourtId() == null ? null
                : courtRepository.findById(game.getCourtId()).map(Court::getCourtNumber).orElse(null);
    }

    private static <T> List<T> team(List<GamePlayer> players, Team team, Function<GamePlayer, T> view) {
        return players.stream().filter(p -> p.getTeam() == team).map(view).toList();
    }
}
