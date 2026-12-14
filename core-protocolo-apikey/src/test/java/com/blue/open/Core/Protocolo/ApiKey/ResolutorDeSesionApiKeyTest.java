package com.blue.open.Core.Protocolo.ApiKey;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifica que el sessionId de un request con token de acceso personal sea el uuid del token vigente, y que un Bearer
 * que no es un token de acceso (JWT) o un token revocado o desactivado no aporte sesion.
 */
class ResolutorDeSesionApiKeyTest {

    private static final String CODIGO = "A".repeat(128);

    private AccessTokenRepository repository;

    private ResolutorDeSesionApiKey resolutor;

    @BeforeEach
    void preparar() {
        repository = mock(AccessTokenRepository.class);
        resolutor = new ResolutorDeSesionApiKey(repository);
    }

    @Test
    void tokenVigente_respondeElUuidDelToken() {
        when(repository.findFirstByCodigo(CODIGO)).thenReturn(Optional.of(token(0, 1)));

        assertEquals("uuid-del-token", resolutor.resolver(conBearer(CODIGO)).orElseThrow());
    }

    @Test
    void tokenRevocado_noAportaSesion() {
        when(repository.findFirstByCodigo(CODIGO)).thenReturn(Optional.of(token(-1, 1)));

        assertTrue(resolutor.resolver(conBearer(CODIGO)).isEmpty());
    }

    @Test
    void tokenDesactivado_noAportaSesion() {
        when(repository.findFirstByCodigo(CODIGO)).thenReturn(Optional.of(token(0, 0)));

        assertTrue(resolutor.resolver(conBearer(CODIGO)).isEmpty());
    }

    @Test
    void tokenInexistente_noAportaSesion() {
        when(repository.findFirstByCodigo(CODIGO)).thenReturn(Optional.empty());

        assertTrue(resolutor.resolver(conBearer(CODIGO)).isEmpty());
    }

    @Test
    void bearerConFormaDeJwt_noConsultaLaBase() {
        assertTrue(resolutor.resolver(conBearer("cabecera.cuerpo.firma")).isEmpty());
        verify(repository, never()).findFirstByCodigo(anyString());
    }

    @Test
    void bearerOpacoQueNoTieneLaFormaDeUnTokenDeAcceso_noConsultaLaBase() {
        assertTrue(resolutor.resolver(conBearer("token-opaco-del-sso")).isEmpty());
        verify(repository, never()).findFirstByCodigo(anyString());
    }

    @Test
    void sinBearer_noAportaSesion() {
        MockHttpServletRequest basic = new MockHttpServletRequest();
        basic.addHeader("Authorization", "Basic dXN1YXJpbzpjbGF2ZQ==");

        assertTrue(resolutor.resolver(basic).isEmpty());
        assertTrue(resolutor.resolver(new MockHttpServletRequest()).isEmpty());
        verify(repository, never()).findFirstByCodigo(anyString());
    }

    private MockHttpServletRequest conBearer(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }

    private AccessToken token(int status, int activo) {
        AccessToken token = new AccessToken();
        token.setUuid("uuid-del-token");
        token.setIdUsuario(7L);
        token.setStatus(status);
        token.setActivo(activo);
        return token;
    }
}
