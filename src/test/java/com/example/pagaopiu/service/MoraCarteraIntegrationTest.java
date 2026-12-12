package com.example.pagaopiu.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.pagaopiu.TestDatabaseCleaner;
import com.example.pagaopiu.dto.PrestamoRegistroDTO;
import com.example.pagaopiu.exception.NegocioException;
import com.example.pagaopiu.model.entity.Cuota;
import com.example.pagaopiu.model.entity.Pago;
import com.example.pagaopiu.model.entity.PagoDetalle;
import com.example.pagaopiu.model.entity.Prestamo;
import com.example.pagaopiu.model.enums.EstadoCuota;
import com.example.pagaopiu.model.enums.EstadoPrestamo;
import com.example.pagaopiu.model.enums.MedioPago;
import com.example.pagaopiu.model.enums.TipoPago;
import com.example.pagaopiu.repository.CuotaRepository;
import com.example.pagaopiu.repository.PagoDetalleRepository;
import com.example.pagaopiu.repository.PrestamoRepository;
import com.example.pagaopiu.repository.SucursalRepository;
import com.example.pagaopiu.security.CustomUserDetailsService;
import jakarta.servlet.Filter;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class MoraCarteraIntegrationTest {

    @Autowired private PagoService pagoService;
    @Autowired private PrestamoService prestamoService;
    @Autowired private DeudaService deudaService;
    @Autowired private CarteraService carteraService;
    @Autowired private EstadoService estadoService;
    @Autowired private PrestamoRepository prestamoRepository;
    @Autowired private CuotaRepository cuotaRepository;
    @Autowired private PagoDetalleRepository pagoDetalleRepository;
    @Autowired private SucursalRepository sucursalRepository;
    @Autowired private CustomUserDetailsService userDetailsService;
    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired private Filter springSecurityFilterChain;
    @Autowired private Clock clock;
    @Autowired private TestDatabaseCleaner databaseCleaner;

    private MockMvc mockMvc;

    // Préstamo de S/ 1,000 a 12 meses: cuota fija S/ 95.79
    private static final BigDecimal CUOTA = new BigDecimal("95.79");

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).addFilters(springSecurityFilterChain)
                // El frontend envía este header en toda petición; ApiCsrfHeaderFilter lo exige en POST/PUT/DELETE de /api
                .defaultRequest(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/").header("X-Requested-With", "XMLHttpRequest")).build();
        databaseCleaner.clean();
    }

    @AfterEach
    void tearDown() {
        databaseCleaner.clean();
    }

    private Prestamo crearPrestamo(String dni, String nombre, String asesor) {
        PrestamoRegistroDTO dto = PrestamoRegistroDTO.builder()
                .dni(dni).nombreCliente(nombre)
                .monto(new BigDecimal("1000.00")).plazoMeses(12)
                .fechaPrestamo(LocalDate.now(clock))
                .build();
        return prestamoService.registrarPrestamo(dto, asesor);
    }

    /** Hace que la cuota 1 haya vencido hace {@code dias} días y recalcula el estado. */
    private Prestamo vencerPrimeraCuota(Prestamo prestamo, int dias) {
        Cuota c1 = cuotaRepository.findByPrestamoIdOrderByNumeroAsc(prestamo.getId()).get(0);
        c1.setFechaVencimiento(LocalDate.now(clock).minusDays(dias));
        cuotaRepository.save(c1);
        estadoService.recalcularPrestamo(prestamoRepository.findById(prestamo.getId()).orElseThrow());
        return prestamoRepository.findById(prestamo.getId()).orElseThrow();
    }

    private DeudaService.ResumenDeuda deuda(Long prestamoId) {
        Prestamo p = prestamoRepository.findById(prestamoId).orElseThrow();
        return deudaService.resumir(p, cuotaRepository.findByPrestamoIdOrderByNumeroAsc(prestamoId), LocalDate.now(clock));
    }

    private MockHttpSession sesion(String username) {
        UserDetails details = userDetailsService.loadUserByUsername(username);
        SecurityContext ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(new UsernamePasswordAuthenticationToken(details, "x", details.getAuthorities()));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, ctx);
        return session;
    }

    @Test
    @DisplayName("Mora: 10 días de atraso generan 1% diario sobre la cuota vencida (95.79 × 1% × 10 = 9.58)")
    void moraDiariaSobreCuotaVencida() {
        Prestamo p = vencerPrimeraCuota(crearPrestamo("10000001", "Juan Carlos Pérez López", "asesor.trujillo"), 10);

        DeudaService.ResumenDeuda d = deuda(p.getId());
        assertThat(d.mora()).isEqualByComparingTo("9.58");
        assertThat(d.saldoVencido()).isEqualByComparingTo(CUOTA);
        assertThat(d.montoParaAlDia()).isEqualByComparingTo("105.37");
    }

    @Test
    @DisplayName("Pagar cuota con mora: se cobra primero la mora y la cuota queda PAGADA; préstamo vuelve a VIGENTE")
    void pagarCuotaIncluyeMora() {
        Prestamo p = vencerPrimeraCuota(crearPrestamo("10000002", "María Elena García Ríos", "asesor.trujillo"), 10);
        assertThat(p.getEstado()).isEqualTo(EstadoPrestamo.MOROSO);

        Pago pago = pagoService.pagarSiguienteCuota(p.getId(), "asesor.trujillo");

        assertThat(pago.getMonto()).isEqualByComparingTo("105.37");
        assertThat(pago.getMontoMora()).isEqualByComparingTo("9.58");
        assertThat(pago.getTipo()).isEqualTo(TipoPago.CUOTA);
        assertThat(pago.getMedioPago()).isEqualTo(MedioPago.EFECTIVO);
        Cuota c1 = cuotaRepository.findByPrestamoIdOrderByNumeroAsc(p.getId()).get(0);
        assertThat(c1.getEstado()).isEqualTo(EstadoCuota.PAGADA);
        assertThat(c1.getFechaPagoTotal()).isEqualTo(LocalDate.now(clock));
        assertThat(prestamoRepository.findById(p.getId()).orElseThrow().getEstado()).isEqualTo(EstadoPrestamo.VIGENTE);
    }

    @Test
    @DisplayName("Abono parcial: cubre mora, amortiza la cuota, congela la mora hasta fin de mes y el préstamo sigue MOROSO")
    void abonoParcialCongelaMora() {
        Prestamo p = vencerPrimeraCuota(crearPrestamo("10000003", "José Antonio Núñez Ávila", "asesor.trujillo"), 10);
        LocalDate hoy = LocalDate.now(clock);

        Pago pago = pagoService.registrarPago(p.getId(), new BigDecimal("50.00"), MedioPago.EFECTIVO, null, "asesor.trujillo");

        assertThat(pago.getTipo()).isEqualTo(TipoPago.ABONO_PARCIAL);
        assertThat(pago.getMontoMora()).isEqualByComparingTo("9.58");
        Cuota c1 = cuotaRepository.findByPrestamoIdOrderByNumeroAsc(p.getId()).get(0);
        assertThat(c1.getEstado()).isEqualTo(EstadoCuota.PENDIENTE);
        assertThat(c1.getMontoPagado()).isEqualByComparingTo("40.42");
        assertThat(c1.getSaldoCuota()).isEqualByComparingTo("55.37");

        List<PagoDetalle> detalle = pagoDetalleRepository.findByPagoIdOrderByCuotaNumeroAsc(pago.getId());
        assertThat(detalle).hasSize(1);
        assertThat(detalle.get(0).getMontoMora()).isEqualByComparingTo("9.58");
        assertThat(detalle.get(0).getMontoCuota()).isEqualByComparingTo("40.42");

        Prestamo despues = prestamoRepository.findById(p.getId()).orElseThrow();
        assertThat(despues.getEstado()).isEqualTo(EstadoPrestamo.MOROSO);
        assertThat(despues.getMoraSuspendidaHasta()).isEqualTo(MoraCalculator.finDeMes(hoy));
        // El mismo día no queda mora pendiente
        assertThat(deuda(p.getId()).mora()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Al mes siguiente del abono la mora vuelve a correr sobre el saldo de la cuota")
    void moraSeReanudaElMesSiguiente() {
        Prestamo p = vencerPrimeraCuota(crearPrestamo("10000004", "Ana Belén Gómez Díaz", "asesor.trujillo"), 10);
        pagoService.registrarPago(p.getId(), new BigDecimal("50.00"), MedioPago.EFECTIVO, null, "asesor.trujillo");

        // Simula que el abono fue el mes pasado: la suspensión terminó hace 3 días
        LocalDate hoy = LocalDate.now(clock);
        Prestamo prestamo = prestamoRepository.findById(p.getId()).orElseThrow();
        prestamo.setMoraSuspendidaHasta(hoy.minusDays(3));
        prestamoRepository.save(prestamo);
        Cuota c1 = cuotaRepository.findByPrestamoIdOrderByNumeroAsc(p.getId()).get(0);
        c1.setMoraCalculadaHasta(hoy.minusDays(20));
        cuotaRepository.save(c1);

        // 55.37 × 1% × 3 días = 1.66
        assertThat(deuda(p.getId()).mora()).isEqualByComparingTo("1.66");
    }

    @Test
    @DisplayName("Con dos cuotas vencidas: cobrar cuota es tipo CUOTA; al ponerse al día se levanta el congelamiento de mora")
    void dosCuotasVencidas() {
        Prestamo p = crearPrestamo("10000008", "Ángel Gabriel Peña Morales", "asesor.trujillo");
        LocalDate hoy = LocalDate.now(clock);
        List<Cuota> cuotas = cuotaRepository.findByPrestamoIdOrderByNumeroAsc(p.getId());
        cuotas.get(0).setFechaVencimiento(hoy.minusDays(40));
        cuotas.get(1).setFechaVencimiento(hoy.minusDays(10));
        cuotaRepository.saveAll(cuotas.subList(0, 2));
        estadoService.recalcularPrestamo(prestamoRepository.findById(p.getId()).orElseThrow());

        Pago primero = pagoService.pagarSiguienteCuota(p.getId(), "asesor.trujillo");
        assertThat(primero.getTipo()).isEqualTo(TipoPago.CUOTA);
        // Queda la cuota 2 vencida: la mora se congela hasta fin de mes
        assertThat(prestamoRepository.findById(p.getId()).orElseThrow().getMoraSuspendidaHasta())
                .isEqualTo(MoraCalculator.finDeMes(hoy));

        pagoService.pagarSiguienteCuota(p.getId(), "asesor.trujillo");
        Prestamo alDia = prestamoRepository.findById(p.getId()).orElseThrow();
        assertThat(alDia.getEstado()).isEqualTo(EstadoPrestamo.VIGENTE);
        assertThat(alDia.getMoraSuspendidaHasta()).isNull();
    }

    @Test
    @DisplayName("Medios de pago: Yape y transferencia exigen número de operación; se guarda en el pago")
    void mediosDePago() {
        Prestamo p = crearPrestamo("10000005", "Víctor Raúl Haya De La Torre", "asesor.trujillo");

        assertThrows(NegocioException.class,
                () -> pagoService.pagarSiguienteCuota(p.getId(), MedioPago.YAPE, " ", "asesor.trujillo", null));

        Pago pago = pagoService.pagarSiguienteCuota(p.getId(), MedioPago.YAPE, "YP-998877", "asesor.trujillo", null);
        assertThat(pago.getMedioPago()).isEqualTo(MedioPago.YAPE);
        assertThat(pago.getNumeroOperacion()).isEqualTo("YP-998877");
        assertThat(pago.getMonto()).isEqualByComparingTo(CUOTA);
        assertThat(pago.getNumeroComprobante()).startsWith("B001-");

        Pago transf = pagoService.registrarPago(p.getId(), new BigDecimal("10.00"), MedioPago.TRANSFERENCIA, "OP-1", "asesor.trujillo");
        assertThat(transf.getMedioPago()).isEqualTo(MedioPago.TRANSFERENCIA);
    }

    @Test
    @DisplayName("No se acepta un pago mayor a la deuda total ni montos con más de 2 decimales")
    void montoInvalido() {
        Prestamo p = crearPrestamo("10000006", "César Abraham Vallejo Mendoza", "asesor.trujillo");
        assertThrows(NegocioException.class,
                () -> pagoService.registrarPago(p.getId(), new BigDecimal("999999.00"), MedioPago.EFECTIVO, null, "asesor.trujillo"));
        assertThrows(NegocioException.class,
                () -> pagoService.registrarPago(p.getId(), new BigDecimal("10.001"), MedioPago.EFECTIVO, null, "asesor.trujillo"));
        assertThrows(NegocioException.class,
                () -> pagoService.registrarPago(p.getId(), BigDecimal.ZERO, MedioPago.EFECTIVO, null, "asesor.trujillo"));
    }

    @Test
    @DisplayName("Cancelación anticipada incluye la mora pendiente y deja el préstamo CANCELADO")
    void cancelacionConMora() {
        Prestamo p = vencerPrimeraCuota(crearPrestamo("10000007", "Lucía Fernanda Sánchez Chávez", "asesor.trujillo"), 10);
        BigDecimal esperado = deuda(p.getId()).montoCancelacion();

        Pago pago = pagoService.cancelarAnticipado(p.getId(), MedioPago.TRANSFERENCIA, "OP-55", "asesor.trujillo", esperado);

        assertThat(pago.getMonto()).isEqualByComparingTo(esperado);
        assertThat(pago.getMontoMora()).isEqualByComparingTo("9.58");
        assertThat(pago.getTipo()).isEqualTo(TipoPago.CANCELACION_ANTICIPADA);
        assertThat(pago.getSaldoRestante()).isEqualByComparingTo("0.00");
        assertThat(prestamoRepository.findById(p.getId()).orElseThrow().getEstado()).isEqualTo(EstadoPrestamo.CANCELADO);
    }

    @Test
    @DisplayName("Cartera: solo la sucursal del usuario, vigentes del mes + morosos; lo demás solo al buscarlo")
    void carteraPorSucursal() {
        LocalDate hoy = LocalDate.now(clock);
        Long trujillo = sucursalRepository.findByNombre("Trujillo").orElseThrow().getId();

        // Vigente con cuota en el mes actual
        Prestamo vigenteMes = crearPrestamo("10000011", "Inés Del Carmen Ortiz Ramos", "asesor.trujillo");
        Cuota c = cuotaRepository.findByPrestamoIdOrderByNumeroAsc(vigenteMes.getId()).get(0);
        c.setFechaVencimiento(hoy);
        cuotaRepository.save(c);
        // Moroso
        Prestamo moroso = vencerPrimeraCuota(crearPrestamo("10000012", "Héctor Manuel Aguirre Mendoza", "asesor.trujillo"), 5);
        // Cancelado
        Prestamo cancelado = crearPrestamo("10000013", "Sofía Alejandra Paz Soldán", "asesor.trujillo");
        pagoService.cancelarAnticipado(cancelado.getId(), "asesor.trujillo");
        // Extrajudicial
        Prestamo extrajudicial = crearPrestamo("10000014", "Matías Alonso Vera Cárdenas", "asesor.trujillo");
        Prestamo ex = prestamoRepository.findById(extrajudicial.getId()).orElseThrow();
        ex.setEstado(EstadoPrestamo.EXTRAJUDICIAL);
        prestamoRepository.save(ex);
        // Otra sucursal (morosa)
        Prestamo otraSede = vencerPrimeraCuota(crearPrestamo("10000015", "Clara Isabel Castañeda Ruíz", "asesor.piura"), 5);

        List<Long> ids = carteraService.listar(trujillo, null, null, false).stream().map(Prestamo::getId).toList();
        assertThat(ids).contains(vigenteMes.getId(), moroso.getId())
                .doesNotContain(cancelado.getId(), extrajudicial.getId(), otraSede.getId());

        // Búsqueda explícita
        assertThat(carteraService.listar(trujillo, "10000013", null, false)).extracting(Prestamo::getId).containsExactly(cancelado.getId());
        assertThat(carteraService.listar(trujillo, "10000015", null, false)).extracting(Prestamo::getId).containsExactly(otraSede.getId());
        assertThat(carteraService.listar(trujillo, null, "EXTRAJUDICIAL", false)).extracting(Prestamo::getId).containsExactly(extrajudicial.getId());
        assertThat(carteraService.listar(trujillo, null, null, true)).extracting(Prestamo::getId).contains(otraSede.getId());
        assertThrows(NegocioException.class, () -> carteraService.listar(trujillo, null, "INEXISTENTE", false));
    }

    @Test
    @DisplayName("API: /api/prestamo/cartera devuelve semáforo y mora; /api/pago/abono valida el número de operación")
    void endpoints() throws Exception {
        Prestamo moroso = vencerPrimeraCuota(crearPrestamo("10000016", "Raúl Ernesto Cáceres Polo", "asesor.trujillo"), 10);
        MockHttpSession asesor = sesion("asesor.trujillo");

        mockMvc.perform(get("/api/prestamo/cartera").session(asesor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(moroso.getId()))
                .andExpect(jsonPath("$[0].semaforo").value("ROJO"))
                .andExpect(jsonPath("$[0].moraPendiente").value(9.58));

        mockMvc.perform(post("/api/pago/abono/" + moroso.getId()).session(asesor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"monto\": 20.00, \"medioPago\": \"YAPE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        mockMvc.perform(post("/api/pago/abono/" + moroso.getId()).session(asesor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"monto\": 20.00, \"medioPago\": \"BITCOIN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        mockMvc.perform(post("/api/pago/abono/" + moroso.getId()).session(asesor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"monto\": 20.00, \"medioPago\": \"YAPE\", \"numeroOperacion\": \"YP-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.medioPago").value("YAPE"))
                .andExpect(jsonPath("$.numeroOperacion").value("YP-1"))
                .andExpect(jsonPath("$.montoMora").value(9.58))
                .andExpect(jsonPath("$.tipo").value("ABONO_PARCIAL"))
                .andExpect(jsonPath("$.detalle[0].cuotaNumero").value(1));

        // Pago de cuota sin cuerpo: compatibilidad con el frontend anterior (EFECTIVO)
        mockMvc.perform(post("/api/pago/cuota/" + moroso.getId()).session(asesor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.medioPago").value("EFECTIVO"));
    }
}
