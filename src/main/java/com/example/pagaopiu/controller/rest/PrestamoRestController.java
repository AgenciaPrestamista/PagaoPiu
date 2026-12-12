package com.example.pagaopiu.controller.rest;

import com.example.pagaopiu.dto.CuotaDetalle;
import com.example.pagaopiu.dto.CuotaResponseDTO;
import com.example.pagaopiu.dto.PrestamoResponseDTO;
import com.example.pagaopiu.exception.NegocioException;
import com.example.pagaopiu.model.entity.Cuota;
import com.example.pagaopiu.model.entity.Prestamo;
import com.example.pagaopiu.model.enums.EstadoPrestamo;
import com.example.pagaopiu.model.enums.Semaforo;
import com.example.pagaopiu.security.UsuarioPrincipal;
import com.example.pagaopiu.service.CarteraService;
import com.example.pagaopiu.service.CronogramaCalculator;
import com.example.pagaopiu.service.DeudaService;
import com.example.pagaopiu.service.SemaforoCalculator;
import com.example.pagaopiu.service.PrestamoService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/prestamo")
public class PrestamoRestController {

    private final PrestamoService prestamoService;
    private final Clock clock;
    private final CronogramaCalculator cronogramaCalculator = new CronogramaCalculator();
    private final SemaforoCalculator semaforoCalculator = new SemaforoCalculator();
    private final DeudaService deudaService;
    private final CarteraService carteraService;

    @Value("${app.prestamo.monto-minimo:1}")
    private BigDecimal montoMinimo = new BigDecimal("1.00");

    @Value("${app.prestamo.monto-maximo:10000}")
    private BigDecimal montoMaximo = new BigDecimal("10000.00");

    public PrestamoRestController(PrestamoService prestamoService, Clock clock,
                                  DeudaService deudaService, CarteraService carteraService) {
        this.prestamoService = prestamoService;
        this.clock = clock;
        this.deudaService = deudaService;
        this.carteraService = carteraService;
    }

