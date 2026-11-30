package com.tnb.dbp.session;

import com.tnb.dbp.common.ApiException;
import com.tnb.dbp.customer.Customer;
import com.tnb.dbp.customer.CustomerProfile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Checks access tokens: idle timeout, absolute timeout and logout (TNB-6).
 */
@Service
public class SessionService {

    private static final String BEARER = "Bearer ";

    private final SessionRepository sessions;
    private final long idleTimeoutSeconds;

    public SessionService(SessionRepository sessions,
                          @Value("${tnb.auth.session-idle-timeout-seconds}") long idleTimeoutSeconds) {
        this.sessions = sessions;
        this.idleTimeoutSeconds = idleTimeoutSeconds;
    }

    /** Resolves the logged-in customer from "Authorization: Bearer <token>" and refreshes the idle timer (AC2). */
    @Transactional(noRollbackFor = ApiException.class)
    public CustomerProfile currentCustomer(String authorizationHeader) {
        UserSession session = activeSession(authorizationHeader);
        session.setLastActivityAt(Instant.now());
        sessions.save(session);

        Customer c = session.getCustomer();
        return new CustomerProfile(c.getCustomerId(), c.getFullName(), c.maskedMobile(), c.getEmail());
    }

    /** Ends the session immediately (AC4). The token can never be used again (AC6). */
    @Transactional(noRollbackFor = ApiException.class)
    public LogoutResponse logout(String authorizationHeader) {
        UserSession session = activeSession(authorizationHeader);
        sessions.delete(session);
        return new LogoutResponse("You have been logged out.");
    }

    /** Valid, not expired session, or an exception. An expired session is deleted so it can never come back (AC6). */
    private UserSession activeSession(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER)) {
            throw unauthorized();
        }
        String token = authorizationHeader.substring(BEARER.length()).trim();

        UserSession session = sessions.findById(token).orElseThrow(SessionService::unauthorized);

        Instant now = Instant.now();
        boolean absoluteExpired = now.isAfter(session.getExpiresAt());                                  // AC3
        boolean idleExpired = now.isAfter(session.getLastActivityAt().plusSeconds(idleTimeoutSeconds));  // AC1
        if (absoluteExpired || idleExpired) {
            sessions.delete(session);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED", "Session expired. Please log in again.");
        }
        return session;
    }

    private static ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Missing or invalid access token.");
    }
}
