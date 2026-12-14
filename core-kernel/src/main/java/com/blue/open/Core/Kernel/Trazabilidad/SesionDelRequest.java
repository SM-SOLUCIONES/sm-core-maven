package com.blue.open.Core.Kernel.Trazabilidad;

import com.blue.open.Core.Kernel.Puertos.ResolutorDeSesion;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Decide el sessionId de cada request (lo usa RequestLoggingFilter).
 * Con credencial (header Authorization o cookie access_token) lo resuelve el primer ResolutorDeSesion que responda un id;
 * si ninguno responde (Basic, un token emitido antes del sessionId) el request queda sin sesion. Sin credencial es un
 * usuario anonimo: se usa la cookie HttpOnly session_id y, si no existe o no es un UUID, se genera una y se emite en la
 * respuesta. Nunca se acepta un id que mande el cliente en un header. Limite conocido: el id de la cookie anonima lo guarda el
 * navegador, asi que un cliente puede presentar un UUID cualquiera en ella; es un id de correlacion para soporte, no una
 * credencial ni una prueba de identidad (no da acceso a nada). Tampoco se firma: el kernel no tiene un secreto propio.
 * Dependencias externas: los ResolutorDeSesion de los protocolos presentes (opcionales).
 * Propiedades: core.sesion.cookie.habilitada (default true; false apaga la sesion anonima), core.sesion.cookie.secure,
 * core.sesion.cookie.same-site y core.sesion.cookie.dominio (por defecto toman las core.protocolo.cookie.* equivalentes,
 * asi un proyecto configura las cookies una sola vez). La cookie anonima no lleva Max-Age: dura lo que el navegador.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SesionDelRequest {

    private static final String COOKIE_DE_ACCESO = "access_token";

    private final ObjectProvider<ResolutorDeSesion> resolutores;

    @Value("${core.sesion.cookie.habilitada:true}")
    private boolean habilitada = true;

    @Value("${core.sesion.cookie.secure:${core.protocolo.cookie.secure:true}}")
    private boolean secure = true;

    @Value("${core.sesion.cookie.same-site:${core.protocolo.cookie.same-site:Lax}}")
    private String sameSite = "Lax";

    @Value("${core.sesion.cookie.dominio:${core.protocolo.cookie.dominio:}}")
    private String dominio = "";

    // Responde el sessionId del request, o vacio si no tiene sesion. Puede agregar la cookie anonima a la respuesta, que
    // por eso tiene que no estar confirmada todavia
    public Optional<String> resolver(HttpServletRequest request, HttpServletResponse response) {
        if (tieneCredencial(request)) {
            return resolverPorCredencial(request);
        }
        return resolverAnonima(request, response);
    }

    private Optional<String> resolverPorCredencial(HttpServletRequest request) {
        for (ResolutorDeSesion resolutor : resolutores.orderedStream().toList()) {
            try {
                Optional<String> sessionId = resolutor.resolver(request);
                if (sessionId.isPresent() && SessionContext.esSeguro(sessionId.get())) {
                    return sessionId;
                }
            } catch (RuntimeException e) {
                // Un resolutor roto no puede tirar el request: queda sin sessionId
                log.warn("SesionDelRequest | resolutor {} fallo: {}", resolutor.getClass().getSimpleName(), e.toString());
            }
        }
        return Optional.empty();
    }

    private Optional<String> resolverAnonima(HttpServletRequest request, HttpServletResponse response) {
        // Un preflight de CORS no es una visita: no abre una sesion
        if (!habilitada || "OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return Optional.empty();
        }
        Optional<String> existente = leerCookie(request, SessionContext.COOKIE_ANONIMA).filter(SessionContext::esUuid);
        if (existente.isPresent()) {
            return existente;
        }
        String nuevo = SessionContext.generar();
        response.addHeader(HttpHeaders.SET_COOKIE, cookieAnonima(nuevo).toString());
        return Optional.of(nuevo);
    }

    private boolean tieneCredencial(HttpServletRequest request) {
        return request.getHeader(HttpHeaders.AUTHORIZATION) != null
                || leerCookie(request, COOKIE_DE_ACCESO).isPresent();
    }

    private Optional<String> leerCookie(HttpServletRequest request, String nombre) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie cookie : cookies) {
            if (nombre.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return Optional.of(cookie.getValue());
            }
        }
        return Optional.empty();
    }

    private ResponseCookie cookieAnonima(String sessionId) {
        ResponseCookie.ResponseCookieBuilder cookie = ResponseCookie.from(SessionContext.COOKIE_ANONIMA, sessionId)
                .httpOnly(true)
                .secure(secure)
                .sameSite(sameSite)
                .path("/");
        if (dominio != null && !dominio.isBlank()) {
            cookie.domain(dominio.trim());
        }
        return cookie.build();
    }
}
