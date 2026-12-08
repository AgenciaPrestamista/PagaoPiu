package com.example.pagaopiu.service;

import com.example.pagaopiu.model.entity.Cuota;
import com.example.pagaopiu.model.entity.Prestamo;
import com.example.pagaopiu.model.enums.EstadoCuota;
import com.example.pagaopiu.model.enums.EstadoPrestamo;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Calcula la deuda viva de un préstamo (saldo de cuotas + mora) a una fecha.
 * No persiste nada salvo en {@link #consolidarMora}, que se usa justo antes de aplicar un pago.
 */
@Service
public class DeudaService {

    private final MoraCalculator moraCalculator;

    public DeudaService(@Value("${app.mora.tasa-diaria:0.01}") BigDecimal tasaDiaria) {
        this.moraCalculator = new MoraCalculator(tasaDiaria);
    }

    public BigDecimal getTasaDiaria() {
        return moraCalculator.getTasaDiaria();
    }

    /** Mora aún no pagada de la cuota a la fecha {@code hoy}, incluida la que no se ha consolidado. */
    public BigDecimal moraPendiente(Prestamo prestamo, Cuota cuota, LocalDate hoy) {
        if (cuota.getEstado() == EstadoCuota.PAGADA || prestamo.getEstado() == EstadoPrestamo.CANCELADO
                || prestamo.getEstado() == EstadoPrestamo.ANULADO) {
            return cero();
        }
        BigDecimal consolidada = nz(cuota.getMoraDevengada()).subtract(nz(cuota.getMoraPagada()));
        BigDecimal nueva = moraCalculator.devengar(cuota.getSaldoCuota(), cuota.getFechaVencimiento(),
                cuota.getMoraCalculadaHasta(), prestamo.getMoraSuspendidaHasta(), hoy);
        return consolidada.add(nueva);
    }

    /** Lleva la mora devengada hasta hoy al registro de la cuota, para aplicar un pago sobre montos firmes. */
    public void consolidarMora(Prestamo prestamo, Cuota cuota, LocalDate hoy) {
        if (cuota.getEstado() == EstadoCuota.PAGADA) {
            return;
        }
        BigDecimal nueva = moraCalculator.devengar(cuota.getSaldoCuota(), cuota.getFechaVencimiento(),
                cuota.getMoraCalculadaHasta(), prestamo.getMoraSuspendidaHasta(), hoy);
        cuota.setMoraDevengada(nz(cuota.getMoraDevengada()).add(nueva));
        if (cuota.getFechaVencimiento().isBefore(hoy)) {
            cuota.setMoraCalculadaHasta(hoy);
        }
    }

    public ResumenDeuda resumir(Prestamo prestamo, List<Cuota> cuotas, LocalDate hoy) {
        BigDecimal mora = cero();
        BigDecimal saldoVencido = cero();
        BigDecimal saldoTotal = cero();
        BigDecimal siguienteCuota = null;
        LocalDate proximoVencimiento = null;
        int cuotasVencidas = 0;

        for (Cuota c : cuotas) {
            if (c.getEstado() != EstadoCuota.PENDIENTE) continue;
            BigDecimal saldo = c.getSaldoCuota();
            mora = mora.add(moraPendiente(prestamo, c, hoy));
            saldoTotal = saldoTotal.add(saldo);
            if (c.getFechaVencimiento().isBefore(hoy)) {
                saldoVencido = saldoVencido.add(saldo);
                cuotasVencidas++;
            }
            if (siguienteCuota == null) {
                siguienteCuota = saldo;
                proximoVencimiento = c.getFechaVencimiento();
            }
        }
        BigDecimal paraSiguienteCuota = mora.add(siguienteCuota != null ? siguienteCuota : BigDecimal.ZERO);
        return new ResumenDeuda(mora, saldoVencido, saldoTotal, mora.add(saldoVencido),
                paraSiguienteCuota, mora.add(saldoTotal), proximoVencimiento, cuotasVencidas);
    }

    /**
     * @param mora               mora pendiente total
     * @param saldoVencido       monto de cuotas vencidas aún no pagado (sin mora)
     * @param saldoTotal         monto de todas las cuotas pendientes (sin mora)
     * @param montoParaAlDia     mora + saldo vencido: lo que el cliente debe pagar para dejar de ser moroso
     * @param montoSiguienteCuota mora + saldo de la cuota pendiente más antigua
     * @param montoCancelacion   mora + saldo total: cancela el préstamo
     */
    public record ResumenDeuda(BigDecimal mora, BigDecimal saldoVencido, BigDecimal saldoTotal,
                               BigDecimal montoParaAlDia, BigDecimal montoSiguienteCuota,
                               BigDecimal montoCancelacion, LocalDate proximoVencimiento, int cuotasVencidas) {
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private static BigDecimal cero() {
        return BigDecimal.ZERO.setScale(2);
    }
}
