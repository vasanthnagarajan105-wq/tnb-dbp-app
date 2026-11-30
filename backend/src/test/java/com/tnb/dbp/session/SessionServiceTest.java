package com.tnb.dbp.session;

import com.tnb.dbp.common.ApiException;
import com.tnb.dbp.customer.Customer;
import com.tnb.dbp.customer.CustomerProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SessionServiceTest {

    private static final String TOKEN = "abc123";
    private static final String HEADER = "Bearer " + TOKEN;

    @Mock
    private SessionRepository sessions;

    private SessionService service;
    private Customer customer;

    @BeforeEach
    void setUp() {
        service = new SessionService(sessions, 300);
        customer = new Customer("TNB100001", "Arun Kumar", "9000000001", "arun.kumar@example.com", "hash");
    }

    /** A session that started minutesAgo and was last used lastUsedMinutesAgo, with a 30-minute absolute limit. */
    private UserSession session(long startedMinutesAgo, long lastUsedMinutesAgo) {
        Instant now = Instant.now();
        Instant created = now.minusSeconds(startedMinutesAgo * 60);
        UserSession s = new UserSession(TOKEN, customer, created, created.plusSeconds(1800));
        s.setLastActivityAt(now.minusSeconds(lastUsedMinutesAgo * 60));
        return s;
    }

    @Test
    void activeSessionReturnsProfileAndRefreshesIdleTimer() {
        UserSession s = session(10, 2);
        Instant before = s.getLastActivityAt();
        when(sessions.findById(TOKEN)).thenReturn(Optional.of(s));

        CustomerProfile profile = service.currentCustomer(HEADER);

        assertEquals("TNB100001", profile.customerId());
        assertTrue(s.getLastActivityAt().isAfter(before));
        verify(sessions).save(s);
    }

    @Test
    void sessionIdleForSixMinutesIsExpiredAndDeleted() {
        UserSession s = session(10, 6);
        when(sessions.findById(TOKEN)).thenReturn(Optional.of(s));

        ApiException ex = assertThrows(ApiException.class, () -> service.currentCustomer(HEADER));

        assertEquals("SESSION_EXPIRED", ex.getCode());
        verify(sessions).delete(s);
    }

    @Test
    void sessionOlderThanAbsoluteLimitExpiresEvenWhenActive() {
        UserSession s = session(31, 1);
        when(sessions.findById(TOKEN)).thenReturn(Optional.of(s));

        ApiException ex = assertThrows(ApiException.class, () -> service.currentCustomer(HEADER));

        assertEquals("SESSION_EXPIRED", ex.getCode());
        verify(sessions).delete(s);
    }

    @Test
    void logoutDeletesTheSession() {
        UserSession s = session(5, 1);
        when(sessions.findById(TOKEN)).thenReturn(Optional.of(s));

        LogoutResponse response = service.logout(HEADER);

        assertEquals("You have been logged out.", response.message());
        verify(sessions).delete(s);
    }

    @Test
    void missingHeaderIsUnauthorized() {
        ApiException ex = assertThrows(ApiException.class, () -> service.logout(null));

        assertEquals("UNAUTHORIZED", ex.getCode());
        verify(sessions, never()).findById(any());
    }

    @Test
    void unknownTokenIsUnauthorized() {
        when(sessions.findById(TOKEN)).thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class, () -> service.currentCustomer(HEADER));

        assertEquals("UNAUTHORIZED", ex.getCode());
    }
}
