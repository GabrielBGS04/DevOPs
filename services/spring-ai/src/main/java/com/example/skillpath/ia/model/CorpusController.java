package com.example.skillpath.ia.model;

import com.example.skillpath.ia.ApiException;
import com.example.skillpath.ia.Contrato.Fonte;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
final class CorpusController {
    record Trecho(Fonte fonte, String curso, String texto) { }

    private final InstitutionalCorpus corpus;

    CorpusController(InstitutionalCorpus corpus) {
        this.corpus = corpus;
    }

    @GetMapping("/api/af/fontes/{documentoId}/{versao}/{trechoId}")
    Trecho source(@PathVariable String documentoId, @PathVariable String versao, @PathVariable String trechoId) {
        return corpus.find(documentoId, versao, trechoId)
                .map(passage -> new Trecho(passage.fonte(), passage.curso(), passage.texto()))
                .orElseThrow(() -> new ApiException(404, "FONTE_NAO_ENCONTRADA", "Trecho não encontrado no corpus"));
    }
}