    /**
     * Cartera del asesor. Sin parámetros: préstamos de su sucursal MOROSOS o VIGENTES con cuota en el mes actual.
     * Con {@code documento}, {@code estado} o {@code todasSucursales=true} amplía la búsqueda.
     */
    @GetMapping("/cartera")
    public ResponseEntity<List<PrestamoResponseDTO>> cartera(
            @RequestParam(value = "documento", required = false) String documento,
            @RequestParam(value = "estado", required = false) String estado,
            @RequestParam(value = "todasSucursales", defaultValue = "false") boolean todasSucursales,
            @AuthenticationPrincipal UsuarioPrincipal principal) {
        Long sucursalId = principal.getSucursal() != null ? principal.getSucursal().getId() : null;
        List<PrestamoResponseDTO> dtos = carteraService.listar(sucursalId, documento, estado, todasSucursales).stream()
                .map(p -> mapToDTO(p, prestamoService.obtenerCuotasPorPrestamoId(p.getId())))
                .toList();
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/{id}")
    public ResponseEntity<PrestamoResponseDTO> obtenerPorId(@PathVariable("id") Long id) {
        Prestamo prestamo = prestamoService.obtenerPrestamoPorId(id);
        List<Cuota> cuotas = prestamoService.obtenerCuotasPorPrestamoId(id);
        return ResponseEntity.ok(mapToDTO(prestamo, cuotas));
    }

    @GetMapping("/cliente/{dni}")
    public ResponseEntity<List<PrestamoResponseDTO>> listarPorClienteDni(@PathVariable("dni") String dni) {
        List<Prestamo> prestamos = prestamoService.obtenerPrestamosPorClienteDni(dni);
        List<PrestamoResponseDTO> dtos = prestamos.stream()
                .map(p -> mapToDTO(p, prestamoService.obtenerCuotasPorPrestamoId(p.getId())))
                .toList();
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/recientes")
    public ResponseEntity<List<PrestamoResponseDTO>> listarRecientes(
            @RequestParam(value = "sucursalId", required = false) Long sucursalId,
            @RequestParam(value = "estado", required = false) String estado) {
        List<Prestamo> prestamos = prestamoService.listarPrestamosRecientes();
        if (sucursalId != null) {
            prestamos = prestamos.stream()
                    .filter(p -> p.getSucursal() != null && sucursalId.equals(p.getSucursal().getId()))
                    .toList();
        }
        if (estado != null && !estado.isBlank()) {
            prestamos = prestamos.stream()
                    .filter(p -> p.getEstado() != null && p.getEstado().name().equalsIgnoreCase(estado.trim()))
                    .toList();
        }
        List<PrestamoResponseDTO> dtos = prestamos.stream()
                .map(p -> mapToDTO(p, prestamoService.obtenerCuotasPorPrestamoId(p.getId())))
                .toList();
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/simular")
    public ResponseEntity<List<CuotaDetalle>> simular(
            @RequestParam("capital") BigDecimal capital,
            @RequestParam("plazoMeses") int plazoMeses,
            @RequestParam(value = "fechaPrestamo", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaPrestamo) {
        // Mismas reglas que el registro: plazo 0 dividiría por cero y uno enorme consumiría CPU y memoria
        if (plazoMeses < 1 || plazoMeses > 60) {
            throw new NegocioException("El plazo debe estar entre 1 y 60 meses.");
        }
        if (capital == null || capital.compareTo(montoMinimo) < 0 || capital.compareTo(montoMaximo) > 0) {
            throw new NegocioException(String.format("El monto debe estar entre S/ %.2f y S/ %.2f.", montoMinimo, montoMaximo));
        }
        if (fechaPrestamo == null) {
            fechaPrestamo = LocalDate.now(clock);
        }
        List<CuotaDetalle> cronograma = cronogramaCalculator.generarCronograma(
                capital, plazoMeses, fechaPrestamo, CronogramaCalculator.TEA_DEFECTO);
        return ResponseEntity.ok(cronograma);
    }

    private PrestamoResponseDTO mapToDTO(Prestamo prestamo, List<Cuota> cuotas) {
        LocalDate hoy = LocalDate.now(clock);
        DeudaService.ResumenDeuda deuda = deudaService.resumir(prestamo, cuotas, hoy);
        List<CuotaResponseDTO> cuotasDTO = cuotas.stream()
                .map(c -> {
                    BigDecimal saldoInicial = (c.getSaldoCapital() != null && c.getCapital() != null)
                            ? c.getSaldoCapital().add(c.getCapital()) : null;
                    return CuotaResponseDTO.builder()
                            .id(c.getId())
                            .numero(c.getNumero())
                            .fechaVencimiento(c.getFechaVencimiento())
                            .capital(c.getCapital())
                            .interes(c.getInteres())
                            .monto(c.getMonto())
                            .saldoCapital(c.getSaldoCapital())
                            .saldoInicial(saldoInicial)
                            .estado(c.getEstado().name())
                            .pagoId(c.getPago() != null ? c.getPago().getId() : null)
                            .montoPagado(c.getMontoPagado())
                            .saldoCuota(c.getSaldoCuota())
                            .moraPendiente(deudaService.moraPendiente(prestamo, c, hoy))
                            .fechaPagoTotal(c.getFechaPagoTotal())
                            .build();
                })
                .toList();

        long cuotasPagadas = cuotas.stream()
                .filter(c -> c.getEstado() != null && "PAGADA".equalsIgnoreCase(c.getEstado().name()))
                .count();

        BigDecimal saldoPendiente = cuotas.stream()
                .filter(c -> c.getEstado() != null && "PENDIENTE".equalsIgnoreCase(c.getEstado().name()))
                .map(c -> {
                    BigDecimal capital = c.getCapital() != null ? c.getCapital() : BigDecimal.ZERO;
                    BigDecimal interes = c.getInteres() != null ? c.getInteres() : BigDecimal.ZERO;
                    BigDecimal capitalPagado = c.getMontoPagado().subtract(interes).max(BigDecimal.ZERO);
                    return capital.subtract(capitalPagado);
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return PrestamoResponseDTO.builder()
                .id(prestamo.getId())
                .clienteDni(prestamo.getCliente().getDni())
                .clienteNombre(prestamo.getCliente().getNombreCompleto())
                .clienteEstado(prestamo.getCliente().getEstado().name())
                .sucursalId(prestamo.getSucursal().getId())
                .sucursalNombre(prestamo.getSucursal().getNombre())
                .asesorNombre(prestamo.getAsesor().getNombre())
                .fechaPrestamo(prestamo.getFechaPrestamo())
                .capital(prestamo.getCapital())
                .plazoMeses(prestamo.getPlazoMeses())
                .tea(prestamo.getTea())
                .tem(prestamo.getTem())
                .cuotaFija(prestamo.getCuotaFija())
                .estado(prestamo.getEstado().name())
                .fechaCancelacion(prestamo.getFechaCancelacion())
                .numeroContrato(prestamo.getNumeroContrato())
                .impreso(prestamo.getImpreso())
                .tieneContratoFirmado(prestamo.getContratoRuta() != null && !prestamo.getContratoRuta().isBlank())
                .contratoNombreOriginal(prestamo.getContratoNombreOriginal())
                .saldoPendiente(saldoPendiente)
                .cuotasTotales(cuotas.size())
                .cuotasPagadas((int) cuotasPagadas)
                .cuotas(cuotasDTO)
                .semaforo(prestamo.getEstado() == EstadoPrestamo.EN_ESPERA || prestamo.getEstado() == EstadoPrestamo.ANULADO
                        ? Semaforo.NINGUNO.name()
                        : semaforoCalculator.calcular(cuotas, hoy).name())
                .moraPendiente(deuda.mora())
                .deudaVencida(deuda.saldoVencido())
                .montoParaAlDia(deuda.montoParaAlDia())
                .montoSiguienteCuota(deuda.montoSiguienteCuota())
                .montoCancelacion(deuda.montoCancelacion())
                .proximoVencimiento(deuda.proximoVencimiento())
                .cuotasVencidas(deuda.cuotasVencidas())
                .tasaMoraDiaria(deudaService.getTasaDiaria())
                .moraSuspendidaHasta(prestamo.getMoraSuspendidaHasta())
                .build();
    }
}
