package com.likers.ams.auth;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
public class AuthEventService {
    private final AuthEventRepository authEventRepository;
    private final Clock clock;

    public AuthEventService(AuthEventRepository authEventRepository, Clock clock) {
        this.authEventRepository = authEventRepository;
        this.clock = clock;
    }

    @Transactional
    public void record(Long employeeId, String loginId, AuthEventType eventType) {
        LocalDateTime occurredAtUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        authEventRepository.save(new AuthEvent(employeeId, loginId, eventType, occurredAtUtc));
    }
}
