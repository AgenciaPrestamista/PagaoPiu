package com.example.pagaopiu.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PrestamoResponseDTO {
    private Long id;
    private String clienteDni;
    private String clienteNombre;
    private String clienteEstado;
    private Long sucursalId;
    private String sucursalNombre;
    private String asesorNombre;
    private LocalDate fechaPrestamo;
    private BigDecimal capital;
    private Integer plazoMeses;
    private BigDecimal tea;
    private BigDecimal tem;
    private BigDecimal cuotaFija;
    private String estado;
    private LocalDate fechaCancelacion;
    private String numeroContrato;
    private Boolean impreso;
    private boolean tieneContratoFirmado;
    private String contratoNombreOriginal;
    private BigDecimal saldoPendiente;
    private Integer cuotasTotales;
    private Integer cuotasPagadas;
    private List<CuotaResponseDTO> cuotas;

    // ── Deuda viva y semáforo (calculados a la fecha de consulta) ──
    /** ROJO (moroso), AMARILLO (vence hoy), VERDE (vence esta semana), NEGRO (pagado), NINGUNO. */
    private String semaforo;
    private BigDecimal moraPendiente;
    private BigDecimal deudaVencida;
    /** Mora + cuotas vencidas: lo que debe pagar para ponerse al día. */
    private BigDecimal montoParaAlDia;
    /** Mora + saldo de la siguiente cuota pendiente. */
    private BigDecimal montoSiguienteCuota;
    /** Mora + saldo de todas las cuotas pendientes. */
    private BigDecimal montoCancelacion;
    private LocalDate proximoVencimiento;
    private Integer cuotasVencidas;
    private BigDecimal tasaMoraDiaria;
    /** Fecha hasta la que la mora está congelada por un abono (null si no aplica). */
    private LocalDate moraSuspendidaHasta;
}
