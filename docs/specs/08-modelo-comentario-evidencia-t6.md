## Evidência do T6: guarda estrito e documentação em produção

Roteiro: `docs/specs/08-roteiro-verificacao-t6.md`. Data da conferência: [AAAA-MM-DD]. Commit: [hash da `main` ou do PR #__].

### 1. Guarda estrito (código)
- `PENDENTES` removida de `OpenApiContratoApiTest`: [PR #__]
- `./mvnw test`: [N testes, 0 falhas]
- `./mvnw verify`: [BUILD SUCCESS]

### 2. Validador OpenAPI 3
- Ferramenta: [redocly lint --extends minimal / swagger-cli / editor.swagger.io]
- Resultado: [0 erros, N avisos esperados de `operationId`/`license`]

### 3. Produção (jar empacotado, perfil `prod`)
| Verificação | Esperado | Obtido |
|---|---|---|
| `GET /q/openapi?format=json` | `200` | [ ] |
| ocorrências de `simular-confirmacao` no contrato | `0` | [ ] |
| `GET /q/swagger-ui` | `404` | [ ] |
| `POST /pagamentos/{codigo}/simular-confirmacao` | `404` | [ ] |
| subir sem `MFA_SEGREDO` | falha de inicialização | [ ] |

Como foi rodado: [jar com PostgreSQL descartável / `docker compose up` da fatia 9 (`api`, perfil `prod`; `teste-fumaca` D2, D3 e D10)].

### 4. Swagger UI em `dev`
- Token continua preenchido depois do F5: [sim / não]
- `GET /restaurantes` pelo "Try it out": [`200`, caminho `/api/v1/...`]

### 5. Conferência visual
- `POST /pedidos`: [3 exemplos (`dinheiro`, `pix`, `cartao` terminando em `1111`); `201` com `Location`, `404` e `422`]
- `POST /auth/login`: [`oneOf` com `LoginResponse` e `DesafioResponse`]
- `GET /pedidos/{codigo}/acompanhamento`: [`text/event-stream` com a descrição do SSE; "Try it out" renderiza o SSE: sim / não]
- Tags e resumos em português, sem endpoint sem tag: [ok]
- `GET /entregas/disponiveis` paginado e sem dados do cliente: [ok]
- `401`/`403` descritos como "sem corpo": [ok]

### 6. Dados sensíveis e exemplos
- E-mails no contrato: [só `@exemplo.com`]
- CPF, CNPJ e cartão de exemplo: [fictícios de teste]
- Nenhuma resposta traz `senhaHash`, número completo do cartão nem CVV: [ok]

### 7. Mutação no guarda
- Apaguei o `@Operation(summary)` de [`AdminPedidoResource.cancelar`]: falhou com [`POST /api/v1/admin/pedidos/{codigo}/cancelar: sem resumo (summary)`]
- Restaurado: verde.

### Capturas
[Swagger UI autenticado depois do F5; `POST /pedidos` com os três exemplos; `404` do Swagger UI em produção; sem dado pessoal]

### Conclusão
Critérios das US-1 a US-8 [atendidos]. Pendências: [nenhuma / lista]. Fatia 7 T6 (#19, SMTP real) segue separada.
