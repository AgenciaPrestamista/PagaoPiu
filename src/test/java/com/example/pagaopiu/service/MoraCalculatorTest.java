package com.example.pagaopiu.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MoraCalculatorTest {

    private final MoraCalculator calculator = new MoraCalculator(new BigDecimal("0.01"));
    private final LocalDate vencimiento = LocalDate.of(2026, 1, 5);
    private final BigDecimal saldo = new BigDecimal("500.00");

    @Test
    @DisplayName("Una cuota que aún no vence no genera mora")
    void sinAtrasoNoHayMora() {
        assertThat(calculator.devengar(saldo, vencimiento, null, null, vencimiento)).isEqualByComparingTo("0.00");
        assertThat(calculator.devengar(saldo, vencimiento, null, null, vencimiento.minusDays(3))).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("1% diario simple sobre el saldo vencido por cada día de atraso")
    void moraDiariaSimple() {
        // 10 días de atraso: 500 × 1% × 10 = 50.00
        assertThat(calculator.devengar(saldo, vencimiento, null, null, vencimiento.plusDays(10)))
                .isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("Solo devenga los días posteriores a la última fecha ya calculada")
    void devengaSoloDesdeUltimoCalculo() {
        LocalDate calculadaHasta = vencimiento.plusDays(4);
        assertThat(calculator.devengar(saldo, vencimiento, calculadaHasta, null, vencimiento.plusDays(10)))
                .isEqualByComparingTo("30.00");
    }

    @Test
    @DisplayName("Tras un abono la mora se congela hasta fin de mes")
    void abonoCongelaElRestoDelMes() {
        LocalDate abono = LocalDate.of(2026, 1, 10);
        LocalDate finMes = MoraCalculator.finDeMes(abono);
        assertThat(calculator.devengar(saldo, vencimiento, abono, finMes, LocalDate.of(2026, 1, 25)))
                .isEqualByComparingTo("0.00");
        assertThat(calculator.devengar(saldo, vencimiento, abono, finMes, LocalDate.of(2026, 1, 31)))
                .isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Al mes siguiente del abono la mora vuelve a correr sobre el saldo")
    void moraVuelveElMesSiguiente() {
        LocalDate abono = LocalDate.of(2026, 1, 10);
        LocalDate finMes = MoraCalculator.finDeMes(abono);
        // 1, 2 y 3 de febrero: 3 días × 5.00
        assertThat(calculator.devengar(saldo, vencimiento, abono, finMes, LocalDate.of(2026, 2, 3)))
                .isEqualByComparingTo("15.00");
    }

    @Test
    @DisplayName("Un abono el último día del mes no suspende días del mes siguiente")
    void abonoUltimoDiaDelMes() {
        LocalDate abono = LocalDate.of(2026, 1, 31);
        assertThat(calculator.devengar(saldo, vencimiento, abono, MoraCalculator.finDeMes(abono), LocalDate.of(2026, 2, 1)))
                .isEqualByComparingTo("5.00");
    }

    @Test
    @DisplayName("Fin de mes respeta meses de 28, 29, 30 y 31 días")
    void finDeMes() {
        assertThat(MoraCalculator.finDeMes(LocalDate.of(2026, 2, 10))).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(MoraCalculator.finDeMes(LocalDate.of(2028, 2, 10))).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(MoraCalculator.finDeMes(LocalDate.of(2026, 4, 1))).isEqualTo(LocalDate.of(2026, 4, 30));
        assertThat(MoraCalculator.finDeMes(LocalDate.of(2026, 12, 31))).isEqualTo(LocalDate.of(2026, 12, 31));
    }

    @Test
    @DisplayName("El resultado se redondea a 2 decimales (HALF_UP)")
    void redondeo() {
        // 333.33 × 1% × 3 = 9.9999 → 10.00
        assertThat(calculator.devengar(new BigDecimal("333.33"), vencimiento, null, null, vencimiento.plusDays(3)))
                .isEqualByComparingTo("10.00");
    }

    @Test
    @DisplayName("Saldo cero o nulo no genera mora")
    void saldoCero() {
        assertThat(calculator.devengar(BigDecimal.ZERO, vencimiento, null, null, vencimiento.plusDays(10)))
                .isEqualByComparingTo("0.00");
        assertThat(calculator.devengar(null, vencimiento, null, null, vencimiento.plusDays(10)))
                .isEqualByComparingTo("0.00");
    }
}
