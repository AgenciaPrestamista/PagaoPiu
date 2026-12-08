package com.example.pagaopiu.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.pagaopiu.model.entity.Cuota;
import com.example.pagaopiu.model.enums.EstadoCuota;
import com.example.pagaopiu.model.enums.Semaforo;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SemaforoCalculatorTest {

    private final SemaforoCalculator calculator = new SemaforoCalculator();
    // Miércoles 9 de diciembre de 2026: la semana va del lunes 7 al domingo 13
    private final LocalDate hoy = LocalDate.of(2026, 12, 9);

    private Cuota pendiente(LocalDate vencimiento) {
        return Cuota.builder().fechaVencimiento(vencimiento).estado(EstadoCuota.PENDIENTE).build();
    }

    private Cuota pagada(LocalDate vencimiento, LocalDate fechaPago) {
        return Cuota.builder().fechaVencimiento(vencimiento).estado(EstadoCuota.PAGADA).fechaPagoTotal(fechaPago).build();
    }

    @Test
    @DisplayName("Cuota pendiente vencida: ROJO")
    void morosoEsRojo() {
        assertThat(calculator.calcular(List.of(pendiente(hoy.minusDays(1))), hoy)).isEqualTo(Semaforo.ROJO);
    }

    @Test
    @DisplayName("Cuota que vence hoy: AMARILLO")
    void venceHoyEsAmarillo() {
        assertThat(calculator.calcular(List.of(pendiente(hoy)), hoy)).isEqualTo(Semaforo.AMARILLO);
    }

    @Test
    @DisplayName("Cuota que vence en lo que resta de la semana (hasta el domingo): VERDE")
    void venceEstaSemanaEsVerde() {
        assertThat(calculator.calcular(List.of(pendiente(LocalDate.of(2026, 12, 13))), hoy)).isEqualTo(Semaforo.VERDE);
        assertThat(calculator.calcular(List.of(pendiente(LocalDate.of(2026, 12, 14))), hoy)).isEqualTo(Semaforo.NINGUNO);
    }

    @Test
    @DisplayName("Si la cuota de la semana ya se pagó: NEGRO")
    void pagadaEstaSemanaEsNegro() {
        Cuota pagada = pagada(LocalDate.of(2026, 12, 11), hoy);
        assertThat(calculator.calcular(List.of(pagada, pendiente(LocalDate.of(2027, 1, 11))), hoy)).isEqualTo(Semaforo.NEGRO);
    }

    @Test
    @DisplayName("Un moroso que se puso al día este mes: NEGRO")
    void morosoQuePagoEsNegro() {
        Cuota pagadaTarde = pagada(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 12, 2));
        assertThat(calculator.calcular(List.of(pagadaTarde, pendiente(LocalDate.of(2026, 12, 20))), hoy)).isEqualTo(Semaforo.NEGRO);
    }

    @Test
    @DisplayName("La morosidad tiene prioridad sobre los demás colores")
    void prioridadRojo() {
        List<Cuota> cuotas = List.of(pendiente(hoy.minusDays(30)), pendiente(hoy));
        assertThat(calculator.calcular(cuotas, hoy)).isEqualTo(Semaforo.ROJO);
    }

    @Test
    @DisplayName("Cuota pagada fuera de la semana y del mes no pinta NEGRO")
    void pagadaAntiguaEsNinguno() {
        Cuota antigua = pagada(LocalDate.of(2026, 10, 20), LocalDate.of(2026, 10, 20));
        assertThat(calculator.calcular(List.of(antigua, pendiente(LocalDate.of(2026, 12, 20))), hoy)).isEqualTo(Semaforo.NINGUNO);
    }
}
