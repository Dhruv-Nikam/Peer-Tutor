package com.example.peer_tutoring_exchange.config;

import com.example.peer_tutoring_exchange.domain.Account;
import com.example.peer_tutoring_exchange.domain.Role;
import com.example.peer_tutoring_exchange.domain.SlotStatus;
import com.example.peer_tutoring_exchange.domain.Subject;
import com.example.peer_tutoring_exchange.domain.TimeSlot;
import com.example.peer_tutoring_exchange.domain.TutorProfile;
import com.example.peer_tutoring_exchange.repository.AccountRepository;
import com.example.peer_tutoring_exchange.repository.SubjectRepository;
import com.example.peer_tutoring_exchange.repository.TimeSlotRepository;
import com.example.peer_tutoring_exchange.repository.TutorProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    public static final String DEFAULT_PASSWORD = "Password123!";

    private final AccountRepository accountRepository;
    private final SubjectRepository subjectRepository;
    private final TutorProfileRepository tutorProfileRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(String... args) {
        if (accountRepository.count() > 0) {
            return;
        }

        String encodedPassword = passwordEncoder.encode(DEFAULT_PASSWORD);

        Subject java = subjectRepository.save(Subject.builder().name("Java").build());
        Subject springBoot = subjectRepository.save(Subject.builder().name("Spring Boot").build());
        Subject python = subjectRepository.save(Subject.builder().name("Python").build());
        Subject algorithms = subjectRepository.save(Subject.builder().name("Algorithms").build());

        Account javaTutorAccount = accountRepository.save(Account.builder()
                .email("tutor.java@example.com")
                .passwordHash(encodedPassword)
                .role(Role.TUTOR)
                .build());

        Account pythonTutorAccount = accountRepository.save(Account.builder()
                .email("tutor.python@example.com")
                .passwordHash(encodedPassword)
                .role(Role.TUTOR)
                .build());

        accountRepository.save(Account.builder()
                .email("learner1@example.com")
                .passwordHash(encodedPassword)
                .role(Role.LEARNER)
                .build());

        accountRepository.save(Account.builder()
                .email("learner2@example.com")
                .passwordHash(encodedPassword)
                .role(Role.LEARNER)
                .build());

        TutorProfile javaTutor = tutorProfileRepository.save(TutorProfile.builder()
                .account(javaTutorAccount)
                .bio("Java 21, Spring Boot, and JPA concurrency mentor.")
                .subjects(Set.of(java, springBoot))
                .build());

        TutorProfile pythonTutor = tutorProfileRepository.save(TutorProfile.builder()
                .account(pythonTutorAccount)
                .bio("Python data structures and algorithms tutor.")
                .subjects(Set.of(python, algorithms))
                .build());

        Instant base = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);

        saveSlotIfNotOverlapping(javaTutor, base, base.plus(1, ChronoUnit.HOURS));
        saveSlotIfNotOverlapping(javaTutor, base.plus(24, ChronoUnit.HOURS), base.plus(25, ChronoUnit.HOURS));

        saveSlotIfNotOverlapping(pythonTutor, base, base.plus(1, ChronoUnit.HOURS));
        saveSlotIfNotOverlapping(pythonTutor, base.plus(48, ChronoUnit.HOURS), base.plus(49, ChronoUnit.HOURS));
    }

    private void saveSlotIfNotOverlapping(TutorProfile tutor, Instant start, Instant end) {
        if (!timeSlotRepository.existsOverlappingSlot(tutor.getId(), start, end)) {
            timeSlotRepository.save(TimeSlot.builder()
                    .tutor(tutor)
                    .startTime(start)
                    .endTime(end)
                    .status(SlotStatus.OPEN)
                    .build());
        }
    }
}
