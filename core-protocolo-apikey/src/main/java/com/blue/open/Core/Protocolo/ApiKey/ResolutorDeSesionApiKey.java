package com.blue.open.Core.Protocolo.ApiKey;

import com.blue.open.Core.Kernel.Puertos.ResolutorDeSesion;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Resolutor de sesion de los tokens de acceso personales: el sessionId de un request con un token de acceso es el uuid
 * del token (cada token es una "sesion" de un sistema que llama a la API).
 * Dependencias externas: la base de datos (auth_access_tokens, una consulta por request con token de acceso).
 * Recibe: el request, con el header Authorization Bearer. Responde: el uuid del token vigente, o vacio si el Bearer no es
 * un token de acceso (un JWT o un token de otro protocolo), no existe o esta revocado o desactivado. Nunca lanza.
 */
@Component
@Order(20)
@RequiredArgsConstructor
public class ResolutorDeSesionApiKey implements ResolutorDeSesion {

    // Forma de los tokens de acceso que genera AuthTokenService: 128 alfanumericos. Cualquier otro Bearer no se consulta
    private static final Pattern FORMA_DEL_TOKEN = Pattern.compile("[A-Za-z0-9]{128}");

    private final AccessTokenRepository repository;

    @Override
    public Optional<String> resolver(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return Optional.empty();
        }
        String token = authorization.substring(7);
        if (!FORMA_DEL_TOKEN.matcher(token).matches()) {
            return Optional.empty();
        }
        return repository.findFirstByCodigo(token)
                .filter(t -> t.getIdUsuario() != null && t.getStatus() == 0 && t.getActivo() == 1)
                .map(AccessToken::getUuid);
    }
}
