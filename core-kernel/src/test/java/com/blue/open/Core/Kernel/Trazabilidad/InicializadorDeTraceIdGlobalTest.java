package com.blue.open.Core.Kernel.Trazabilidad;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class InicializadorDeTraceIdGlobalTest {

    private final InicializadorDeTraceIdGlobal inicializador = new InicializadorDeTraceIdGlobal();

    @AfterEach
    void limpiar() {
        MDC.clear();
    }

    // Corre la tarea decorada en otro hilo y espera a que termine
    private void correrEnOtroHilo(Runnable decorada) throws InterruptedException {
        Thread hilo = new Thread(decorada);
        hilo.start();
        hilo.join();
    }

    @Test
    void decorate_propagaElSessionIdYElTraceIdAlHiloAsincronico() throws Exception {
        MDC.put(TraceContext.TRACE_ID_CLAVE, "trace-1");
        MDC.put(SessionContext.SESSION_ID_CLAVE, "sesion-1");
        AtomicReference<String[]> visto = new AtomicReference<>();

        correrEnOtroHilo(inicializador.decorate(
                () -> visto.set(new String[]{MDC.get("traceId"), MDC.get("sessionId")})));

        assertEquals("trace-1", visto.get()[0]);
        assertEquals("sesion-1", visto.get()[1]);
    }

    @Test
    void decorate_sinSessionIdEnElPadreElHiloQuedaSinSessionIdYConTraceId() throws Exception {
        AtomicReference<String[]> visto = new AtomicReference<>();

        correrEnOtroHilo(inicializador.decorate(
                () -> visto.set(new String[]{MDC.get("traceId"), MDC.get("sessionId")})));

        assertNotNull(visto.get()[0]);
        assertNull(visto.get()[1]);
    }

    @Test
    void decorate_alTerminarRestauraElMdcDelHiloQueEjecuta() {
        MDC.put(SessionContext.SESSION_ID_CLAVE, "sesion-del-padre");
        Runnable decorada = inicializador.decorate(() -> { });
        MDC.put(SessionContext.SESSION_ID_CLAVE, "sesion-del-hilo");

        decorada.run();

        assertEquals("sesion-del-hilo", MDC.get(SessionContext.SESSION_ID_CLAVE));
    }

    @Test
    void contextInitializedYDestroyed_sacanElTraceIdYElSessionIdDelMdc() {
        MDC.put(TraceContext.TRACE_ID_CLAVE, "trace-1");
        MDC.put(SessionContext.SESSION_ID_CLAVE, "sesion-1");

        inicializador.contextInitialized(null);

        assertNull(MDC.get(TraceContext.TRACE_ID_CLAVE));
        assertNull(MDC.get(SessionContext.SESSION_ID_CLAVE));

        MDC.put(SessionContext.SESSION_ID_CLAVE, "sesion-2");
        inicializador.contextDestroyed(null);

        assertNull(MDC.get(SessionContext.SESSION_ID_CLAVE));
    }
}
