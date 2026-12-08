package com.example.pagaopiu.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Cuánto de un pago se aplicó a la mora y a la cuota de una cuota concreta. */
@Entity
@Table(name = "pago_detalle")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PagoDetalle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pago_id", nullable = false)
    private Pago pago;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cuota_id", nullable = false)
    private Cuota cuota;

    /** Parte aplicada al interés de la cuota (el abono cubre primero el interés y luego el capital). */
    @Column(name = "monto_interes", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal montoInteres = BigDecimal.ZERO;

    @Column(name = "monto_capital", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal montoCapital = BigDecimal.ZERO;

    public BigDecimal getMontoCuota() {
        return montoInteres.add(montoCapital);
    }

    @Column(name = "monto_mora", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal montoMora = BigDecimal.ZERO;
}
