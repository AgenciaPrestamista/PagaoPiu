package com.example.pagaopiu.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.pagaopiu.dto.PrestamoRegistroDTO;
import com.example.pagaopiu.dto.caja.CajaEstadoResponseDTO;
import com.example.pagaopiu.dto.caja.IncidenciaHermesDTO;
import com.example.pagaopiu.dto.caja.RecepcionHermesRequestDTO;
import com.example.pagaopiu.exception.NegocioException;
import com.example.pagaopiu.model.entity.Cuota;
import com.example.pagaopiu.model.entity.Pago;
import com.example.pagaopiu.model.entity.Prestamo;
import com.example.pagaopiu.model.entity.Sucursal;
import com.example.pagaopiu.model.entity.Usuario;
import com.example.pagaopiu.model.enums.MedioPago;
import com.example.pagaopiu.repository.CuotaRepository;
import com.example.pagaopiu.repository.UsuarioRepository;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Correcciones de la revisión de 2026-12-11: CSRF por header, deuda esperada en el cobro, cobros tras el
 * cierre de caja, caja/incidencias limitadas a la sucursal del asesor, sesión de usuario desactivado y
 * validación de la simulación.
 */
@SpringBootTest
class RevisionSeguridadCobroIntegrationTest {

    @Autowired private PagoService pagoService;
    @Autowired private PrestamoService prestamoService;
    @Autowired private DeudaService deudaService;
    @Autowired private CajaHermesService cajaHermesService;
    @Autowired private CuotaRepository cuotaRepository;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private com.example.pagaopiu.security.CustomUserDetailsService userDetailsService;
    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired private Filter springSecurityFilterChain;
    @Autowired private Clock clock;
    @Autowired private com.example.pagaopiu.TestDatabaseCleaner databaseCleaner;

