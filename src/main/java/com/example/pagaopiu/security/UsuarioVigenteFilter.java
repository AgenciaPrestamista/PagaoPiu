package com.example.pagaopiu.security;

import com.example.pagaopiu.model.entity.Usuario;
import com.example.pagaopiu.repository.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * El usuario queda guardado en la sesión al iniciar sesión. Si después el gerente lo desactiva o le
 * resetea la contraseña, la sesión abierta debe dejar de valer: en cada petición se compara contra la BD
 * y, si cambió, se cierra la sesión (la petición sigue como anónima y la API responde 401).
 */
public class UsuarioVigenteFilter extends OncePerRequestFilter {

    private final UsuarioRepository usuarioRepository;

    public UsuarioVigenteFilter(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UsuarioPrincipal principal && principal.getId() != null) {
            Optional<Usuario> actual = usuarioRepository.findById(principal.getId());
            boolean vigente = actual.isPresent()
                    && actual.get().isActivo()
                    && Objects.equals(actual.get().getPasswordHash(), principal.getPassword());
            if (!vigente) {
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
            }
        }
        chain.doFilter(request, response);
    }
}
