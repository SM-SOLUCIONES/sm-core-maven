package com.blue.open.Core.Kernel.Puertos;

import jakarta.servlet.http.HttpServletRequest;

import java.util.Optional;

/**
 * Puerto que dice a que sesion pertenece un request, para el sessionId de logs, errores y del header X-Session-Id.
 * Cada protocolo de autenticacion que el proyecto use publica el suyo (core-protocolo-jwt lee el claim sid del access
 * token, core-protocolo-apikey usa el uuid del token de acceso, core-protocolo-sso el claim sid o un hash del token).
 * El filtro de trazabilidad los recorre en orden (@Order) y se queda con el primero que responde un id.
 * Un request sin credencial no pasa por aca: el filtro le asigna la sesion anonima (cookie HttpOnly session_id).
 * Dependencias externas: las de cada implementacion. Corre antes que el controller, en cada request: tiene que ser
 * barata, no escribir nada y nunca lanzar excepciones (si falla, el request queda sin sessionId).
 * Recibe: el request. Responde: el sessionId, o vacio si esta credencial no es de este resolutor o no trae sesion
 * (por ejemplo, un token emitido antes de que existiera el sessionId). Un id inseguro para un log se descarta.
 * Un resolutor solo puede responder un id que salga de una credencial verificada: nunca de un header que mande el cliente.
 */
public interface ResolutorDeSesion {

    Optional<String> resolver(HttpServletRequest request);
}
