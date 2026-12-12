package com.example.pagaopiu.service.impl;

import com.example.pagaopiu.exception.NegocioException;
import com.example.pagaopiu.model.entity.CajaSucursal;
import com.example.pagaopiu.model.entity.Cuota;
import com.example.pagaopiu.model.entity.Pago;
import com.example.pagaopiu.model.entity.PagoDetalle;
import com.example.pagaopiu.model.entity.Prestamo;
import com.example.pagaopiu.model.entity.Sucursal;
import com.example.pagaopiu.model.entity.Usuario;
import com.example.pagaopiu.model.enums.EstadoCuota;
import com.example.pagaopiu.model.enums.EstadoPrestamo;
import com.example.pagaopiu.model.enums.MedioPago;
import com.example.pagaopiu.model.enums.TipoPago;
import com.example.pagaopiu.repository.CajaSucursalRepository;
import com.example.pagaopiu.repository.CuotaRepository;
import com.example.pagaopiu.repository.PagoDetalleRepository;
import com.example.pagaopiu.repository.PagoRepository;
import com.example.pagaopiu.repository.PrestamoRepository;
import com.example.pagaopiu.repository.UsuarioRepository;
import com.example.pagaopiu.service.DeudaService;
import com.example.pagaopiu.service.EstadoService;
import com.example.pagaopiu.service.MoraCalculator;
import com.example.pagaopiu.service.PagoService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PagoServiceImpl implements PagoService {

    private final PrestamoRepository prestamoRepository;
    private final CuotaRepository cuotaRepository;
    private final PagoRepository pagoRepository;
    private final PagoDetalleRepository pagoDetalleRepository;
    private final UsuarioRepository usuarioRepository;
    private final Clock clock;
    private final EstadoService estadoService;
    private final DeudaService deudaService;
    private final CajaSucursalRepository cajaSucursalRepository;

    public PagoServiceImpl(
            PrestamoRepository prestamoRepository,
            CuotaRepository cuotaRepository,
            PagoRepository pagoRepository,
            PagoDetalleRepository pagoDetalleRepository,
            UsuarioRepository usuarioRepository,
            Clock clock,
            EstadoService estadoService,
            DeudaService deudaService,
            CajaSucursalRepository cajaSucursalRepository) {
        this.cajaSucursalRepository = cajaSucursalRepository;
        this.prestamoRepository = prestamoRepository;
        this.cuotaRepository = cuotaRepository;
        this.pagoRepository = pagoRepository;
        this.pagoDetalleRepository = pagoDetalleRepository;
        this.usuarioRepository = usuarioRepository;
        this.clock = clock;
        this.estadoService = estadoService;
        this.deudaService = deudaService;
    }

    @Override
    @Transactional
    public Pago pagarSiguienteCuota(Long prestamoId, String usernameAsesor) {
        return pagarSiguienteCuota(prestamoId, MedioPago.EFECTIVO, null, usernameAsesor, null);
    }

    @Override
    @Transactional
    public Pago pagarSiguienteCuota(Long prestamoId, MedioPago medioPago, String numeroOperacion, String usernameAsesor,
                                    BigDecimal deudaEsperada) {
        Prestamo prestamo = bloquearPrestamoCobrable(prestamoId);
        LocalDate hoy = LocalDate.now(clock);
        List<Cuota> pendientes = cuotasPendientes(prestamoId, "El préstamo no tiene cuotas pendientes de pago.");
        DeudaService.ResumenDeuda resumen = deudaService.resumir(prestamo, pendientes, hoy);
        validarDeudaEsperada(resumen, deudaEsperada);
        // R10: la mora pendiente se cobra primero; luego el saldo de la cuota más antigua
        BigDecimal monto = resumen.montoSiguienteCuota();
        // Aunque cubra mora de otras cuotas vencidas, es el cobro de una cuota completa
        return aplicarPago(prestamo, pendientes, monto, medioPago, numeroOperacion, usernameAsesor, hoy, TipoPago.CUOTA);
    }

    @Override
    @Transactional
    public Pago cancelarAnticipado(Long prestamoId, String usernameAsesor) {
        return cancelarAnticipado(prestamoId, MedioPago.EFECTIVO, null, usernameAsesor, null);
    }

    @Override
    @Transactional
    public Pago cancelarAnticipado(Long prestamoId, MedioPago medioPago, String numeroOperacion, String usernameAsesor,
                                   BigDecimal deudaEsperada) {
        Prestamo prestamo = bloquearPrestamoCobrable(prestamoId);
        LocalDate hoy = LocalDate.now(clock);
        List<Cuota> pendientes = cuotasPendientes(prestamoId, "El préstamo no tiene cuotas pendientes para cancelar.");
        DeudaService.ResumenDeuda resumen = deudaService.resumir(prestamo, pendientes, hoy);
        validarDeudaEsperada(resumen, deudaEsperada);
        // R12: saldo de todas las cuotas pendientes más la mora
        BigDecimal monto = resumen.montoCancelacion();
        return aplicarPago(prestamo, pendientes, monto, medioPago, numeroOperacion, usernameAsesor, hoy,
                TipoPago.CANCELACION_ANTICIPADA);
    }

    @Override
    @Transactional
    public Pago registrarPago(Long prestamoId, BigDecimal monto, MedioPago medioPago, String numeroOperacion,
                              String usernameAsesor) {
        return registrarPago(prestamoId, monto, medioPago, numeroOperacion, usernameAsesor, null);
    }

    @Override
    @Transactional
    public Pago registrarPago(Long prestamoId, BigDecimal monto, MedioPago medioPago, String numeroOperacion,
                              String usernameAsesor, BigDecimal deudaEsperada) {
        if (monto == null || monto.signum() <= 0) {
            throw new NegocioException("El monto a pagar debe ser mayor a cero.");
        }
        if (monto.stripTrailingZeros().scale() > 2) {
            throw new NegocioException("El monto a pagar admite como máximo 2 decimales.");
        }
        Prestamo prestamo = bloquearPrestamoCobrable(prestamoId);
        LocalDate hoy = LocalDate.now(clock);
        List<Cuota> pendientes = cuotasPendientes(prestamoId, "El préstamo no tiene cuotas pendientes de pago.");
        if (deudaEsperada != null) {
            validarDeudaEsperada(deudaService.resumir(prestamo, pendientes, hoy), deudaEsperada);
        }
        return aplicarPago(prestamo, pendientes, monto.setScale(2, RoundingMode.UNNECESSARY), medioPago,
                numeroOperacion, usernameAsesor, hoy, null);
    }

    /**
     * Aplica un monto al préstamo: primero la mora de las cuotas (de la más antigua a la más nueva)
     * y luego el saldo de las cuotas en orden. Dentro de cada cuota se cubre primero el interés.
     * Si después del pago queda deuda vencida, la mora se congela hasta fin de mes.
     */
    private Pago aplicarPago(Prestamo prestamo, List<Cuota> pendientes, BigDecimal monto, MedioPago medioPago,
                             String numeroOperacion, String usernameAsesor, LocalDate hoy, TipoPago tipoForzado) {
        MedioPago medio = medioPago != null ? medioPago : MedioPago.EFECTIVO;
        String operacion = numeroOperacion != null && !numeroOperacion.isBlank() ? numeroOperacion.trim() : null;
        if (medio.requiereNumeroOperacion() && operacion == null) {
            throw new NegocioException("Para pagos por " + medio.name() + " debe indicar el número de operación.");
        }
        if (operacion != null && operacion.length() > 50) {
            throw new NegocioException("El número de operación no puede superar los 50 caracteres.");
        }

        Usuario asesor = usuarioRepository.findByUsername(usernameAsesor)
                .orElseThrow(() -> new NegocioException("Usuario asesor no encontrado: " + usernameAsesor));
        // R11: la sucursal del cobro es la del asesor autenticado
        Sucursal sucursalCobro = asesor.getSucursal();
        if (sucursalCobro == null) {
            throw new NegocioException("El asesor autenticado no tiene una sucursal asignada.");
        }
        // Tras el cierre, el total cobrado del día ya quedó congelado: un cobro posterior descuadraría el cierre
        boolean cajaCerrada = cajaSucursalRepository.findBySucursalIdAndFecha(sucursalCobro.getId(), hoy)
                .map(CajaSucursal::isCerrada)
                .orElse(false);
        if (cajaCerrada) {
            throw new NegocioException("La caja de la sucursal ya fue cerrada hoy; no se pueden registrar más cobros.");
        }

        for (Cuota c : pendientes) {
            deudaService.consolidarMora(prestamo, c, hoy);
        }
        BigDecimal deudaTotal = BigDecimal.ZERO;
        for (Cuota c : pendientes) {
            deudaTotal = deudaTotal.add(moraPorPagar(c)).add(c.getSaldoCuota());
        }
        if (monto.compareTo(deudaTotal) > 0) {
            throw new NegocioException("El monto S/ " + monto + " excede la deuda total del préstamo (S/ "
                    + deudaTotal.setScale(2, RoundingMode.HALF_UP) + ").");
        }

        List<Aplicacion> aplicaciones = new ArrayList<>();
        for (Cuota c : pendientes) {
            aplicaciones.add(new Aplicacion(c));
        }
        BigDecimal restante = monto;
        BigDecimal totalMora = BigDecimal.ZERO;

        // 1) Mora
        for (Aplicacion a : aplicaciones) {
            if (restante.signum() <= 0) break;
            BigDecimal aplicado = restante.min(moraPorPagar(a.cuota));
            if (aplicado.signum() > 0) {
                a.cuota.setMoraPagada(a.cuota.getMoraPagada().add(aplicado));
                a.mora = aplicado;
                totalMora = totalMora.add(aplicado);
                restante = restante.subtract(aplicado);
            }
        }
        // 2) Cuotas en orden: interés y luego capital
        for (Aplicacion a : aplicaciones) {
            if (restante.signum() <= 0) break;
            Cuota c = a.cuota;
            BigDecimal aplicado = restante.min(c.getSaldoCuota());
            if (aplicado.signum() <= 0) continue;
            BigDecimal pagadoAntes = c.getMontoPagado();
            BigDecimal pagadoDespues = pagadoAntes.add(aplicado);
            BigDecimal interesAntes = pagadoAntes.min(c.getInteres());
            BigDecimal interesDespues = pagadoDespues.min(c.getInteres());
            a.interes = interesDespues.subtract(interesAntes);
            a.capital = aplicado.subtract(a.interes);
            c.setMontoPagado(pagadoDespues);
            restante = restante.subtract(aplicado);
        }

        boolean quedaParcial = false;
        boolean algunaCompleta = false;
        for (Aplicacion a : aplicaciones) {
            if (!a.tocada()) continue;
            if (a.cuota.getSaldoCuota().signum() == 0 && moraPorPagar(a.cuota).signum() == 0) {
                algunaCompleta = true;
            } else {
                quedaParcial = true;
            }
        }
        TipoPago tipo = tipoForzado != null ? tipoForzado
                : (algunaCompleta && !quedaParcial ? TipoPago.CUOTA : TipoPago.ABONO_PARCIAL);

        Pago.PagoBuilder pagoBuilder = Pago.builder()
                .prestamo(prestamo)
                .sucursal(sucursalCobro)
                .usuario(asesor)
                .fechaPago(hoy)
                .monto(monto)
                .montoMora(totalMora)
                .medioPago(medio)
                .numeroOperacion(operacion)
                .tipo(tipo);
        generarComprobante(prestamo, pagoBuilder);
        Pago pago = pagoRepository.save(pagoBuilder.build());

        List<PagoDetalle> detalles = new ArrayList<>();
        for (Aplicacion a : aplicaciones) {
            Cuota c = a.cuota;
            if (c.getSaldoCuota().signum() == 0 && moraPorPagar(c).signum() == 0) {
                c.setEstado(EstadoCuota.PAGADA);
                c.setPago(pago);
                c.setFechaPagoTotal(hoy);
            }
            if (a.tocada()) {
                detalles.add(PagoDetalle.builder()
                        .pago(pago).cuota(c)
                        .montoMora(a.mora).montoInteres(a.interes).montoCapital(a.capital)
                        .build());
            }
        }
        cuotaRepository.saveAll(pendientes);
        pagoDetalleRepository.saveAll(detalles);
        pago.setSaldoRestante(capitalPendiente(pendientes));
        pagoRepository.save(pago);

        boolean quedanPendientes = pendientes.stream().anyMatch(c -> c.getEstado() == EstadoCuota.PENDIENTE);
        if (!quedanPendientes) {
            prestamo.setEstado(EstadoPrestamo.CANCELADO);
            prestamo.setFechaCancelacion(hoy);
            prestamo.setMoraSuspendidaHasta(null);
            prestamoRepository.save(prestamo);
        } else {
            // Amortizó una parte pero sigue con deuda vencida: la mora no corre el resto del mes
            boolean quedaDeudaVencida = pendientes.stream().anyMatch(c -> c.getEstado() == EstadoCuota.PENDIENTE
                    && c.getFechaVencimiento().isBefore(hoy));
            // Si quedó al día, la suspensión deja de aplicar: las cuotas que venzan después generan mora normal
            prestamo.setMoraSuspendidaHasta(quedaDeudaVencida ? MoraCalculator.finDeMes(hoy) : null);
            prestamoRepository.save(prestamo);
            estadoService.recalcularPrestamo(prestamo);
        }
        estadoService.recalcularCliente(prestamo.getCliente());

        return pagoRepository.findById(pago.getId()).orElse(pago);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Pago> obtenerPagosPorPrestamoId(Long prestamoId) {
        List<Pago> pagos = pagoRepository.findByPrestamoId(prestamoId);
        for (Pago p : pagos) {
            inicializar(p);
        }
        return pagos;
    }

    @Override
    @Transactional(readOnly = true)
    public Pago obtenerPagoPorId(Long id) {
        Pago pago = pagoRepository.findById(id)
                .orElseThrow(() -> new NegocioException("Pago no encontrado con id: " + id));
        inicializar(pago);
        return pago;
    }

    private Prestamo bloquearPrestamoCobrable(Long prestamoId) {
        // Bloqueo pesimista sobre el préstamo: evita cobros concurrentes de la misma deuda
        Prestamo prestamo = prestamoRepository.findByIdWithLock(prestamoId)
                .orElseThrow(() -> new NegocioException("Préstamo no encontrado con id: " + prestamoId));
        switch (prestamo.getEstado()) {
            case CANCELADO -> throw new NegocioException("El préstamo ya se encuentra cancelado.");
            case EN_ESPERA -> throw new NegocioException(
                    "El préstamo se encuentra en espera y aún no ha sido activado con su contrato firmado.");
            case ANULADO -> throw new NegocioException("El préstamo se encuentra anulado y no admite pagos.");
            case EXTRAJUDICIAL -> throw new NegocioException(
                    "El préstamo se encuentra en estado EXTRAJUDICIAL y no admite pagos.");
            default -> { }
        }
        return prestamo;
    }

    private static void validarDeudaEsperada(DeudaService.ResumenDeuda resumen, BigDecimal deudaEsperada) {
        if (deudaEsperada != null && resumen.montoCancelacion().compareTo(deudaEsperada) != 0) {
            throw new NegocioException("La deuda del préstamo cambió desde que se cargó la pantalla (ahora S/ "
                    + resumen.montoCancelacion().setScale(2, RoundingMode.HALF_UP)
                    + "). Actualice los datos y confirme de nuevo el cobro.");
        }
    }

    private List<Cuota> cuotasPendientes(Long prestamoId, String mensajeSiVacio) {
        List<Cuota> pendientes = cuotaRepository.findByPrestamoIdAndEstadoOrderByNumeroAsc(prestamoId, EstadoCuota.PENDIENTE);
        if (pendientes.isEmpty()) {
            throw new NegocioException(mensajeSiVacio);
        }
        return pendientes;
    }

    /** Capital aún no amortizado: dentro de cada cuota lo pagado cubre primero el interés. */
    private static BigDecimal capitalPendiente(List<Cuota> cuotas) {
        BigDecimal total = BigDecimal.ZERO;
        for (Cuota c : cuotas) {
            if (c.getEstado() == EstadoCuota.PAGADA) continue;
            BigDecimal capitalPagado = c.getMontoPagado().subtract(c.getInteres()).max(BigDecimal.ZERO);
            total = total.add(c.getCapital().subtract(capitalPagado));
        }
        return total;
    }

    private static BigDecimal moraPorPagar(Cuota c) {
        return c.getMoraDevengada().subtract(c.getMoraPagada());
    }

    private static void inicializar(Pago p) {
        if (p.getPrestamo() != null && p.getPrestamo().getCliente() != null) {
            Hibernate.initialize(p.getPrestamo().getCliente());
        }
        if (p.getSucursal() != null) Hibernate.initialize(p.getSucursal());
        if (p.getUsuario() != null) Hibernate.initialize(p.getUsuario());
    }

    private void generarComprobante(Prestamo prestamo, Pago.PagoBuilder builder) {
        String dni = (prestamo.getCliente() != null && prestamo.getCliente().getDni() != null)
                ? prestamo.getCliente().getDni().trim()
                : "";
        boolean esEmpresa = dni.length() == 11;
        String tipo = esEmpresa ? "FACTURA" : "BOLETA";
        // Sin respaldo con la hora: un número inventado puede repetirse, y tras un error SQL la transacción
        // de PostgreSQL ya está abortada. Si la secuencia falla, el cobro debe fallar con ese error.
        Long seq = esEmpresa ? pagoRepository.getNextFacturaSequence() : pagoRepository.getNextBoletaSequence();
        if (seq == null) {
            throw new IllegalStateException("La secuencia de comprobantes no devolvió un número.");
        }
        String numeroComprobante = String.format(esEmpresa ? "F001-%06d" : "B001-%06d", seq);
        builder.tipoComprobante(tipo).numeroComprobante(numeroComprobante);
    }

    /** Lo que un pago aplicó sobre una cuota. */
    private static final class Aplicacion {
        private final Cuota cuota;
        private BigDecimal mora = BigDecimal.ZERO;
        private BigDecimal interes = BigDecimal.ZERO;
        private BigDecimal capital = BigDecimal.ZERO;

        private Aplicacion(Cuota cuota) {
            this.cuota = cuota;
        }

        private boolean tocada() {
            return mora.signum() > 0 || interes.signum() > 0 || capital.signum() > 0;
        }
    }
}