    private MockMvc mockMvcSinHeader;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvcSinHeader = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilters(springSecurityFilterChain)
                .build();
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilters(springSecurityFilterChain)
                .defaultRequest(get("/").header("X-Requested-With", "XMLHttpRequest"))
                .build();
        databaseCleaner.clean();
    }

    @AfterEach
    void tearDown() {
        databaseCleaner.clean();
        usuarioRepository.findByUsername("asesor.piura").ifPresent(u -> {
            u.setActivo(true);
            usuarioRepository.save(u);
        });
    }

    private Prestamo crearPrestamo(String dni, String nombre) {
        return prestamoService.registrarPrestamo(PrestamoRegistroDTO.builder()
                .dni(dni)
                .nombreCliente(nombre)
                .monto(new BigDecimal("1000.00"))
                .plazoMeses(12)
                .fechaPrestamo(LocalDate.now(clock))
                .build(), "asesor.trujillo");
    }

    private BigDecimal deudaTotal(Prestamo p) {
        List<Cuota> cuotas = cuotaRepository.findByPrestamoIdOrderByNumeroAsc(p.getId());
        return deudaService.resumir(p, cuotas, LocalDate.now(clock)).montoCancelacion();
    }

    private MockHttpSession sesion(String username) {
        UserDetails details = userDetailsService.loadUserByUsername(username);
        SecurityContext ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities()));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, ctx);
        return session;
    }

    @Test
    @DisplayName("CSRF: un POST a /api sin X-Requested-With se rechaza con 403 aunque haya sesión válida")
    void postSinHeaderEsRechazado() throws Exception {
        Prestamo p = crearPrestamo("27427864", "CASTILLO TERRONES, JOSE PEDRO");
        MockHttpSession session = sesion("asesor.trujillo");

        mockMvcSinHeader.perform(post("/api/pago/cuota/" + p.getId()).session(session))
                .andExpect(status().isForbidden());
        assertThat(cuotaRepository.findByPrestamoIdOrderByNumeroAsc(p.getId()))
                .allMatch(c -> c.getMontoPagado().signum() == 0);

        // Los GET no exigen el header
        mockMvcSinHeader.perform(get("/api/prestamo/" + p.getId()).session(session))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Deuda esperada: un doble envío con la misma deuda vista no cobra dos cuotas")
    void dobleEnvioNoCobraDosVeces() {
        Prestamo p = crearPrestamo("27427864", "CASTILLO TERRONES, JOSE PEDRO");
        BigDecimal deudaVista = deudaTotal(p);

        Pago primero = pagoService.pagarSiguienteCuota(p.getId(), MedioPago.EFECTIVO, null, "asesor.trujillo", deudaVista);
        assertThat(primero).isNotNull();

        assertThatThrownBy(() ->
                pagoService.pagarSiguienteCuota(p.getId(), MedioPago.EFECTIVO, null, "asesor.trujillo", deudaVista))
                .isInstanceOf(NegocioException.class)
                .hasMessageContaining("cambió");
        assertThat(cuotaRepository.findByPrestamoIdOrderByNumeroAsc(p.getId()).get(1).getMontoPagado().signum()).isZero();
    }

    @Test
    @DisplayName("Deuda esperada: una deuda desactualizada bloquea cuota, cancelación y abono")
    void deudaDesactualizadaBloqueaCobros() {
        Prestamo p = crearPrestamo("27427864", "CASTILLO TERRONES, JOSE PEDRO");
        BigDecimal desactualizada = deudaTotal(p).add(new BigDecimal("1.00"));

        assertThatThrownBy(() -> pagoService.cancelarAnticipado(p.getId(), MedioPago.EFECTIVO, null, "asesor.trujillo", desactualizada))
                .isInstanceOf(NegocioException.class);
        assertThatThrownBy(() -> pagoService.registrarPago(p.getId(), new BigDecimal("10.00"), MedioPago.EFECTIVO, null,
                "asesor.trujillo", desactualizada))
                .isInstanceOf(NegocioException.class);
    }

    @Test
    @DisplayName("Caja: tras cerrar la caja del día la sucursal no admite más cobros")
    void noSeCobraConCajaCerrada() {
        Prestamo p = crearPrestamo("27427864", "CASTILLO TERRONES, JOSE PEDRO");
        cajaHermesService.registrarRecepcionHermes(RecepcionHermesRequestDTO.builder()
                .codigoRemesa("HERMES-TRU-CIERRE")
                .montoApto(new BigDecimal("50000.00"))
                .montoObservado(BigDecimal.ZERO)
                .build(), "asesor.trujillo");
        cajaHermesService.cerrarCaja(null, "fin del día", "asesor.trujillo");

        assertThatThrownBy(() -> pagoService.pagarSiguienteCuota(p.getId(), "asesor.trujillo"))
                .isInstanceOf(NegocioException.class)
                .hasMessageContaining("caja");
    }

    @Test
    @DisplayName("Desembolso: sin caja abierta en la sucursal no se puede desembolsar")
    void desembolsoExigeCajaAbierta() {
        Sucursal trujillo = usuarioRepository.findByUsername("asesor.trujillo").orElseThrow().getSucursal();

        assertThatThrownBy(() -> cajaHermesService.verificarYDescontarSaldoCaja(trujillo.getId(), new BigDecimal("1000.00")))
                .isInstanceOf(NegocioException.class)
                .hasMessageContaining("no está abierta");

        cajaHermesService.registrarRecepcionHermes(RecepcionHermesRequestDTO.builder()
                .codigoRemesa("HERMES-TRU-DESEMBOLSO")
                .montoApto(new BigDecimal("50000.00"))
                .montoObservado(BigDecimal.ZERO)
                .build(), "asesor.trujillo");
        cajaHermesService.verificarYDescontarSaldoCaja(trujillo.getId(), new BigDecimal("1000.00"));
        assertThat(cajaHermesService.obtenerEstadoCaja("asesor.trujillo").getSaldoDisponible())
                .isEqualByComparingTo(new BigDecimal("49000.00"));
    }

    @Test
    @DisplayName("Caja e incidencias: un asesor solo ve las de su sucursal aunque pida otra")
    void asesorSoloVeSuSucursal() {
        Sucursal trujillo = usuarioRepository.findByUsername("asesor.trujillo").orElseThrow().getSucursal();
        Sucursal piura = usuarioRepository.findByUsername("asesor.piura").orElseThrow().getSucursal();
        cajaHermesService.registrarRecepcionHermes(RecepcionHermesRequestDTO.builder()
                .codigoRemesa("HERMES-TRU-OBS")
                .montoApto(new BigDecimal("40000.00"))
                .montoObservado(new BigDecimal("10000.00"))
                .motivo("Billetes deteriorados")
                .build(), "asesor.trujillo");

        CajaEstadoResponseDTO vistaPiura = cajaHermesService.obtenerEstadoCaja(trujillo.getId(), "asesor.piura");
        assertThat(vistaPiura.getSucursalId()).isEqualTo(piura.getId());

        List<IncidenciaHermesDTO> deAsesorPiura = cajaHermesService.listarIncidencias(null, trujillo.getId(), "asesor.piura");
        assertThat(deAsesorPiura).isEmpty();
        List<IncidenciaHermesDTO> deGerente = cajaHermesService.listarIncidencias(null, trujillo.getId(), "gerente");
        assertThat(deGerente).hasSize(1);
    }

    @Test
    @DisplayName("Sesión: si el gerente desactiva a un asesor, su sesión abierta deja de valer (401)")
    void sesionDeUsuarioDesactivadoQuedaInvalidada() throws Exception {
        MockHttpSession session = sesion("asesor.piura");
        mockMvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk());

        Usuario piura = usuarioRepository.findByUsername("asesor.piura").orElseThrow();
        piura.setActivo(false);
        usuarioRepository.save(piura);

        mockMvc.perform(get("/api/prestamo/cartera").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Simulación: plazo fuera de 1..60 o monto fuera de rango responde 400")
    void simularValidaEntradas() throws Exception {
        MockHttpSession session = sesion("asesor.trujillo");
        mockMvc.perform(get("/api/prestamo/simular").param("capital", "1000").param("plazoMeses", "0").session(session))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/prestamo/simular").param("capital", "50000").param("plazoMeses", "12").session(session))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/prestamo/simular").param("capital", "1000").param("plazoMeses", "12").session(session))
                .andExpect(status().isOk());
    }
}
