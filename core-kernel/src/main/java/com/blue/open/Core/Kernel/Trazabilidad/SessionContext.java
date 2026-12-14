package com.blue.open.Core.Kernel.Trazabilidad;

import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Reglas comunes del identificador de sesion (sessionId), gemelo de {@link TraceContext}: el traceId identifica un
 * request, el sessionId identifica todos los requests de una misma sesion de un usuario (login, o navegador anonimo).
 * Nunca lo inventa el cliente: lo genera el back o sale de una credencial que el back valido.
 * Dependencias externas: ninguna. Responde siempre con un valor apto para logs y headers.
 */
public final class SessionContext {

    public static final String SESSION_ID_ENCABEZADO = "X-Session-Id";
    public static final String SESSION_ID_CLAVE = "sessionId";

    // Cookie HttpOnly de la sesion anonima (request sin credencial)
    public static final String COOKIE_ANONIMA = "session_id";

    private static final Pattern SESSION_ID_SEGURO = Pattern.compile("^[A-Za-z0-9._:-]{1,128}$");
    private static final Pattern UUID_TEXTO = Pattern.compile(
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    private SessionContext() {
    }

    // Genera el identificador de una sesion nueva (UUID v4)
    public static String generar() {
        return UUID.randomUUID().toString();
    }

    // true si el texto es un UUID en minusculas, que es el formato de los ids que genera el back
    public static boolean esUuid(String sessionId) {
        return sessionId != null && UUID_TEXTO.matcher(sessionId).matches();
    }

    // true si el id es apto para un log y un header (sin saltos de linea ni caracteres raros). Lo exige el filtro a
    // todo id que le entrega un ResolutorDeSesion, para que un claim de otro sistema no pueda falsear una linea de log
    public static boolean esSeguro(String sessionId) {
        return sessionId != null && SESSION_ID_SEGURO.matcher(sessionId).matches();
    }

    // Deriva un id estable a partir de una credencial opaca (por ejemplo, el token de un SSO): los primeros 16 bytes
    // de su SHA-256 con formato UUID. La credencial no se puede recuperar del id. Mismo token, mismo id
    public static String derivarDeCredencial(String credencial) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(credencial.getBytes(StandardCharsets.UTF_8));
            long alto = 0;
            long bajo = 0;
            for (int i = 0; i < 8; i++) {
                alto = (alto << 8) | (hash[i] & 0xff);
                bajo = (bajo << 8) | (hash[i + 8] & 0xff);
            }
            return new UUID(alto, bajo).toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }

    // sessionId del request actual (MDC), o null si no hay sesion
    public static String actual() {
        return MDC.get(SESSION_ID_CLAVE);
    }

    // Pone el sessionId en el MDC y responde el que habia, para restaurarlo con restaurar() al terminar. Un
    // sessionId null saca la clave del MDC
    public static String establecer(String sessionId) {
        String anterior = MDC.get(SESSION_ID_CLAVE);
        poner(sessionId);
        return anterior;
    }

    // Deja en el MDC el sessionId que devolvio establecer(): el anterior, o ninguno si no habia (no borra a secas)
    public static void restaurar(String anterior) {
        poner(anterior);
    }

    // Cambia la sesion del request en curso: para un caso de uso que crea una sesion nueva (el login). Pone el id en el
    // MDC (el resto de los logs del request lo llevan) y en el header X-Session-Id de la respuesta, pisando el que
    // puso el filtro. Sin request en curso (hilo asincronico) solo toca el MDC. La respuesta tiene que no estar
    // confirmada todavia
    public static void reemplazar(String sessionId) {
        if (!esSeguro(sessionId)) {
            throw new IllegalArgumentException("sessionId invalido");
        }
        poner(sessionId);
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes atributos) {
            HttpServletResponse response = atributos.getResponse();
            if (response != null && !response.isCommitted()) {
                response.setHeader(SESSION_ID_ENCABEZADO, sessionId);
            }
        }
    }

    private static void poner(String sessionId) {
        if (sessionId == null) {
            MDC.remove(SESSION_ID_CLAVE);
            return;
        }
        MDC.put(SESSION_ID_CLAVE, sessionId);
    }
}
