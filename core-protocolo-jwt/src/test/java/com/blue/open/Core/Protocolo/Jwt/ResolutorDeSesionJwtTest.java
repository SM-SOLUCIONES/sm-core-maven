package com.blue.open.Core.Protocolo.Jwt;

import com.blue.open.Core.Identity.Repository.UsuarioRepositorio;
import com.blue.open.Core.Identity.Service.CookiesDeSesion;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Verifica que el sessionId de un request con JWT propio sea el claim sid de un token con firma valida, y solo ese:
 * un token sin sid, de otra firma, de otro algoritmo o que no es access no aporta sesion.
 */
class ResolutorDeSesionJwtTest {

    private static final String SECRETO = "secretoDePruebaSuficientementeLargoParaHS256QueTieneMasDe32Bytes";
    private static final String SID = "3f2a9c1e-5b7d-4e8f-9a1b-2c3d4e5f6a7b";

    private ResolutorDeSesionJwt resolutor;

    @BeforeEach
    void preparar() {
        AuthJwtService authJwtService = new AuthJwtService(mock(UsuarioRepositorio.class),
                mock(JwtRefreshTokenRepository.class), mock(PasswordEncoder.class), new CookiesDeSesion());
        ReflectionTestUtils.setField(authJwtService, "secretoJwt", SECRETO);
        resolutor = new ResolutorDeSesionJwt(authJwtService);
    }

    @Test
    void bearerConSid_respondeElSid() {
        assertEquals(SID, resolutor.resolver(conBearer(token(SECRETO, "access", SID, 60_000))).orElseThrow());
    }

    @Test
    void sinHeaderConCookieAccessToken_respondeElSid() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("access_token", token(SECRETO, "access", SID, 60_000)));

        assertEquals(SID, resolutor.resolver(request).orElseThrow());
    }

    @Test
    void headerYCookie_ganaElHeader() {
        MockHttpServletRequest request = conBearer(token(SECRETO, "access", SID, 60_000));
        request.setCookies(new Cookie("access_token", token(SECRETO, "access", "otro", 60_000)));

        assertEquals(SID, resolutor.resolver(request).orElseThrow());
    }

    @Test
    void tokenVencido_igualRespondeElSidPorqueLaFirmaEsValida() {
        assertEquals(SID, resolutor.resolver(conBearer(token(SECRETO, "access", SID, -60_000))).orElseThrow());
    }

    @Test
    void tokenSinSid_unTokenEmitidoAntesDelSessionIdNoAportaSesion() {
        assertTrue(resolutor.resolver(conBearer(token(SECRETO, "access", null, 60_000))).isEmpty());
    }

    @Test
    void tokenConOtraFirma_noConfiaEnElSid() {
        String otroSecreto = "otroSecretoDePruebaSuficientementeLargoParaHS256QueTieneMasDe32";

        assertTrue(resolutor.resolver(conBearer(token(otroSecreto, "access", SID, 60_000))).isEmpty());
    }

    @Test
    void tokenQueNoEsAccess_noAportaSesion() {
        assertTrue(resolutor.resolver(conBearer(token(SECRETO, "refresh", SID, 60_000))).isEmpty());
    }

    @Test
    void tokenEs256_esDeOtroProtocoloYNoAportaSesion() {
        String es256 = Jwts.builder().claim("sid", SID)
                .signWith(Keys.keyPairFor(SignatureAlgorithm.ES256).getPrivate(), SignatureAlgorithm.ES256).compact();

        assertTrue(resolutor.resolver(conBearer(es256)).isEmpty());
    }

    @Test
    void tokenQueNoEsJwtOHeaderBasic_noAportaSesion() {
        assertTrue(resolutor.resolver(conBearer("opaco")).isEmpty());
        MockHttpServletRequest basic = new MockHttpServletRequest();
        basic.addHeader("Authorization", "Basic dXN1YXJpbzpjbGF2ZQ==");
        basic.setCookies(new Cookie("access_token", token(SECRETO, "access", SID, 60_000)));
        assertEquals(Optional.empty(), resolutor.resolver(basic));
    }

    @Test
    void sinCredencial_noAportaSesion() {
        assertTrue(resolutor.resolver(new MockHttpServletRequest()).isEmpty());
    }

    private MockHttpServletRequest conBearer(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }

    // Access token HS256 que vence en vencimientoMs (negativo: ya vencido), con el sid recibido si no es null
    private String token(String secreto, String tipo, String sid, long vencimientoMs) {
        Key clave = Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8));
        var builder = Jwts.builder()
                .setSubject("usuario-uuid")
                .claim("type", tipo)
                .setExpiration(new Date(System.currentTimeMillis() + vencimientoMs))
                .signWith(clave, SignatureAlgorithm.HS256);
        if (sid != null) {
            builder.claim("sid", sid);
        }
        return builder.compact();
    }
}
