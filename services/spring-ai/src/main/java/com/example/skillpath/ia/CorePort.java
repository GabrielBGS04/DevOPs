package com.example.skillpath.ia;

import com.example.skillpath.ia.AfIdentity.User;
import com.example.skillpath.ia.Contrato.Contexto;
import com.example.skillpath.ia.Contrato.Efeito;
import com.example.skillpath.ia.Contrato.Resultado;

interface CorePort {
    Contexto context(User user, String purpose, String requestId);
    Resultado execute(User user, Efeito effect, String requestId);
}
