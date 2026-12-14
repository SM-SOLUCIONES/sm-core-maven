package com.blue.open.Core.Kernel.Trazabilidad;

import com.blue.open.Core.Kernel.Puertos.ProveedorDeConfiguracion;
import com.blue.open.Core.Kernel.Puertos.ResolutorDeSesion;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RequestLoggingFilterTest {

    private static final String UUID_EXISTENTE = "3f2a9c1e-5b7d-4e8f-9a1b-2c3d4e5f6a7b";

    @AfterEach
    void limpiar() {
        MDC.clear();
    }

    private RequestLoggingFilter crearFiltro(ResolutorDeSesion... resolutores) {
        @SuppressWarnings("unchecked")
        ObjectProvider<ResolutorDeSesion> proveedorDeResolutores = mock(ObjectProvider.class);
        when(proveedorDeResolutores.orderedStream()).thenAnswer(i -> Stream.of(resolutores));
        @SuppressWarnings("unchecked")
        ObjectProvider<ProveedorDeConfiguracion> proveedorDeConfiguracion = mock(ObjectProvider.class);
        return new RequestLoggingFilter(proveedorDeConfiguracion, mock(SanitizadorDeLogs.class),
                new SesionDelRequest(proveedorDeResolutores));
    }

    @Test
    void sinCredencial_laRespuestaLlevaElHeaderYElMdcTieneElIdDuranteElRequest() throws Exception {
        List<String> sessionIdsEnElMdc = new ArrayList<>();
        FilterChain cadena = (request, response) -> sessionIdsEnElMdc.add(MDC.get("sessionId"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        crearFiltro().doFilter(new MockHttpServletRequest("GET", "/api/algo"), response, cadena);

        String header = response.getHeader("X-Session-Id");
        assertTrue(SessionContext.esUuid(header));
        assertEquals(List.of(header), sessionIdsEnElMdc);
        assertTrue(response.getHeader(HttpHeaders.SET_COOKIE).contains("session_id=" + header));
    }

    @Test
    void laRespuestaDeUnErrorTambienLlevaElHeader() throws Exception {
        FilterChain cadena = (request, response) -> ((HttpServletResponse) response).setStatus(500);
        MockHttpServletResponse response = new MockHttpServletResponse();

        crearFiltro().doFilter(new MockHttpServletRequest("GET", "/api/algo"), response, cadena);

        assertEquals(500, response.getStatus());
        assertTrue(SessionContext.esUuid(response.getHeader("X-Session-Id")));
    }

    @Test
    void elMismoNavegadorMantieneLaSesionEnVariosRequests() throws Exception {
        RequestLoggingFilter filtro = crearFiltro();
        MockHttpServletResponse primera = new MockHttpServletResponse();
        filtro.doFilter(new MockHttpServletRequest("GET", "/api/a"), primera, (req, res) -> { });
        String sessionId = primera.getHeader("X-Session-Id");

        MockHttpServletRequest segundoRequest = new MockHttpServletRequest("GET", "/api/b");
        segundoRequest.setCookies(new Cookie("session_id", sessionId));
        MockHttpServletResponse segunda = new MockHttpServletResponse();
        filtro.doFilter(segundoRequest, segunda, (req, res) -> { });

        assertEquals(sessionId, segunda.getHeader("X-Session-Id"));
        assertNull(segunda.getHeader(HttpHeaders.SET_COOKIE));
    }

    @Test
    void unXSessionIdQueMandaElClienteSeIgnora() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/algo");
        request.addHeader("X-Session-Id", UUID_EXISTENTE);
        MockHttpServletResponse response = new MockHttpServletResponse();

        crearFiltro().doFilter(request, response, (req, res) -> { });

        assertNotEquals(UUID_EXISTENTE, response.getHeader("X-Session-Id"));
    }

    @Test
    void conCredencial_elIdSaleDelResolutorYNoSeEmiteCookieAnonima() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/algo");
        request.addHeader("Authorization", "Bearer abc");
        MockHttpServletResponse response = new MockHttpServletResponse();
        List<String> sessionIdsEnElMdc = new ArrayList<>();

        crearFiltro(r -> Optional.of("sid-del-token"))
                .doFilter(request, response, (req, res) -> sessionIdsEnElMdc.add(MDC.get("sessionId")));

        assertEquals("sid-del-token", response.getHeader("X-Session-Id"));
        assertEquals(List.of("sid-del-token"), sessionIdsEnElMdc);
        assertNull(response.getHeader(HttpHeaders.SET_COOKIE));
    }

    @Test
    void conCredencialSinSid_laRespuestaNoLlevaElHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/algo");
        request.addHeader("Authorization", "Bearer tokenViejoSinSid");
        MockHttpServletResponse response = new MockHttpServletResponse();
        List<String> sessionIdsEnElMdc = new ArrayList<>();

        crearFiltro(r -> Optional.empty())
                .doFilter(request, response, (req, res) -> sessionIdsEnElMdc.add(MDC.get("sessionId")));

        assertNull(response.getHeader("X-Session-Id"));
        assertEquals(1, sessionIdsEnElMdc.size());
        assertNull(sessionIdsEnElMdc.get(0));
    }

    @Test
    void alTerminarRestauraElSessionIdQueHabiaEnElMdc() throws Exception {
        MDC.put("sessionId", "del-hilo-padre");

        crearFiltro().doFilter(new MockHttpServletRequest("GET", "/api/algo"), new MockHttpServletResponse(),
                (req, res) -> { });

        assertEquals("del-hilo-padre", MDC.get("sessionId"));
    }

    @Test
    void alTerminarSinSessionIdPrevioDejaElMdcSinEl() throws Exception {
        crearFiltro().doFilter(new MockHttpServletRequest("GET", "/api/algo"), new MockHttpServletResponse(),
                (req, res) -> { });

        assertNull(MDC.get("sessionId"));
    }

    @Test
    void siElRequestFallaIgualRestauraElMdc() {
        FilterChain cadenaQueFalla = (req, res) -> {
            throw new IllegalStateException("falla");
        };

        try {
            crearFiltro().doFilter(new MockHttpServletRequest("GET", "/api/algo"), new MockHttpServletResponse(),
                    cadenaQueFalla);
        } catch (Exception esperada) {
            // la excepcion sale del filtro
        }

        assertNull(MDC.get("sessionId"));
        assertNull(MDC.get("traceId"));
    }
}
