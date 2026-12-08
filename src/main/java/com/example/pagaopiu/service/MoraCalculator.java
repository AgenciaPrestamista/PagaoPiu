package com.example.pagaopiu.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;

/**
 * Cálculo de la mora moratoria: interés simple diario sobre el monto de cuota vencida pendiente.
 *
 * Reglas:
 * - Cada día posterior al vencimiento genera saldoVencido × tasaDiaria.
 * - Solo se devengan los días posteriores a {@code calculadaHasta} (lo anterior ya fue consolidado).
 * - Si el cliente amortizó una parte de la deuda, la mora se congela hasta {@code suspendidaHasta}
 *   (fin del mes del abono) y vuelve a correr desde el día 1 del mes siguiente sobre el saldo.
 */
public class MoraCalculator {

    public static final BigDecimal TASA_DIARIA_DEFECTO = new BigDecimal("0.01");

    private final BigDecimal tasaDiaria;

    public MoraCalculator(BigDecimal tasaDiaria) {
        this.tasaDiaria = tasaDiaria != null ? tasaDiaria : TASA_DIARIA_DEFECTO;
    }

    public BigDecimal getTasaDiaria() {
        return tasaDiaria;
    }

    /**
     * Mora generada por los días en (inicio, hoy], donde inicio es la fecha más tardía entre
     * el vencimiento, la última fecha ya calculada y el fin del periodo de suspensión.
     */
    public BigDecimal devengar(BigDecimal saldoVencido, LocalDate fechaVencimiento,
                               LocalDate calculadaHasta, LocalDate suspendidaHasta, LocalDate hoy) {
        if (saldoVencido == null || saldoVencido.signum() <= 0 || fechaVencimiento == null || hoy == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        LocalDate inicio = maximo(fechaVencimiento, maximo(calculadaHasta, suspendidaHasta));
        long dias = ChronoUnit.DAYS.between(inicio, hoy);
        if (dias <= 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return saldoVencido.multiply(tasaDiaria)
                .multiply(BigDecimal.valueOf(dias))
                .setScale(2, RoundingMode.HALF_UP);
    }

    public static LocalDate finDeMes(LocalDate fecha) {
        return fecha.with(TemporalAdjusters.lastDayOfMonth());
    }

    private static LocalDate maximo(LocalDate a, LocalDate b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isAfter(b) ? a : b;
    }
}
