package com.blue.open.Core.Kernel.Trazabilidad;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionContextTest {

    @AfterEach
    void limpiar() {
        MDC.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void generar_devuelveUnUuidDistintoCadaVez() {
        String primero = SessionContext.generar();

        assertTrue(SessionContext.esUuid(primero));
        assertNotEquals(primero, SessionContext.generar());
    }

    @Test
    void esUuid_rechazaLoQueNoEsUnUuidEnMinusculas() {
        assertFalse(SessionContext.esUuid(null));
        assertFalse(SessionContext.esUuid("forjado"));
        assertFalse(SessionContext.esUuid("3F2A9C1E-5B7D-4E8F-9A1B-2C3D4E5F6A7B"));
        assertTrue(SessionContext.esUuid("3f2a9c1e-5b7d-4e8f-9a1b-2c3d4e5f6a7b"));
    }

    @Test
    void esSeguro_rechazaSaltosDeLineaEspaciosYLargosExcesivos() {
        assertTrue(SessionContext.esSeguro("abc-123_x.y:z"));
        assertFalse(SessionContext.esSeguro(null));
        assertFalse(SessionContext.esSeguro(""));
        assertFalse(SessionContext.esSeguro("id\nforjado"));
        assertFalse(SessionContext.esSeguro("con espacio"));
        assertFalse(SessionContext.esSeguro("a".repeat(129)));
    }

    @Test
    void derivarDeCredencial_esEstableYNoContieneLaCredencial() {
        String id = SessionContext.derivarDeCredencial("token-secreto");

        assertEquals(id, SessionContext.derivarDeCredencial("token-secreto"));
        assertNotEquals(id, SessionContext.derivarDeCredencial("otro-token"));
        assertTrue(SessionContext.esUuid(id));
        assertFalse(id.contains("secreto"));
    }

    @Test
    void establecer_poneElIdEnElMdcYRestaurarDejaElAnterior() {
        MDC.put(SessionContext.SESSION_ID_CLAVE, "anterior");

        String anterior = SessionContext.establecer("nuevo");

        assertEquals("anterior", anterior);
        assertEquals("nuevo", SessionContext.actual());
        SessionContext.restaurar(anterior);
        assertEquals("anterior", SessionContext.actual());
    }

    @Test
    void restaurar_sinSesionAnteriorSacaLaClaveDelMdc() {
        String anterior = SessionContext.establecer("nuevo");

        assertNull(anterior);
        SessionContext.restaurar(anterior);
        assertNull(MDC.get(SessionContext.SESSION_ID_CLAVE));
    }

    @Test
    void establecerNull_sacaLaClaveDelMdc() {
        MDC.put(SessionContext.SESSION_ID_CLAVE, "anterior");

        SessionContext.establecer(null);

        assertNull(SessionContext.actual());
    }

    @Test
    void reemplazar_cambiaElMdcYElHeaderDeLaRespuestaEnCurso() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setHeader(SessionContext.SESSION_ID_ENCABEZADO, "anonima");
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest(), response));

        SessionContext.reemplazar("sesion-del-login");

        assertEquals("sesion-del-login", SessionContext.actual());
        assertEquals("sesion-del-login", response.getHeader(SessionContext.SESSION_ID_ENCABEZADO));
    }

    @Test
    void reemplazar_sinRequestEnCursoSoloTocaElMdc() {
        SessionContext.reemplazar("sesion-del-login");

        assertEquals("sesion-del-login", SessionContext.actual());
    }

    @Test
    void reemplazar_rechazaUnIdInseguro() {
        assertThrows(IllegalArgumentException.class, () -> SessionContext.reemplazar("id\nforjado"));
        assertNull(SessionContext.actual());
    }
}
