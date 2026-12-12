package com.example.pagaopiu.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class LoginController {

    /** Con DEMO_USERS_ENABLED=false no se publican las credenciales demo en la pantalla de login. */
    @Value("${app.demo.usuarios-habilitados:true}")
    private boolean usuariosDemoHabilitados;

    @GetMapping("/login")
    public String login(Model model) {
        model.addAttribute("mostrarUsuariosDemo", usuariosDemoHabilitados);
        return "login";
    }
}
