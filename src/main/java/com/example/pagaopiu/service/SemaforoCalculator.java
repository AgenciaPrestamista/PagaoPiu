package com.example.pagaopiu.service;

import com.example.pagaopiu.model.entity.Cuota;
import com.example.pagaopiu.model.enums.EstadoCuota;
import com.example.pagaopiu.model.enums.Semaforo;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

/**
 * Determina el color del préstamo en la cartera a partir de sus cuotas.
 * La semana es la semana calendario: de lunes a domingo.
 */
public class SemaforoCalculator {

    public Semaforo calcular(List<Cuota> cuotas, LocalDate hoy) {
        if (cuotas == null || cuotas.isEmpty()) {
            return Semaforo.NINGUNO;
        }
        LocalDate inicioSemana = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate finSemana = hoy.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
        YearMonth mesActual = YearMonth.from(hoy);

        boolean vencida = false;
        boolean venceHoy = false;
        boolean venceEstaSemana = false;
        boolean pagadaReciente = false;

        for (Cuota c : cuotas) {
            LocalDate venc = c.getFechaVencimiento();
            if (venc == null) continue;
            if (c.getEstado() == EstadoCuota.PENDIENTE) {
                if (venc.isBefore(hoy)) vencida = true;
                else if (venc.isEqual(hoy)) venceHoy = true;
                else if (!venc.isAfter(finSemana)) venceEstaSemana = true;
            } else if (c.getEstado() == EstadoCuota.PAGADA) {
                boolean venciaEstaSemana = !venc.isBefore(inicioSemana) && !venc.isAfter(finSemana);
                LocalDate fechaPago = c.getFechaPagoTotal();
                boolean pagadaEsteMes = fechaPago != null && YearMonth.from(fechaPago).equals(mesActual)
                        && !venc.isAfter(finSemana);
                if (venciaEstaSemana || pagadaEsteMes) pagadaReciente = true;
            }
        }

        if (vencida) return Semaforo.ROJO;
        if (venceHoy) return Semaforo.AMARILLO;
        if (venceEstaSemana) return Semaforo.VERDE;
        if (pagadaReciente) return Semaforo.NEGRO;
        return Semaforo.NINGUNO;
    }
}
