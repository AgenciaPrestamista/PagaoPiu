package com.example.pagaopiu.model.enums;

/**
 * Color con el que se muestra un préstamo en la cartera.
 * Prioridad: ROJO (moroso) > AMARILLO (vence hoy) > VERDE (vence esta semana) > NEGRO (pagado) > NINGUNO.
 */
public enum Semaforo {
    ROJO,
    AMARILLO,
    VERDE,
    NEGRO,
    NINGUNO
}
