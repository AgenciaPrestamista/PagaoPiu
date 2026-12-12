package com.example.pagaopiu.service;

import com.example.pagaopiu.model.entity.Pago;
import com.example.pagaopiu.model.enums.MedioPago;
import java.math.BigDecimal;
import java.util.List;

public interface PagoService {

    /**
     * R10: Paga la mora pendiente más el saldo de la cuota PENDIENTE más antigua, en efectivo.
     * R11: La sucursal del pago se toma del asesor autenticado.
     * Si es la última cuota pendiente, el préstamo pasa a CANCELADO.
     */
    Pago pagarSiguienteCuota(Long prestamoId, String usernameAsesor);

    /**
     * Igual que {@link #pagarSiguienteCuota(Long, String)} indicando el medio de pago.
     *
     * {@code deudaEsperada} (opcional) es la deuda total (mora + saldo de cuotas) que el cajero vio en pantalla.
     * Si ya no coincide con la deuda real, el cobro se rechaza: así no se cobra un monto distinto al confirmado
     * (la mora creció) ni se cobra dos veces por un doble envío o un reintento tras un corte de red.
     */
    Pago pagarSiguienteCuota(Long prestamoId, MedioPago medioPago, String numeroOperacion, String usernameAsesor,
                             BigDecimal deudaEsperada);

    /**
     * R12: Cancela anticipadamente el préstamo pagando el saldo de todas las cuotas pendientes más la mora.
     * Todas las cuotas pasan a PAGADA y el préstamo a CANCELADO.
     */
    Pago cancelarAnticipado(Long prestamoId, String usernameAsesor);

    /** Igual que {@link #cancelarAnticipado(Long, String)} indicando el medio de pago y la deuda esperada (opcional). */
    Pago cancelarAnticipado(Long prestamoId, MedioPago medioPago, String numeroOperacion, String usernameAsesor,
                            BigDecimal deudaEsperada);

    /**
     * Registra un pago por un monto libre (abono parcial o total). Se aplica primero a la mora y luego
     * a las cuotas en orden. Si queda deuda vencida, la mora se congela hasta fin de mes.
     * Yape y transferencia exigen número de operación.
     */
    Pago registrarPago(Long prestamoId, BigDecimal monto, MedioPago medioPago, String numeroOperacion, String usernameAsesor);

    /** Igual que {@link #registrarPago} con la deuda esperada (opcional), como en {@link #pagarSiguienteCuota}. */
    Pago registrarPago(Long prestamoId, BigDecimal monto, MedioPago medioPago, String numeroOperacion, String usernameAsesor,
                       BigDecimal deudaEsperada);

    /**
     * Obtiene el listado de pagos registrados para un préstamo.
     */
    List<Pago> obtenerPagosPorPrestamoId(Long prestamoId);

    /**
     * Obtiene un pago por su ID con sus relaciones cargadas.
     */
    Pago obtenerPagoPorId(Long id);
}
