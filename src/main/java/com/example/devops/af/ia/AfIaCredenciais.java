package com.example.devops.af.ia;

import com.example.devops.af.shared.AfApiException;
import com.example.devops.af.shared.AfAuthService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

@Component
public class AfIaCredenciais {
    private static final String DOMINIO = "skillpath-af:registrar-meta:v1";
    private static final String HMAC = "HmacSHA256";
    private static final Base64.Encoder BASE64URL = Base64.getUrlEncoder().withoutPadding();

    private final AfAuthService auth;
    private final byte[] tokenTecnico;
    private final byte[] segredoAprovacao;

    public AfIaCredenciais(AfAuthService auth,
                           @Value("${af.ia.internal-token:}") String tokenTecnico,
                           @Value("${af.ia.approval-secret:}") String segredoAprovacao) {
        this.auth = auth;
        this.tokenTecnico = credencial(tokenTecnico);
        this.segredoAprovacao = credencial(segredoAprovacao);
    }

    AfAuthService.Principal autenticar(String bearer, String tokenRecebido, String escopo) {
        if (tokenTecnico.length < 32) {
            throw indisponivel();
        }
        if (tokenRecebido == null || !MessageDigest.isEqual(tokenTecnico, utf8(tokenRecebido))) {
            throw new AfApiException(401, "CREDENCIAL_TECNICA_INVALIDA", "Credencial técnica ausente ou inválida");
        }
        var titular = auth.autenticar(bearer);
        if (!titular.hasScope(escopo)) {
            throw acessoNegado();
        }
        return titular;
    }

    void validarVinculo(AfAuthService.Principal titular, long alunoId) {
        if (titular.alunoId() == null || titular.alunoId() != alunoId) {
            throw acessoNegado();
        }
    }

    String validarAutorizacao(String titular, AfIaService.Comando comando, String assinatura) {
        if (segredoAprovacao.length < 32) {
            throw indisponivel();
        }
        String parametros = "{\"cursoId\":" + comando.cursoId() + "}";
        String canonico = String.join("\n", DOMINIO, BASE64URL.encodeToString(utf8(titular)),
                comando.acaoId().toString(), Long.toString(comando.versao()), Long.toString(comando.alunoId()),
                AfIaService.TIPO, sha256(utf8(parametros)), comando.expiraEm().toString());
        byte[] entrada = utf8(canonico);
        byte[] assinaturaEsperada = BASE64URL.encode(hmac(entrada));
        if (assinatura == null || !MessageDigest.isEqual(assinaturaEsperada, utf8(assinatura))) {
            throw new AfApiException(403, "AUTORIZACAO_INVALIDA", "Autorização da ação ausente ou inválida");
        }
        return sha256(entrada);
    }

    static AfApiException acessoNegado() {
        return new AfApiException(403, "ACESSO_NEGADO", "Usuário sem permissão para a operação ou aluno");
    }

    private byte[] hmac(byte[] entrada) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(segredoAprovacao, HMAC));
            return mac.doFinal(entrada);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256(byte[] entrada) {
        try {
            return BASE64URL.encodeToString(MessageDigest.getInstance("SHA-256").digest(entrada));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static AfApiException indisponivel() {
        return new AfApiException(503, "IA_INTERNA_INDISPONIVEL", "Credencial do Core para IA indisponível");
    }

    private static byte[] credencial(String valor) {
        return valor.isBlank() ? new byte[0] : utf8(valor);
    }

    private static byte[] utf8(String valor) {
        return valor.getBytes(StandardCharsets.UTF_8);
    }
}
