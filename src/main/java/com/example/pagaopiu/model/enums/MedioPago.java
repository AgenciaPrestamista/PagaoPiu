package com.example.pagaopiu.model.enums;

public enum MedioPago {
    EFECTIVO,
    YAPE,
    TRANSFERENCIA;

    /** Los pagos electrónicos exigen el número de operación para poder conciliarlos. */
    public boolean requiereNumeroOperacion() {
        return this != EFECTIVO;
    }
}
