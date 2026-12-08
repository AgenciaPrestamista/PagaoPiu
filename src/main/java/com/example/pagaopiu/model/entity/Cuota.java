package com.example.pagaopiu.model.entity;

import com.example.pagaopiu.model.enums.EstadoCuota;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
    name = "cuota",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_prestamo_numero", columnNames = {"prestamo_id", "numero"})
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Cuota {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prestamo_id", nullable = false)
    private Prestamo prestamo;

    @Column(nullable = false)
    private Integer numero;

    @Column(name = "fecha_vencimiento", nullable = false)
    private LocalDate fechaVencimiento;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal capital;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal interes;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal monto;

    @Column(name = "saldo_capital", nullable = false, precision = 12, scale = 2)
    private BigDecimal saldoCapital;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private EstadoCuota estado = EstadoCuota.PENDIENTE;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pago_id")
    private Pago pago;

    /** Parte de la cuota (capital + interés) ya amortizada. */
    @Column(name = "monto_pagado", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal montoPagado = BigDecimal.ZERO;

    /** Mora consolidada hasta {@link #moraCalculadaHasta}. */
    @Column(name = "mora_devengada", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal moraDevengada = BigDecimal.ZERO;

    @Column(name = "mora_pagada", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal moraPagada = BigDecimal.ZERO;

    @Column(name = "mora_calculada_hasta")
    private LocalDate moraCalculadaHasta;

    @Column(name = "fecha_pago_total")
    private LocalDate fechaPagoTotal;

    /** Monto de la cuota (sin mora) que aún falta pagar. */
    public BigDecimal getSaldoCuota() {
        BigDecimal pagado = montoPagado != null ? montoPagado : BigDecimal.ZERO;
        return monto != null ? monto.subtract(pagado) : BigDecimal.ZERO;
    }
}
