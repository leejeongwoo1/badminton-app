package io.github.leejeongwoo1.badminton.matching;

import io.github.leejeongwoo1.badminton.user.Gender;
import java.time.Instant;

/** 대기자 조회 결과 한 줄 (모드는 따로 조회해서 MatchCandidate로 합친다) */
public record CandidateRow(Long queueEntryId, Long checkInId, Long userId,
                           Gender gender, int mmr, Instant enqueuedAt) {
}
