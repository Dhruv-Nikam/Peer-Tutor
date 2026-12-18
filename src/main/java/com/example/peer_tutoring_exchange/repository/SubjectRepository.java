package com.example.peer_tutoring_exchange.repository;

import com.example.peer_tutoring_exchange.domain.Subject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SubjectRepository extends JpaRepository<Subject, Long> {

    Optional<Subject> findByNameIgnoreCase(String name);
}
