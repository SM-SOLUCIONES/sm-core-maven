package com.blue.open.Core.Protocolo.Sso;

import com.blue.open.Core.Identity.Service.CookiesDeSesion;
import com.blue.open.Core.Kernel.Trazabilidad.SessionContext;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Verifica el sessionId de un request de Malvinas (claim sid de un token con firma valida, o hash del token) y de un
 * Bearer opaco del SSO (hash del token), y que un token de otro protocolo no aporte sesion.
 */
class ResolutorDeSesionSsoTest {

    private JwtDecoder decoder;

    private ResolutorDeSesionSso resolutor;

    @BeforeEach
    void preparar() {
        decoder = mock(JwtDecoder.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<JwtDecoder> proveedor = mock(ObjectProvider.class);
        when(proveedor.getIfAvailable()).thenReturn(decoder);
        resolutor = new ResolutorDeSesionSso(proveedor);
    }

    @Test
    void malvinasConSid_respondeElSidDelTokenVerificado() {
        String token = tokenConAlg("ES256");
        when(decoder.decode(token)).thenReturn(jwt(token, "sid-del-idp"));

        assertEquals("sid-del-idp", resolutor.resolver(conBearer(token)).orElseThrow());
    }

    @Test
    void malvinasSinSid_respondeElHashDelToken() {
        String token = tokenConAlg("ES256");
        when(decoder.decode(token)).thenReturn(jwt(token, null));

        assertEquals(SessionContext.derivarDeCredencial(token), resolutor.resolver(conBearer(token)).orElseThrow());
    }

    @Test
    void malvinasConSidInseguro_respondeElHashDelToken() {
        String token = tokenConAlg("ES256");
        when(decoder.decode(token)).thenReturn(jwt(token, "sid\nforjado"));

        assertEquals(SessionContext.derivarDeCredencial(token), resolutor.resolver(conBearer(token)).orElseThrow());
    }

    @Test
    void malvinasConFirmaInvalida_noAportaSesion() {
        String token = tokenConAlg("ES256");
        when(decoder.decode(token)).thenThrow(new JwtException("firma invalida"));

        assertTrue(resolutor.resolver(conBearer(token)).isEmpty());
    }

    @Test
    void malvinasEnLaCookieAccessToken_respondeElSid() {
        String token = tokenConAlg("ES256");
        when(decoder.decode(token)).thenReturn(jwt(token, "sid-del-idp"));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(CookiesDeSesion.ACCESS_TOKEN, token));

        assertEquals("sid-del-idp", resolutor.resolver(request).orElseThrow());
    }

    @Test
    void jwtHs256_esDelProtocoloJwtYNoSeDecodifica() {
        assertTrue(resolutor.resolver(conBearer(tokenConAlg("HS256"))).isEmpty());
        verifyNoInteractions(decoder);
    }

    @Test
    void ssoBearerOpaco_respondeElHashDelToken() {
        String id = resolutor.resolver(conBearer("token-opaco-del-sso")).orElseThrow();

        assertEquals(SessionContext.derivarDeCredencial("token-opaco-del-sso"), id);
        assertTrue(SessionContext.esUuid(id));
        verifyNoInteractions(decoder);
    }

    @Test
    void tokenDeAccesoPersonal_de128Alfanumericos_loResuelveApiKey() {
        assertTrue(resolutor.resolver(conBearer("a".repeat(128))).isEmpty());
    }

    @Test
    void headerBasic_noAportaSesion() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Basic dXN1YXJpbzpjbGF2ZQ==");

        assertTrue(resolutor.resolver(request).isEmpty());
    }

    @Test
    void sinCredencialOConCookieNoMalvinas_noAportaSesion() {
        assertTrue(resolutor.resolver(new MockHttpServletRequest()).isEmpty());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(CookiesDeSesion.ACCESS_TOKEN, "opaco"));
        assertTrue(resolutor.resolver(request).isEmpty());
    }

    private MockHttpServletRequest conBearer(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }

    // Token de tres segmentos con la cabecera del alg recibido. La firma no importa: el decoder es un mock
    private String tokenConAlg(String alg) {
        Base64.Encoder codificador = Base64.getUrlEncoder().withoutPadding();
        String cabecera = codificador.encodeToString(("{\"alg\":\"" + alg + "\",\"typ\":\"JWT\"}")
                .getBytes(StandardCharsets.UTF_8));
        String cuerpo = codificador.encodeToString("{\"urn:malvinas:legajo\":\"12345\"}".getBytes(StandardCharsets.UTF_8));
        return cabecera + "." + cuerpo + ".firma";
    }

    // Jwt decodificado como lo devolveria el JwtDecoder de Malvinas, con el sid si no es null
    private Jwt jwt(String token, String sid) {
        Jwt.Builder builder = Jwt.withTokenValue(token).header("alg", "ES256").claim("urn:malvinas:legajo", "12345");
        if (sid != null) {
            builder.claim("sid", sid);
        }
        return builder.build();
    }
}
