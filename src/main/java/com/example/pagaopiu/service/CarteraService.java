package com.example.pagaopiu.service;

import com.example.pagaopiu.exception.NegocioException;
import com.example.pagaopiu.model.entity.Prestamo;
import com.example.pagaopiu.model.enums.EstadoPrestamo;
import com.example.pagaopiu.repository.PrestamoRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cartera de préstamos que ve el asesor.
 *
 * Sin filtros: los préstamos de SU sucursal que están MOROSOS o VIGENTES con cuota en el mes actual.
 * Los cancelados, extrajudiciales, anulados, en espera y los de otras sucursales solo aparecen si se buscan
 * explícitamente (por documento, por estado o marcando todas las sucursales).
 */
@Service
public class CarteraService {

    private final PrestamoRepository prestamoRepository;
    private final Clock clock;

    public CarteraService(PrestamoRepository prestamoRepository, Clock clock) {
        this.prestamoRepository = prestamoRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Prestamo> listar(Long sucursalUsuarioId, String documento, String estado, boolean todasSucursales) {
        Long sucursal = todasSucursales ? null : sucursalUsuarioId;
        if (!todasSucursales && sucursal == null) {
            throw new NegocioException("El usuario no tiene una sucursal asignada; busque en todas las sucursales.");
        }

        if (documento != null && !documento.isBlank()) {
            // La búsqueda por documento siempre alcanza todas las sucursales y todos los estados
            List<Prestamo> resultado = prestamoRepository.findByClienteDni(documento.trim());
            EstadoPrestamo filtro = parseEstado(estado);
            return filtro == null ? resultado
                    : resultado.stream().filter(p -> p.getEstado() == filtro).toList();
        }

        EstadoPrestamo filtro = parseEstado(estado);
        if (filtro != null) {
            return prestamoRepository.findBySucursalOpcionalAndEstado(sucursal, filtro);
        }

        YearMonth mes = YearMonth.from(LocalDate.now(clock));
        return prestamoRepository.findCarteraDelPeriodo(sucursal, mes.atDay(1), mes.atEndOfMonth());
    }

    private static EstadoPrestamo parseEstado(String estado) {
        if (estado == null || estado.isBlank()) {
            return null;
        }
        try {
            return EstadoPrestamo.valueOf(estado.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new NegocioException("Estado de préstamo no válido: " + estado
                    + ". Valores permitidos: " + Arrays.toString(EstadoPrestamo.values()));
        }
    }
}
