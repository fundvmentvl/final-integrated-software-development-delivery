package concurrent_reservation_service.security;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
/** Shared operator key for the local demonstration, not multi-user authorization. */
@Component
public class ApiKeyFilter extends OncePerRequestFilter {
    private final byte[] expected;
    private static final Set<String> PUBLIC = Set.of("/api/release", "/api/appointments", "/api/availability");
    public ApiKeyFilter(@Value("${reservation.api-key:}") String key) {
        if (key.length() < 24) throw new IllegalArgumentException("Configure RESERVATION_API_KEY with at least 24 characters");
        expected=key.getBytes(StandardCharsets.UTF_8);
    }
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path=request.getServletPath();
        if (path.isEmpty()) path=request.getRequestURI().substring(request.getContextPath().length());
        if (!path.startsWith("/api/") || (request.getMethod().equals("GET") && PUBLIC.contains(path))) {
            chain.doFilter(request,response);return;
        }
        String received=request.getHeader("X-API-Key");
        if (received == null || !MessageDigest.isEqual(expected,received.getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(401);response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Valid API key required\"}");return;
        }
        chain.doFilter(request,response);
    }
}
