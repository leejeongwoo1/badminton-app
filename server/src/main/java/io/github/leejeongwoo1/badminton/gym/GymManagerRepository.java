package io.github.leejeongwoo1.badminton.gym;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GymManagerRepository extends JpaRepository<GymManager, GymManagerId> {
}