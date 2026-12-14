package com.blue.open.Core.Protocolo.Jwt;

import com.blue.open.Core.Identity.Service.CookiesDeSesion;
import com.blue.open.Core.Kernel.Puertos.ResolutorDeSesion;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Resolutor de sesion del protocolo JWT: el sessionId de un request es el claim sid de su access token HS256.
 * Dependencias externas: ninguna (valida la firma con jwt.secreto, sin base de datos).
 * Recibe: el request. Lee el Bearer del header Authorization o, sin ese header, la cookie access_token.
 * Responde: el sid de un token propio con firma valida (aunque este vencido), o vacio si el token es de otro protocolo,
 * es invalido o no trae sid. El Core 4.2.0 todavia no emite el sid: lo agrega al access token el proyecto que lo necesite
 * (ver el changelog 4.2.0).
 */
@Component
@Order(10)
@RequiredArgsConstructor
public class ResolutorDeSesionJwt implements ResolutorDeSesion {

    private final AuthJwtService authJwtService;

    @Override
    public Optional<String> resolver(HttpServletRequest request) {
        return tokenDelRequest(request).flatMap(authJwtService::sessionIdDelAccessToken);
    }

    // Bearer del header; sin header Authorization, la cookie access_token. Un header de otro esquema (Basic) no tiene token
    private Optional<String> tokenDelRequest(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization != null) {
            if (!authorization.startsWith("Bearer ")) {
                return Optional.empty();
            }
            return Optional.of(authorization.substring(7));
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie cookie : cookies) {
            if (CookiesDeSesion.ACCESS_TOKEN.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return Optional.of(cookie.getValue());
            }
        }
        return Optional.empty();
    }
}
