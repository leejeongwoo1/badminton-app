package io.github.leejeongwoo1.badminton.game;

import io.github.leejeongwoo1.badminton.game.dto.GameDetailResponse;
import io.github.leejeongwoo1.badminton.game.dto.GamePlayerView;
import io.github.leejeongwoo1.badminton.game.dto.GameSummary;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.Court;
import io.github.leejeongwoo1.badminton.gym.CourtRepository;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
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
    private final ScoreSubmissionRepository scoreSubmissionRepository;
    private final CourtRepository courtRepository;
    private final UserRepository userRepository;

    /** 게임 상세: 그 게임 참가자만 */
    public GameDetailResponse getDetail(Long userId, Long gameId) {
        Game game = gameRepository.findById(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
        List<GamePlayer> players = players(gameId);
        if (players.stream().noneMatch(p -> p.getUserId().equals(userId))) {
            throw new BusinessException(ErrorCode.NOT_PARTICIPANT);
        }
        Map<Long, String> nicknames = nicknames(players);
        boolean confirmed = game.getStatus() == GameStatus.CONFIRMED;
        Function<GamePlayer, GameDetailResponse.Player> view = p -> new GameDetailResponse.Player(
                p.getUserId(), nicknames.get(p.getUserId()), p.isNoShow(), p.getMmrBefore(), p.getMmrAfter());

        List<GameDetailResponse.Submission> submissions = scoreSubmissionRepository.findByGameId(gameId).stream()
                .sorted(Comparator.comparing(ScoreSubmission::getSubmittedAt))
                .map(s -> new GameDetailResponse.Submission(s.getUserId(), s.getTeamAScore(), s.getTeamBScore(),
                        s.getUpdatedAt()))
                .toList();

        return new GameDetailResponse(game.getId(), game.getMode(), game.getStatus(), courtNumber(game),
                game.getStartedAt(), game.getEndedAt(), GameResultService.deadline(game.getStatus(), game.getEndedAt()),
                confirmed ? game.getTeamAScore() : null, confirmed ? game.getTeamBScore() : null,
                team(players, Team.A, view), team(players, Team.B, view), submissions);
    }

    /** /me/current용 요약 (참가 여부는 호출하는 쪽에서 이미 확인) */
    public GameSummary getSummary(Long gameId) {
        Game game = gameRepository.findById(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
        List<GamePlayer> players = players(gameId);
        Map<Long, String> nicknames = nicknames(players);
        Function<GamePlayer, GamePlayerView> view = p -> new GamePlayerView(p.getUserId(), nicknames.get(p.getUserId()));
        return new GameSummary(game.getId(), game.getMode(), game.getStatus(), courtNumber(game), game.getStartedAt(),
                team(players, Team.A, view), team(players, Team.B, view));
    }

    private List<GamePlayer> players(Long gameId) {
        return gamePlayerRepository.findByGameId(gameId).stream()
                .sorted(Comparator.comparing(GamePlayer::getUserId))
                .toList();
    }

    private Map<Long, String> nicknames(List<GamePlayer> players) {
        return userRepository.findAllById(players.stream().map(GamePlayer::getUserId).toList()).stream()
                .collect(Collectors.toMap(User::getId, User::getDisplayNickname));   // 탈퇴한 사람은 "탈퇴한 사용자"
    }

    private Integer courtNumber(Game game) {
        return game.getCourtId() == null ? null
                : courtRepository.findById(game.getCourtId()).map(Court::getCourtNumber).orElse(null);
    }

    private static <T> List<T> team(List<GamePlayer> players, Team team, Function<GamePlayer, T> view) {
        return players.stream().filter(p -> p.getTeam() == team).map(view).toList();
    }
}
