package com.example.peer_tutoring_exchange;

import com.example.peer_tutoring_exchange.config.DataSeeder;
import com.example.peer_tutoring_exchange.domain.Account;
import com.example.peer_tutoring_exchange.domain.Notification;
import com.example.peer_tutoring_exchange.domain.RequestStatus;
import com.example.peer_tutoring_exchange.domain.SessionRequest;
import com.example.peer_tutoring_exchange.domain.SlotStatus;
import com.example.peer_tutoring_exchange.domain.TimeSlot;
import com.example.peer_tutoring_exchange.domain.TutorProfile;
import com.example.peer_tutoring_exchange.repository.AccountRepository;
import com.example.peer_tutoring_exchange.repository.NotificationRepository;
import com.example.peer_tutoring_exchange.repository.SessionRequestRepository;
import com.example.peer_tutoring_exchange.repository.TimeSlotRepository;
import com.example.peer_tutoring_exchange.repository.TutorProfileRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SessionRequestIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TutorProfileRepository tutorProfileRepository;

    @Autowired
    private TimeSlotRepository timeSlotRepository;

    @Autowired
    private SessionRequestRepository sessionRequestRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    private String javaTutorToken;
    private String pythonTutorToken;
    private String learner1Token;
    private String learner2Token;

    private Account javaTutorAccount;
    private Account pythonTutorAccount;
    private Account learner1Account;
    private TutorProfile javaTutorProfile;
    private TutorProfile pythonTutorProfile;

    @BeforeEach
    void setUpTokens() throws Exception {
        javaTutorAccount = accountRepository.findByEmailIgnoreCase("tutor.java@example.com").orElseThrow();
        pythonTutorAccount = accountRepository.findByEmailIgnoreCase("tutor.python@example.com").orElseThrow();
        learner1Account = accountRepository.findByEmailIgnoreCase("learner1@example.com").orElseThrow();

        javaTutorProfile = tutorProfileRepository.findByAccountId(javaTutorAccount.getId()).orElseThrow();
        pythonTutorProfile = tutorProfileRepository.findByAccountId(pythonTutorAccount.getId()).orElseThrow();

        javaTutorToken = login("tutor.java@example.com", DataSeeder.DEFAULT_PASSWORD);
        pythonTutorToken = login("tutor.python@example.com", DataSeeder.DEFAULT_PASSWORD);
        learner1Token = login("learner1@example.com", DataSeeder.DEFAULT_PASSWORD);
        learner2Token = login("learner2@example.com", DataSeeder.DEFAULT_PASSWORD);
    }

    @Test
    void happyPath_requestAcceptNotifyCompleteAndHistory() throws Exception {
        TimeSlot slot = createFutureSlot(javaTutorProfile, 10, 11);
        int notificationsBefore = notificationRepository
                .findByRecipientIdOrderByCreatedAtDesc(learner1Account.getId()).size();

        // 1. Learner creates a session request for Java tutor's future slot
        MvcResult createResult = mockMvc.perform(post("/api/session-requests")
                        .header("Authorization", "Bearer " + learner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "slotId", slot.getId(),
                                "topic", "Java Streams and Concurrency"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.slotId").value(slot.getId()))
                .andExpect(jsonPath("$.topic").value("Java Streams and Concurrency"))
                .andReturn();

        long requestId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .get("id").asLong();

        // 2. Java tutor accepts the request
        mockMvc.perform(post("/api/session-requests/{id}/accept", requestId)
                        .header("Authorization", "Bearer " + javaTutorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.slotStatus").value("BOOKED"))
                .andExpect(jsonPath("$.decidedAt").isNotEmpty());

        // 3. Learner received an in-app notification in the same transaction
        List<Notification> learnerNotifications = notificationRepository
                .findByRecipientIdOrderByCreatedAtDesc(learner1Account.getId());
        assertThat(learnerNotifications).hasSize(notificationsBefore + 1);
        assertThat(learnerNotifications.getFirst().getMessage())
                .contains("CONFIRMED")
                .contains("Java Streams and Concurrency");

        // 4. Advance slot into the past to simulate session completion time having passed
        TimeSlot persistedSlot = timeSlotRepository.findById(slot.getId()).orElseThrow();
        persistedSlot.setStartTime(Instant.now().minus(2, ChronoUnit.HOURS));
        persistedSlot.setEndTime(Instant.now().minus(1, ChronoUnit.HOURS));
        timeSlotRepository.saveAndFlush(persistedSlot);

        // 5. Owning tutor completes the session
        mockMvc.perform(post("/api/session-requests/{id}/complete", requestId)
                        .header("Authorization", "Bearer " + javaTutorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // 6. Both learner and tutor see the COMPLETED session in /me history
        mockMvc.perform(get("/api/session-requests/me")
                        .param("status", "COMPLETED")
                        .header("Authorization", "Bearer " + learner1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + requestId + ")].status").value("COMPLETED"));

        mockMvc.perform(get("/api/session-requests/me")
                        .param("status", "COMPLETED")
                        .header("Authorization", "Bearer " + javaTutorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + requestId + ")].status").value("COMPLETED"));
    }

    @Test
    void concurrency_acceptingTwoPendingRequestsForSameSlotAllowsOnlyOne() throws Exception {
        TimeSlot sharedSlot = createFutureSlot(javaTutorProfile, 30, 31);

        long req1Id = createRequestViaApi(learner1Token, sharedSlot.getId(), "Concurrency topic A");
        long req2Id = createRequestViaApi(learner2Token, sharedSlot.getId(), "Concurrency topic B");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Callable<Integer> acceptReq1 = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(post("/api/session-requests/{id}/accept", req1Id)
                                .header("Authorization", "Bearer " + javaTutorToken))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            };

            Callable<Integer> acceptReq2 = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(post("/api/session-requests/{id}/accept", req2Id)
                                .header("Authorization", "Bearer " + javaTutorToken))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            };

            Future<Integer> f1 = pool.submit(acceptReq1);
            Future<Integer> f2 = pool.submit(acceptReq2);

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            int status1 = f1.get(15, TimeUnit.SECONDS);
            int status2 = f2.get(15, TimeUnit.SECONDS);

            List<Integer> statuses = List.of(status1, status2);
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);

            SessionRequest r1 = sessionRequestRepository.findById(req1Id).orElseThrow();
            SessionRequest r2 = sessionRequestRepository.findById(req2Id).orElseThrow();
            assertThat(List.of(r1.getStatus(), r2.getStatus()))
                    .containsExactlyInAnyOrder(RequestStatus.CONFIRMED, RequestStatus.PENDING);

            long remainingPendingId = r1.getStatus() == RequestStatus.PENDING ? req1Id : req2Id;
            mockMvc.perform(post("/api/session-requests/{id}/accept", remainingPendingId)
                            .header("Authorization", "Bearer " + javaTutorToken))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Slot is already booked"));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void authorization_otherTutorAndNonParticipantsGet403() throws Exception {
        TimeSlot javaSlot = createFutureSlot(javaTutorProfile, 50, 51);
        long reqId = createRequestViaApi(learner1Token, javaSlot.getId(), "Spring Security JWT");

        // Different tutor trying to accept -> 403
        mockMvc.perform(post("/api/session-requests/{id}/accept", reqId)
                        .header("Authorization", "Bearer " + pythonTutorToken))
                .andExpect(status().isForbidden());

        // Different tutor trying to decline -> 403
        mockMvc.perform(post("/api/session-requests/{id}/decline", reqId)
                        .header("Authorization", "Bearer " + pythonTutorToken))
                .andExpect(status().isForbidden());

        // Different learner trying to cancel -> 403
        mockMvc.perform(post("/api/session-requests/{id}/cancel", reqId)
                        .header("Authorization", "Bearer " + learner2Token))
                .andExpect(status().isForbidden());

        // Tutor trying to create a session request -> 403
        mockMvc.perform(post("/api/session-requests")
                        .header("Authorization", "Bearer " + javaTutorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "slotId", javaSlot.getId(),
                                "topic", "Invalid role test"
                        ))))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidTransitionsAndLearnerOverlapAndCancelFreesSlot() throws Exception {
        // 1. COMPLETED -> CANCELLED rejected with 409
        TimeSlot pastConfirmedSlot = createFutureSlot(javaTutorProfile, 70, 71);
        long completedReqId = createRequestViaApi(learner1Token, pastConfirmedSlot.getId(), "JPA Locking");
        mockMvc.perform(post("/api/session-requests/{id}/accept", completedReqId)
                        .header("Authorization", "Bearer " + javaTutorToken))
                .andExpect(status().isOk());

        TimeSlot dbSlot = timeSlotRepository.findById(pastConfirmedSlot.getId()).orElseThrow();
        dbSlot.setStartTime(Instant.now().minus(3, ChronoUnit.HOURS));
        dbSlot.setEndTime(Instant.now().minus(2, ChronoUnit.HOURS));
        timeSlotRepository.saveAndFlush(dbSlot);

        mockMvc.perform(post("/api/session-requests/{id}/complete", completedReqId)
                        .header("Authorization", "Bearer " + javaTutorToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/session-requests/{id}/cancel", completedReqId)
                        .header("Authorization", "Bearer " + learner1Token))
                .andExpect(status().isConflict());

        // 2. DECLINED -> CONFIRMED rejected with 409
        TimeSlot declineSlot = createFutureSlot(javaTutorProfile, 80, 81);
        long declinedReqId = createRequestViaApi(learner1Token, declineSlot.getId(), "Spring MVC");
        mockMvc.perform(post("/api/session-requests/{id}/decline", declinedReqId)
                        .header("Authorization", "Bearer " + javaTutorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));

        mockMvc.perform(post("/api/session-requests/{id}/accept", declinedReqId)
                        .header("Authorization", "Bearer " + javaTutorToken))
                .andExpect(status().isConflict());

        // 3. Learner overlapping CONFIRMED session across two tutors is rejected with 409
        TimeSlot javaOverlapSlot = createFutureSlot(javaTutorProfile, 90, 91);
        TimeSlot pythonOverlapSlot = createFutureSlot(pythonTutorProfile, 90, 91);

        long javaReqId = createRequestViaApi(learner2Token, javaOverlapSlot.getId(), "Java slot");
        long pythonReqId = createRequestViaApi(learner2Token, pythonOverlapSlot.getId(), "Python slot");

        mockMvc.perform(post("/api/session-requests/{id}/accept", javaReqId)
                        .header("Authorization", "Bearer " + javaTutorToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/session-requests/{id}/accept", pythonReqId)
                        .header("Authorization", "Bearer " + pythonTutorToken))
                .andExpect(status().isConflict());

        // 4. Cancelling CONFIRMED session frees the slot so a new request can be accepted
        mockMvc.perform(post("/api/session-requests/{id}/cancel", javaReqId)
                        .header("Authorization", "Bearer " + learner2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.slotStatus").value("OPEN"));

        long replacementReqId = createRequestViaApi(learner1Token, javaOverlapSlot.getId(), "Rebooked Java");
        mockMvc.perform(post("/api/session-requests/{id}/accept", replacementReqId)
                        .header("Authorization", "Bearer " + javaTutorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.slotStatus").value("BOOKED"));
    }

    private TimeSlot createFutureSlot(TutorProfile tutor, int startHoursFromNow, int endHoursFromNow) {
        Instant base = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        return timeSlotRepository.saveAndFlush(TimeSlot.builder()
                .tutor(tutor)
                .startTime(base.plus(startHoursFromNow, ChronoUnit.HOURS))
                .endTime(base.plus(endHoursFromNow, ChronoUnit.HOURS))
                .status(SlotStatus.OPEN)
                .build());
    }

    private long createRequestViaApi(String token, Long slotId, String topic) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/session-requests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "slotId", slotId,
                                "topic", topic
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password
                        ))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("token").asText();
    }
}
