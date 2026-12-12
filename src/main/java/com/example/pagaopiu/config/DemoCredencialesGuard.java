package com.example.pagaopiu.config;

import com.example.pagaopiu.model.entity.Usuario;
import com.example.pagaopiu.model.enums.Rol;
import com.example.pagaopiu.repository.UsuarioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * La migración V2.1 crea usuarios demo con una contraseña pública (se muestra en el login para la evaluación).
 * En un despliegue real se pone {@code DEMO_USERS_ENABLED=false}: al arrancar se desactiva toda cuenta que
 * siga con esa contraseña. Si además se define {@code ADMIN_PASSWORD}, el usuario {@code gerente} recibe esa
 * contraseña antes de la revisión, para no quedar sin acceso de administración.
 */
@Component
@Order(0)
public class DemoCredencialesGuard implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoCredencialesGuard.class);
    static final String PASSWORD_DEMO = "password123";

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.demo.usuarios-habilitados:true}")
    private boolean usuariosDemoHabilitados;

    @Value("${app.admin.password-inicial:}")
    private String passwordAdmin;

    public DemoCredencialesGuard(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (passwordAdmin != null && !passwordAdmin.isBlank()) {
            if (passwordAdmin.length() < 10 || PASSWORD_DEMO.equals(passwordAdmin)) {
                throw new IllegalStateException("ADMIN_PASSWORD debe tener al menos 10 caracteres y no ser la contraseña demo.");
            }
            usuarioRepository.findByUsername("gerente")
                    .filter(g -> g.getRol() == Rol.GERENTE && passwordEncoder.matches(PASSWORD_DEMO, g.getPasswordHash()))
                    .ifPresent(g -> {
                        g.setPasswordHash(passwordEncoder.encode(passwordAdmin));
                        usuarioRepository.save(g);
                        log.warn("Se reemplazó la contraseña demo del usuario 'gerente' por ADMIN_PASSWORD.");
                    });
        }

        if (usuariosDemoHabilitados) {
            return;
        }
        for (Usuario u : usuarioRepository.findAllByOrderByIdAsc()) {
            if (u.isActivo() && passwordEncoder.matches(PASSWORD_DEMO, u.getPasswordHash())) {
                u.setActivo(false);
                usuarioRepository.save(u);
                log.warn("Usuario '{}' desactivado: seguía con la contraseña demo (DEMO_USERS_ENABLED=false).", u.getUsername());
            }
        }
    }
}
