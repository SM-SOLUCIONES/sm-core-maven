package com.blue.open.Core.Protocolo.Sso;

import com.blue.open.Core.Identity.Service.CookiesDeSesion;
import com.blue.open.Core.Kernel.Puertos.ResolutorDeSesion;
import com.blue.open.Core.Kernel.Trazabilidad.SessionContext;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.util.Base64URL;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.Order;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Resolutor de sesion de Malvinas y del SSO de la empresa.
 * Malvinas (Bearer o cookie access_token con un JWT ES256): el claim sid del token, si la firma es valida; si el token no
 * trae sid, un id derivado del hash del token (SessionContext.derivarDeCredencial). El token se valida con el mismo
 * JwtDecoder que usa AuthMalvinasService: la firma se verifica dos veces por request, y las claves del JWKS quedan en cache.
 * SSO (Bearer opaco, que no es un JWT ni un token de acceso de 128 caracteres): el id derivado del hash del token, porque
 * el SSO lo valida un servicio remoto y no se lo consulta antes del controller.
 * Dependencias externas: el JwtDecoder de Malvinas, si esta configurado. Nunca lanza: un token invalido responde vacio.
 * Limite conocido: el hash cambia cada vez que el IDP o el SSO emiten un token nuevo, asi que la sesion se corta en cada
 * renovacion; solo un claim sid estable la mantiene.
 */
@Component
@Order(30)
@RequiredArgsConstructor
public class ResolutorDeSesionSso implements ResolutorDeSesion {

    private static final String CLAIM_DE_SESION = "sid";

    private static final Pattern TOKEN_DE_ACCESO_PERSONAL = Pattern.compile("[A-Za-z0-9]{128}");

    private final ObjectProvider<JwtDecoder> jwtDecoder;

    @Override
    public Optional<String> resolver(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization == null) {
            // Sin header Authorization solo Malvinas lee la cookie access_token
            return cookieDeAcceso(request).flatMap(this::deMalvinas);
        }
        if (!authorization.startsWith("Bearer ")) {
            return Optional.empty();
        }
        String token = authorization.substring(7);
        if (token.isBlank()) {
            return Optional.empty();
        }
        if (esFormatoJwt(token)) {
            return deMalvinas(token);
        }
        // Un token de acceso personal (128 alfanumericos) lo resuelve core-protocolo-apikey
        if (TOKEN_DE_ACCESO_PERSONAL.matcher(token).matches()) {
            return Optional.empty();
        }
        return Optional.of(SessionContext.derivarDeCredencial(token));
    }

    private Optional<String> deMalvinas(String token) {
        if (!esFormatoJwt(token) || !esAlgoritmoDeMalvinas(token)) {
            return Optional.empty();
        }
        JwtDecoder decoder = jwtDecoder.getIfAvailable();
        if (decoder == null) {
            return Optional.empty();
        }
        try {
            Jwt jwt = decoder.decode(token);
            String sid = jwt.getClaimAsString(CLAIM_DE_SESION);
            if (sid != null && SessionContext.esSeguro(sid)) {
                return Optional.of(sid);
            }
            return Optional.of(SessionContext.derivarDeCredencial(token));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private Optional<String> cookieDeAcceso(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie cookie : cookies) {
            if (CookiesDeSesion.ACCESS_TOKEN.equals(cookie.getName()) && cookie.getValue() != null
                    && !cookie.getValue().isBlank()) {
                return Optional.of(cookie.getValue());
            }
        }
        return Optional.empty();
    }

    // Lee la cabecera sin verificar la firma: solo un alg ES256 es de Malvinas (ver AuthMalvinasService)
    private boolean esAlgoritmoDeMalvinas(String token) {
        try {
            JWSHeader cabecera = JWSHeader.parse(new Base64URL(token.substring(0, token.indexOf('.'))));
            return JWSAlgorithm.ES256.equals(cabecera.getAlgorithm());
        } catch (Exception e) {
            return false;
        }
    }

    private boolean esFormatoJwt(String token) {
        return token.split("\\.", -1).length == 3;
    }
}
