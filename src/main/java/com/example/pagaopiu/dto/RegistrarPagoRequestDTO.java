package com.example.pagaopiu.dto;

import com.example.pagaopiu.model.enums.MedioPago;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Datos de un cobro. {@code monto} solo se usa en el abono libre; en el pago de cuota y en la
 * cancelación anticipada el monto lo calcula el sistema.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RegistrarPagoRequestDTO {

    @DecimalMin(value = "0.01", message = "El monto debe ser mayor a cero.")
    @Digits(integer = 10, fraction = 2, message = "El monto admite como máximo 2 decimales.")
    private BigDecimal monto;

    private MedioPago medioPago;

    @Size(max = 50, message = "El número de operación no puede superar los 50 caracteres.")
    private String numeroOperacion;

    /**
     * Opcional: deuda total (montoCancelacion) que el cajero vio al confirmar. Si la deuda real ya no coincide
     * (mora que creció, cobro duplicado por doble envío o reintento), el backend rechaza el cobro.
     */
    @Digits(integer = 10, fraction = 2, message = "La deuda esperada admite como máximo 2 decimales.")
    private BigDecimal deudaEsperada;
}
