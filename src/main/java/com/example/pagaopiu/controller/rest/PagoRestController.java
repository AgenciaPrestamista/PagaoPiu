package com.example.pagaopiu.controller.rest;

import com.example.pagaopiu.dto.PagoResponseDTO;
import com.example.pagaopiu.dto.RegistrarPagoRequestDTO;
import com.example.pagaopiu.exception.NegocioException;
import com.example.pagaopiu.model.entity.Cuota;
import com.example.pagaopiu.model.entity.Pago;
import com.example.pagaopiu.model.entity.PagoDetalle;
import com.example.pagaopiu.model.enums.MedioPago;
import com.example.pagaopiu.repository.PagoDetalleRepository;
import com.example.pagaopiu.security.UsuarioPrincipal;
import com.example.pagaopiu.service.PagoService;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/pago")
public class PagoRestController {

    private final PagoService pagoService;
    private final PagoDetalleRepository pagoDetalleRepository;

    public PagoRestController(PagoService pagoService, PagoDetalleRepository pagoDetalleRepository) {
        this.pagoService = pagoService;
        this.pagoDetalleRepository = pagoDetalleRepository;
    }

    /** Paga la mora pendiente más la siguiente cuota. El cuerpo (medio de pago) es opcional: por defecto EFECTIVO. */
    @PostMapping("/cuota/{prestamoId}")
    public ResponseEntity<PagoResponseDTO> pagarCuota(
            @PathVariable("prestamoId") Long prestamoId,
            @Valid @RequestBody(required = false) RegistrarPagoRequestDTO body,
            @AuthenticationPrincipal UsuarioPrincipal principal) {
        Pago pago = pagoService.pagarSiguienteCuota(prestamoId, medio(body), operacion(body), principal.getUsername(),
                deudaEsperada(body));
        return ResponseEntity.ok(mapToDTO(pago));
    }

    /** Cancela el préstamo: saldo de todas las cuotas pendientes más la mora. */
    @PostMapping("/cancelar/{prestamoId}")
    public ResponseEntity<PagoResponseDTO> cancelarAnticipado(
            @PathVariable("prestamoId") Long prestamoId,
            @Valid @RequestBody(required = false) RegistrarPagoRequestDTO body,
            @AuthenticationPrincipal UsuarioPrincipal principal) {
        Pago pago = pagoService.cancelarAnticipado(prestamoId, medio(body), operacion(body), principal.getUsername(),
                deudaEsperada(body));
        return ResponseEntity.ok(mapToDTO(pago));
    }

    /** Abono por un monto libre: se aplica primero a la mora y luego a las cuotas en orden. */
    @PostMapping("/abono/{prestamoId}")
    public ResponseEntity<PagoResponseDTO> registrarAbono(
            @PathVariable("prestamoId") Long prestamoId,
            @Valid @RequestBody RegistrarPagoRequestDTO body,
            @AuthenticationPrincipal UsuarioPrincipal principal) {
        if (body.getMonto() == null) {
            throw new NegocioException("Debe indicar el monto a pagar.");
        }
        Pago pago = pagoService.registrarPago(prestamoId, body.getMonto(), medio(body), operacion(body),
                principal.getUsername(), deudaEsperada(body));
        return ResponseEntity.ok(mapToDTO(pago));
    }

