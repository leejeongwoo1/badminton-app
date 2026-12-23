package io.github.leejeongwoo1.badminton.game;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** score_submissions: 참가자 1명이 낸 점수 (1인 1행, 수정은 UPDATE) */
@Entity
@Table(name = "score_submissions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ScoreSubmission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long gameId;

    @Column(nullable = false)
    private Long userId;

    @Column(name = "team_a_score", nullable = false)
    private int teamAScore;

    @Column(name = "team_b_score", nullable = false)
    private int teamBScore;

    @Column(nullable = false, updatable = false)
    private Instant submittedAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public static ScoreSubmission create(Long gameId, Long userId, int teamAScore, int teamBScore, Instant now) {
        ScoreSubmission submission = new ScoreSubmission();
        submission.gameId = gameId;
        submission.userId = userId;
        submission.teamAScore = teamAScore;
        submission.teamBScore = teamBScore;
        submission.submittedAt = now;
        submission.updatedAt = now;
        return submission;
    }

    boolean sameScoreAs(ScoreSubmission other) {
        return teamAScore == other.teamAScore && teamBScore == other.teamBScore;
    }
}
