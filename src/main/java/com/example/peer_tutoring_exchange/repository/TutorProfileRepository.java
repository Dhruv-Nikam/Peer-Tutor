package com.example.peer_tutoring_exchange.repository;

import com.example.peer_tutoring_exchange.domain.TutorProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TutorProfileRepository extends JpaRepository<TutorProfile, Long> {

    Optional<TutorProfile> findByAccountId(Long accountId);
}
