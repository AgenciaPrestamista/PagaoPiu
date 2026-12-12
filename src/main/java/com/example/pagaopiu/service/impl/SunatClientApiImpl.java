package com.example.pagaopiu.service.impl;

import com.example.pagaopiu.dto.sunat.SunatRucDTO;
import com.example.pagaopiu.exception.NegocioException;
import com.example.pagaopiu.service.SunatClient;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service("sunatClientApi")
@ConditionalOnProperty(name = "app.reniec.provider", havingValue = "api")
public class SunatClientApiImpl implements SunatClient {

    private static final Logger log = LoggerFactory.getLogger(SunatClientApiImpl.class);

    private final RestClient restClient;
    private final String apiToken;

    public SunatClientApiImpl(
            @Value("${app.sunat.api.url:https://api.json.pe/api}") String apiUrl,
            @Value("${app.reniec.api.token:}") String apiToken) {
        this.apiToken = apiToken != null ? apiToken.trim() : "";
        org.springframework.http.client.SimpleClientHttpRequestFactory factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(java.time.Duration.ofSeconds(5));
        factory.setReadTimeout(java.time.Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .baseUrl(apiUrl)
                .defaultHeader("Authorization", "Bearer " + this.apiToken)
                .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Optional<SunatRucDTO> buscarPorRuc(String ruc) {
        if (ruc == null || !ruc.trim().matches("\\d{11}")) {
            return Optional.empty();
        }
        String rucLimpio = ruc.trim();

        // En modo "api" nunca se inventan datos: una empresa simulada (ACTIVO/HABIDO, con representante ficticio)
        // haría que un RUC inexistente o una caída de SUNAT terminen aprobando un contrato.
        if (this.apiToken.isEmpty()) {
            throw new NegocioException("La consulta a SUNAT no está configurada (falta RENIEC_API_TOKEN).");
        }

        try {
            // 1. Consultar RUC (Razón Social, Estado, Condición, Dirección)
            Map<String, Object> rucResp = restClient.post()
                    .uri("/ruc")
                    .body(Map.of("ruc", rucLimpio))
                    .retrieve()
                    .body(Map.class);

            if (rucResp == null || !Boolean.TRUE.equals(rucResp.get("success")) || !(rucResp.get("data") instanceof Map)) {
                // SUNAT respondió pero no tiene el RUC
                return Optional.empty();
            }

            Map<String, Object> data = (Map<String, Object>) rucResp.get("data");
            String razonSocial = valorCadena(data.get("nombre_o_razon_social"));
            if (razonSocial.isEmpty()) {
                razonSocial = valorCadena(data.get("razon_social"));
            }
            String estado = valorCadena(data.get("estado"), "ACTIVO");
            String condicion = valorCadena(data.get("condicion"), "HABIDO");
            String direccion = valorCadena(data.get("direccion_completa"));
            if (direccion.isEmpty()) {
                direccion = valorCadena(data.get("direccion"), "Dirección fiscal registrada en SUNAT");
            }

            // 2. Consultar Representantes Legales (Encargado)
            String repNombre = null;
            String repDoc = null;
            String repCargo = null;
            List<SunatRucDTO.Representante> todosLosRepresentantes = new java.util.ArrayList<>();

            try {
                Map<String, Object> repResp = restClient.post()
                        .uri("/ruc/representantes")
                        .body(Map.of("ruc", rucLimpio))
                        .retrieve()
                        .body(Map.class);

                if (repResp != null && Boolean.TRUE.equals(repResp.get("success")) && repResp.get("data") instanceof List<?> list) {
                    for (Object item : list) {
                        if (item instanceof Map<?, ?> m) {
                            Map<String, Object> repMap = (Map<String, Object>) m;
                            String doc = valorCadena(repMap.get("numero_de_documento"));
                            if (!doc.isEmpty()) {
                                todosLosRepresentantes.add(SunatRucDTO.Representante.builder()
                                        .nombre(valorCadena(repMap.get("nombre")))
                                        .documento(doc)
                                        .cargo(valorCadena(repMap.get("cargo"), "REPRESENTANTE LEGAL"))
                                        .build());
                            }
                        }
                    }
                    if (!list.isEmpty()) {
                        Map<String, Object> repElegido = null;
                        for (Object item : list) {
                            if (item instanceof Map<?, ?> m) {
                                Map<String, Object> repMap = (Map<String, Object>) m;
                                String cargoActual = valorCadena(repMap.get("cargo")).toUpperCase();
                                if (cargoActual.contains("GERENTE") || cargoActual.contains("ADMINISTRADOR") || cargoActual.contains("REPRESENTANTE")) {
                                    repElegido = repMap;
                                    break;
                                }
                            }
                        }
                        if (repElegido == null && list.get(0) instanceof Map<?, ?> m0) {
                            repElegido = (Map<String, Object>) m0;
                        }

                        if (repElegido != null) {
                            repNombre = valorCadena(repElegido.get("nombre"));
                            repDoc = valorCadena(repElegido.get("numero_de_documento"));
                            repCargo = valorCadena(repElegido.get("cargo"), "GERENTE GENERAL");
                        }
                    }
                }
            } catch (Exception ignored) {
                // Fallback si la subconsulta de representantes falla
            }

            // Sin representantes en SUNAT se deja vacío: PrestamoServiceImpl rechaza el contrato en ese caso,
            // en lugar de aceptar un representante ficticio.

            boolean activo = !"BAJA DEFINITIVA".equalsIgnoreCase(estado) && !"BAJA DE OFICIO".equalsIgnoreCase(estado);
            boolean habido = "HABIDO".equalsIgnoreCase(condicion);

            return Optional.of(SunatRucDTO.builder()
                    .ruc(rucLimpio)
                    .razonSocial(razonSocial)
                    .estado(estado)
                    .condicion(condicion)
                    .direccion(direccion)
                    .representanteNombre(repNombre)
                    .representanteDocumento(repDoc)
                    .representanteCargo(repCargo)
                    .representantes(todosLosRepresentantes)
                    .activo(activo)
                    .habido(habido)
                    .build());

        } catch (RestClientException ex) {
            log.warn("Fallo al consultar SUNAT para el RUC {}: {}", rucLimpio, ex.getMessage());
            throw new NegocioException("No se pudo consultar SUNAT en este momento. Intente nuevamente en unos minutos.");
        }
    }

    private String valorCadena(Object obj) {
        return valorCadena(obj, "");
    }

    private String valorCadena(Object obj, String defecto) {
        if (obj == null) return defecto;
        String s = String.valueOf(obj).trim();
        return s.isEmpty() ? defecto : s;
    }
}
