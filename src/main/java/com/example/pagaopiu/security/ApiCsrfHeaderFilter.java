package com.example.pagaopiu.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Protección CSRF para la API REST.
 *
 * El frontend vive en otro dominio y la cookie de sesión es SameSite=None, así que el token CSRF
 * clásico (cookie legible por JS) no sirve. En su lugar se exige el header {@code X-Requested-With}
 * en toda petición que modifica datos: un sitio ajeno no puede enviar un header personalizado sin
 * pasar por el preflight CORS, y el preflight solo se acepta desde los orígenes del frontend.
 */
public class ApiCsrfHeaderFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Requested-With";
    private static final Set<String> METODOS_SEGUROS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + "/api/")
                || METODOS_SEGUROS.contains(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String valor = request.getHeader(HEADER);
        if (valor == null || valor.isBlank()) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"error\":\"Petición rechazada: falta el header " + HEADER + ".\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
