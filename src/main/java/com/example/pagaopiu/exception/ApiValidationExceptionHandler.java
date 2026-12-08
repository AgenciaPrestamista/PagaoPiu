package com.example.pagaopiu.exception;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Errores de validación y de formato de los controladores REST, con el mismo cuerpo {"error": ...}
 * que usa {@link GlobalExceptionHandler}. Acotado al paquete REST para no alterar las vistas Thymeleaf.
 */
@RestControllerAdvice(basePackages = "com.example.pagaopiu.controller.rest")
public class ApiValidationExceptionHandler {

    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> manejarValidacion(org.springframework.web.bind.MethodArgumentNotValidException ex) {
        String mensaje = ex.getBindingResult().getFieldErrors().stream()
                .map(org.springframework.validation.FieldError::getDefaultMessage)
                .findFirst()
                .orElse("Datos inválidos.");
        return ResponseEntity.badRequest().body(Map.of("error", mensaje));
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> manejarCuerpoInvalido(org.springframework.http.converter.HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(Map.of("error",
                "La solicitud tiene un formato inválido. Verifique el monto y el medio de pago (EFECTIVO, YAPE o TRANSFERENCIA)."));
    }
}
