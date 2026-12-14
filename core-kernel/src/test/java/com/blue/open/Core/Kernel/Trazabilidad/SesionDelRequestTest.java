package com.blue.open.Core.Kernel.Trazabilidad;

import com.blue.open.Core.Kernel.Puertos.ResolutorDeSesion;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SesionDelRequestTest {

    private static final String UUID_EXISTENTE = "3f2a9c1e-5b7d-4e8f-9a1b-2c3d4e5f6a7b";

    private SesionDelRequest crear(ResolutorDeSesion... resolutores) {
        @SuppressWarnings("unchecked")
        ObjectProvider<ResolutorDeSesion> proveedor = mock(ObjectProvider.class);
        when(proveedor.orderedStream()).thenAnswer(i -> Stream.of(resolutores));
        return new SesionDelRequest(proveedor);
    }

    private MockHttpServletRequest requestConHeader(String nombre, String valor) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/algo");
        request.addHeader(nombre, valor);
        return request;
    }

    @Test
    void sinCredencial_generaUnaSesionAnonimaYEmiteLaCookieHttpOnly() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        Optional<String> sessionId = crear().resolver(new MockHttpServletRequest("GET", "/api/algo"), response);

        assertTrue(SessionContext.esUuid(sessionId.orElseThrow()));
        String cookie = response.getHeader(HttpHeaders.SET_COOKIE);
        assertTrue(cookie.startsWith("session_id=" + sessionId.get()));
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("Secure"));
        assertTrue(cookie.contains("SameSite=Lax"));
        assertTrue(cookie.contains("Path=/"));
        assertFalse(cookie.contains("Max-Age"));
    }

    @Test
    void sinCredencial_conLaCookieAnonimaReutilizaElIdYNoEmiteOtra() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/algo");
        request.setCookies(new Cookie("session_id", UUID_EXISTENTE));
        MockHttpServletResponse response = new MockHttpServletResponse();

        Optional<String> sessionId = crear().resolver(request, response);

        assertEquals(UUID_EXISTENTE, sessionId.orElseThrow());
        assertNull(response.getHeader(HttpHeaders.SET_COOKIE));
    }

    @Test
    void sinCredencial_unaCookieQueNoEsUuidSeReemplazaPorUnaNueva() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/algo");
        request.setCookies(new Cookie("session_id", "forjado-no-uuid"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        Optional<String> sessionId = crear().resolver(request, response);

        assertTrue(SessionContext.esUuid(sessionId.orElseThrow()));
        assertTrue(response.getHeader(HttpHeaders.SET_COOKIE).contains(sessionId.get()));
    }

    @Test
    void sinCredencial_unXSessionIdDelClienteSeIgnora() {
        MockHttpServletRequest request = requestConHeader(SessionContext.SESSION_ID_ENCABEZADO, UUID_EXISTENTE);
        MockHttpServletResponse response = new MockHttpServletResponse();

        Optional<String> sessionId = crear().resolver(request, response);

        assertNotEquals(UUID_EXISTENTE, sessionId.orElseThrow());
    }

    @Test
    void sinCredencial_unPreflightDeCorsNoAbreSesion() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        Optional<String> sessionId = crear().resolver(new MockHttpServletRequest("OPTIONS", "/api/algo"), response);

        assertTrue(sessionId.isEmpty());
        assertNull(response.getHeader(HttpHeaders.SET_COOKIE));
    }

    @Test
    void sinCredencial_losEndpointsDeActuatorNoAbrenSesionNiEmitenCookie() {
        for (String ruta : List.of("/actuator", "/actuator/health", "/actuator/health/liveness")) {
            MockHttpServletResponse response = new MockHttpServletResponse();

            Optional<String> sessionId = crear().resolver(new MockHttpServletRequest("GET", ruta), response);

            assertTrue(sessionId.isEmpty(), ruta);
            assertNull(response.getHeader(HttpHeaders.SET_COOKIE), ruta);
        }
    }

    @Test
    void sinCredencial_actuatorSeDetectaSinElContextPathYNoPorPrefijoDeTexto() {
        MockHttpServletRequest conContexto = new MockHttpServletRequest("GET", "/api/actuator/health");
        conContexto.setContextPath("/api");
        MockHttpServletRequest otraRuta = new MockHttpServletRequest("GET", "/actuatorX/algo");

        assertTrue(crear().resolver(conContexto, new MockHttpServletResponse()).isEmpty());
        assertTrue(crear().resolver(otraRuta, new MockHttpServletResponse()).isPresent());
    }

    @Test
    void sinCredencial_conLaCookieDeshabilitadaNoHaySesion() {
        SesionDelRequest sesion = crear();
        ReflectionTestUtils.setField(sesion, "habilitada", false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertTrue(sesion.resolver(new MockHttpServletRequest("GET", "/api/algo"), response).isEmpty());
        assertNull(response.getHeader(HttpHeaders.SET_COOKIE));
    }

    @Test
    void sinCredencial_laCookieRespetaSecureSameSiteYDominioConfigurados() {
        SesionDelRequest sesion = crear();
        ReflectionTestUtils.setField(sesion, "secure", false);
        ReflectionTestUtils.setField(sesion, "sameSite", "None");
        ReflectionTestUtils.setField(sesion, "dominio", "ejemplo.com");
        MockHttpServletResponse response = new MockHttpServletResponse();

        sesion.resolver(new MockHttpServletRequest("GET", "/api/algo"), response);

        String cookie = response.getHeader(HttpHeaders.SET_COOKIE);
        assertFalse(cookie.contains("Secure"));
        assertTrue(cookie.contains("SameSite=None"));
        assertTrue(cookie.contains("Domain=ejemplo.com"));
    }

    @Test
    void conCredencial_ganaElPrimerResolutorQueResponde() {
        ResolutorDeSesion sinRespuesta = request -> Optional.empty();
        ResolutorDeSesion primero = request -> Optional.of("sid-del-token");
        ResolutorDeSesion segundo = request -> Optional.of("otro");
        MockHttpServletResponse response = new MockHttpServletResponse();

        Optional<String> sessionId = crear(sinRespuesta, primero, segundo)
                .resolver(requestConHeader("Authorization", "Bearer abc"), response);

        assertEquals("sid-del-token", sessionId.orElseThrow());
        assertNull(response.getHeader(HttpHeaders.SET_COOKIE));
    }

    @Test
    void conCredencial_sinResolutorQueResponda_noHaySesionNiCookieAnonima() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        Optional<String> sessionId = crear(request -> Optional.empty())
                .resolver(requestConHeader("Authorization", "Basic dXN1YXJpbzpjbGF2ZQ=="), response);

        assertTrue(sessionId.isEmpty());
        assertNull(response.getHeader(HttpHeaders.SET_COOKIE));
    }

    @Test
    void conCredencialEnLaCookieDeAcceso_tambienEsUnRequestConCredencial() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/algo");
        request.setCookies(new Cookie("access_token", "jwt"), new Cookie("session_id", UUID_EXISTENTE));
        MockHttpServletResponse response = new MockHttpServletResponse();

        Optional<String> sessionId = crear(r -> Optional.empty()).resolver(request, response);

        assertTrue(sessionId.isEmpty());
        assertNull(response.getHeader(HttpHeaders.SET_COOKIE));
    }

    @Test
    void conCredencial_unIdInseguroDeUnResolutorSeDescarta() {
        ResolutorDeSesion forjado = request -> Optional.of("id\nforjado");
        ResolutorDeSesion bueno = request -> Optional.of("sid-valido");

        Optional<String> sessionId = crear(forjado, bueno)
                .resolver(requestConHeader("Authorization", "Bearer abc"), new MockHttpServletResponse());

        assertEquals("sid-valido", sessionId.orElseThrow());
    }

    @Test
    void conCredencial_unResolutorQueFallaNoTiraElRequest() {
        ResolutorDeSesion roto = request -> {
            throw new IllegalStateException("base caida");
        };
        ResolutorDeSesion bueno = request -> Optional.of("sid-valido");

        Optional<String> sessionId = crear(roto, bueno)
                .resolver(requestConHeader("Authorization", "Bearer abc"), new MockHttpServletResponse());

        assertEquals("sid-valido", sessionId.orElseThrow());
    }

    @Test
    void conCredencial_losResolutoresSeRecorrenEnElOrdenDelProveedor() {
        List<String> orden = new ArrayList<>();
        ResolutorDeSesion a = request -> {
            orden.add("a");
            return Optional.empty();
        };
        ResolutorDeSesion b = request -> {
            orden.add("b");
            return Optional.empty();
        };

        crear(a, b).resolver(requestConHeader("Authorization", "Bearer abc"), new MockHttpServletResponse());

        assertEquals(List.of("a", "b"), orden);
    }

    @Test
    void laConfiguracionDeLaCookieTomaPorDefectoLasPropiedadesDeLasCookiesDeLosProtocolos() {
        new ApplicationContextRunner()
                .withBean(SesionDelRequest.class)
                .withPropertyValues("core.protocolo.cookie.secure=false", "core.protocolo.cookie.same-site=None",
                        "core.protocolo.cookie.dominio=ejemplo.com")
                .run(contexto -> {
                    SesionDelRequest sesion = contexto.getBean(SesionDelRequest.class);
                    assertEquals(false, ReflectionTestUtils.getField(sesion, "secure"));
                    assertEquals("None", ReflectionTestUtils.getField(sesion, "sameSite"));
                    assertEquals("ejemplo.com", ReflectionTestUtils.getField(sesion, "dominio"));
                });
    }

    @Test
    void laPropiedadPropiaDeLaSesionGanaSobreLaDeLosProtocolos() {
        new ApplicationContextRunner()
                .withBean(SesionDelRequest.class)
                .withPropertyValues("core.protocolo.cookie.secure=false", "core.sesion.cookie.secure=true",
                        "core.sesion.cookie.habilitada=false")
                .run(contexto -> {
                    SesionDelRequest sesion = contexto.getBean(SesionDelRequest.class);
                    assertEquals(true, ReflectionTestUtils.getField(sesion, "secure"));
                    assertEquals(false, ReflectionTestUtils.getField(sesion, "habilitada"));
                });
    }

    @Test
    void sinPropiedadesLosDefaultsSonSecureLaxYSinDominio() {
        new ApplicationContextRunner()
                .withBean(SesionDelRequest.class)
                .run(contexto -> {
                    SesionDelRequest sesion = contexto.getBean(SesionDelRequest.class);
                    assertEquals(true, ReflectionTestUtils.getField(sesion, "secure"));
                    assertEquals("Lax", ReflectionTestUtils.getField(sesion, "sameSite"));
                    assertEquals("", ReflectionTestUtils.getField(sesion, "dominio"));
                    assertEquals(true, ReflectionTestUtils.getField(sesion, "habilitada"));
                });
    }
}
