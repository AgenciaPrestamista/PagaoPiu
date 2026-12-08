package com.example.pagaopiu.repository;

import com.example.pagaopiu.model.entity.PagoDetalle;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PagoDetalleRepository extends JpaRepository<PagoDetalle, Long> {

    @EntityGraph(attributePaths = {"cuota"})
    List<PagoDetalle> findByPagoIdOrderByCuotaNumeroAsc(Long pagoId);
}
