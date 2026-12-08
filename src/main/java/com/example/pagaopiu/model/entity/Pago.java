package com.example.pagaopiu.model.entity;

import com.example.pagaopiu.model.enums.TipoPago;
import com.example.pagaopiu.model.enums.MedioPago;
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
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "pago")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Pago {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "prestamo_id", nullable = false)
    private Prestamo prestamo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sucursal_id", nullable = false)
    private Sucursal sucursal;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "fecha_pago", nullable = false)
    private LocalDate fechaPago;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal monto;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TipoPago tipo;

    @Column(name = "numero_comprobante", length = 30, unique = true)
    private String numeroComprobante;

    @Column(name = "tipo_comprobante", length = 20)
    private String tipoComprobante;

    @Enumerated(EnumType.STRING)
    @Column(name = "medio_pago", nullable = false, length = 20)
    @Builder.Default
    private MedioPago medioPago = MedioPago.EFECTIVO;

    @Column(name = "numero_operacion", length = 50)
    private String numeroOperacion;

    /** Parte del pago aplicada a mora. */
    @Column(name = "monto_mora", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal montoMora = BigDecimal.ZERO;

    /** Capital pendiente del préstamo inmediatamente después de este pago (para el comprobante). */
    @Column(name = "saldo_restante", precision = 12, scale = 2)
    private BigDecimal saldoRestante;
}