    @GetMapping("/prestamo/{prestamoId}")
    public ResponseEntity<List<PagoResponseDTO>> listarPagos(@PathVariable("prestamoId") Long prestamoId) {
        List<Pago> pagos = pagoService.obtenerPagosPorPrestamoId(prestamoId);
        List<PagoResponseDTO> dtos = pagos.stream().map(this::mapToDTO).toList();
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/{id}")
    public ResponseEntity<PagoResponseDTO> obtenerPago(@PathVariable("id") Long id) {
        Pago pago = pagoService.obtenerPagoPorId(id);
        return ResponseEntity.ok(mapToDTO(pago));
    }

    private static MedioPago medio(RegistrarPagoRequestDTO body) {
        return body != null && body.getMedioPago() != null ? body.getMedioPago() : MedioPago.EFECTIVO;
    }

    private static String operacion(RegistrarPagoRequestDTO body) {
        return body != null ? body.getNumeroOperacion() : null;
    }

    private static BigDecimal deudaEsperada(RegistrarPagoRequestDTO body) {
        return body != null ? body.getDeudaEsperada() : null;
    }

    private PagoResponseDTO mapToDTO(Pago pago) {
        String clienteNombre = null;
        String clienteDni = null;
        if (pago.getPrestamo() != null && pago.getPrestamo().getCliente() != null) {
            clienteNombre = pago.getPrestamo().getCliente().getNombreCompleto();
            clienteDni = pago.getPrestamo().getCliente().getDni();
        }

        List<PagoDetalle> detalles = pago.getId() != null
                ? pagoDetalleRepository.findByPagoIdOrderByCuotaNumeroAsc(pago.getId())
                : List.of();

        BigDecimal montoCapital = BigDecimal.ZERO;
        BigDecimal montoInteres = BigDecimal.ZERO;
        BigDecimal montoMora = BigDecimal.ZERO;
        for (PagoDetalle d : detalles) {
            montoCapital = montoCapital.add(d.getMontoCapital());
            montoInteres = montoInteres.add(d.getMontoInteres());
            montoMora = montoMora.add(d.getMontoMora());
        }
        // Cuota principal del comprobante: la primera a la que se aplicó capital/interés (o la primera con mora)
        Integer cuotaNumero = detalles.stream()
                .filter(d -> d.getMontoCuota().signum() > 0)
                .map(d -> d.getCuota().getNumero())
                .findFirst()
                .orElse(detalles.isEmpty() ? null : detalles.get(0).getCuota().getNumero());

        List<PagoResponseDTO.Detalle> detalleDTO = detalles.stream().map(d -> {
            Cuota c = d.getCuota();
            boolean completa = c.getPago() != null && c.getPago().getId().equals(pago.getId());
            return PagoResponseDTO.Detalle.builder()
                    .cuotaNumero(c.getNumero())
                    .fechaVencimiento(c.getFechaVencimiento())
                    .capital(d.getMontoCapital())
                    .interes(d.getMontoInteres())
                    .mora(d.getMontoMora())
                    .cuotaCompleta(completa)
                    .build();
        }).toList();

        // Pagos anteriores a V10 no guardaban el saldo: se usa el saldo de capital de la última cuota cubierta
        BigDecimal saldoRestante = pago.getSaldoRestante();
        if (saldoRestante == null) {
            saldoRestante = detalles.isEmpty() ? BigDecimal.ZERO : detalles.get(detalles.size() - 1).getCuota().getSaldoCapital();
        }

        return PagoResponseDTO.builder()
                .id(pago.getId())
                .prestamoId(pago.getPrestamo() != null ? pago.getPrestamo().getId() : null)
                .sucursalNombre(pago.getSucursal() != null ? pago.getSucursal().getNombre() : null)
                .asesorNombre(pago.getUsuario() != null ? pago.getUsuario().getNombre() : null)
                .fechaPago(pago.getFechaPago())
                .monto(pago.getMonto())
                .tipo(pago.getTipo() != null ? pago.getTipo().name() : null)
                .numeroComprobante(pago.getNumeroComprobante())
                .tipoComprobante(pago.getTipoComprobante() != null ? pago.getTipoComprobante() : "BOLETA")
                .clienteNombre(clienteNombre)
                .clienteDocumento(clienteDni)
                .cuotaNumero(cuotaNumero)
                .montoCapital(montoCapital)
                .montoInteres(montoInteres)
                .montoMora(pago.getMontoMora() != null ? pago.getMontoMora() : montoMora)
                .montoCuotas(montoCapital.add(montoInteres))
                .saldoRestante(saldoRestante)
                .medioPago(pago.getMedioPago() != null ? pago.getMedioPago().name() : MedioPago.EFECTIVO.name())
                .numeroOperacion(pago.getNumeroOperacion())
                .detalle(detalleDTO)
                .build();
    }
}
