# Fatia 10 — CNPJ alfanumérico e campo identificado no cadastro duplicado

**Status: PRONTO PARA IMPLEMENTAÇÃO.** As decisões foram resolvidas e a verificação, aprovada.

## Problema e resultado

1. O cadastro de restaurante rejeita o CNPJ alfanumérico, porque `Documentos.somenteDigitos` apaga as letras antes de validar. O mesmo descarte faz `11.222.333/0001-81abc` ser **aceito** hoje.
2. Quando e-mail, CPF ou CNPJ já existe, o `409` só traz texto em `detail`. A tela de cadastro precisa interpretar a mensagem para saber qual campo marcar.

Ao fim, o restaurante se cadastra com o CNPJ novo, e a tela marca o campo repetido lendo `errors[].campo`.

## User stories

1. **US-1** — Como dono de restaurante, cadastro-me com um CNPJ alfanumérico, com ou sem máscara.
2. **US-2** — Como dono de restaurante, continuo me cadastrando com um CNPJ numérico.
3. **US-3** — Como plataforma, rejeito um CNPJ com caracteres indevidos, em vez de descartá-los.
4. **US-4** — Como tela de cadastro, recebo no `409` qual campo está repetido (cliente, restaurante e entregador).
5. **US-5** — Como tela de cadastro, recebo os dois campos quando e-mail e documento já existem.

## Decisões e escopo

### CNPJ

- 14 posições: as 12 primeiras são `A-Z` ou `0-9`; as 2 últimas (dígitos verificadores) são numéricas.
- Cálculo: cada caractere vale o código ASCII menos 48 (`0` = 0, `A` = 17); pesos e módulo 11 são os de hoje.
- Entrada estrita: aceita letras maiúsculas ou minúsculas, dígitos, `.`, `/`, `-` e espaços nas pontas. Qualquer outro caractere, inclusive espaço no meio ou letra acentuada, é `400` no campo `cnpj`.
- Valide os caracteres **antes** de converter para maiúsculas (com `Locale.ROOT`): alguns caracteres fora de `A-Z` viram letra ASCII na conversão.
- Grava em maiúsculas e sem máscara; a resposta devolve assim. A unicidade vale sobre esse valor, então `12abc…` e `12ABC…` são o mesmo CNPJ.
- Sem migração: a coluna já é `VARCHAR(14)`.
- CNPJ com os 14 caracteres iguais continua inválido.
- O CPF não muda; `somenteDigitos` continua valendo para ele.

### Duplicidade

- O `409` mantém `type`, `title` e `status` e ganha `errors[]` com `campo` (`email`, `cpf` ou `cnpj`) e `mensagem`.
- Mensagens atuais mantidas: `Email já cadastrado.`, `CPF já cadastrado.`, `CNPJ já cadastrado.`
- Com um campo, `detail` é a própria mensagem (como hoje). Com dois, junta as duas com um espaço, e-mail primeiro.
- O `409` não grava nada (nem o usuário).
- Cadastros simultâneos: quando quem decide é a constraint `UNIQUE`, a resposta pode trazer só um campo.
- A validação (`400`) continua vindo antes da checagem de duplicidade.
- O e-mail é consultado pelo service do módulo `auth`, nunca pelo repository dele (CLAUDE.md, seção 4).
- Os demais `409` (transição de status, nome de produto) continuam sem `errors[]`.

### Acompanham o código

- Contrato OpenAPI: descrição do `409` dos três cadastros, do campo `errors` (hoje "só em falha de validação") e do `cnpj` do pedido de cadastro.
- `ContratoOpenApi`: a varredura de exemplos só reconhece CNPJ numérico; passa a reconhecer o alfanumérico.
- `CLAUDE.md`: tirar as duas marcas "a implementar".

### Fora do escopo

A tela; o formato do CPF; alterar o CNPJ de um restaurante já cadastrado; mudança nos dados gravados.

## Exemplos de aceitação

CNPJs fictícios, com os dígitos verificadores conferidos pelo cálculo acima.

| # | `cnpj` enviado em `POST /restaurantes` | Resultado |
|---|---|---|
| A1 | `12.ABC.345/01DE-35` | `201`, `cnpj` = `12ABC34501DE35` |
| A2 | `ab12cd34ef5602` | `201`, `cnpj` = `AB12CD34EF5602` |
| A3 | `11.222.333/0001-81` | `201`, `cnpj` = `11222333000181` |
| A4 | `12ABC34501DE36` (dígito errado) | `400`, `errors[].campo = "cnpj"` |
| A5 | `11.222.333/0001-81abc` | `400`, `errors[].campo = "cnpj"` (hoje: `201`) |
| A6 | `12ABC34501DEA5` (letra no dígito verificador) | `400`, `errors[].campo = "cnpj"` |
| A7 | `12 ABC 345 01DE 35` (espaço no meio) | `400`, `errors[].campo = "cnpj"` |

| # | Situação | Resultado |
|---|---|---|
| B1 | Cadastro com e-mail já usado (cliente, restaurante ou entregador) | `409`, `errors` = só `email` |
| B2 | Cliente ou entregador com CPF já usado | `409`, `errors` = só `cpf` |
| B3 | Restaurante com CNPJ já usado, enviado em minúsculas e com máscara | `409`, `errors` = só `cnpj` |
| B4 | E-mail e CNPJ (ou CPF) já usados | `409`, `errors` = `email` e o documento |
| B5 | Entregador com o e-mail de um cliente | `409`, `errors` = `email` |
| B6 | E-mail já usado e CNPJ inválido | `400` só do `cnpj`; o e-mail não é checado |

**Caso em que implementações plausíveis divergem — B4:** parar no primeiro repetido (como hoje, que só informa o documento) **não** atende.

Corpo de B4 no restaurante:

```json
{
  "type": "about:blank",
  "title": "Conflito",
  "status": 409,
  "detail": "Email já cadastrado. CNPJ já cadastrado.",
  "errors": [
    { "campo": "email", "mensagem": "Email já cadastrado." },
    { "campo": "cnpj", "mensagem": "CNPJ já cadastrado." }
  ]
}
```

## Verificação

| Comportamento | Interface pública | O que o check pega | O que deixa passar |
|---|---|---|---|
| A1 a A7 (regra) | teste unitário de `Documentos`, sem Quarkus | cálculo com letras, minúsculas, caracteres indevidos | ligação com o DTO e o que é gravado |
| A1, A3, A5 (API) | `@QuarkusTest` + RestAssured | normalização na resposta, `400` no campo certo | CNPJ alfanumérico real emitido pela Receita |
| B1 a B6 | `@QuarkusTest` + RestAssured nos três cadastros | `campo`, `detail`, nada gravado após o `409` | corrida decidida pela constraint |
| Corrida | o teste de cadastros simultâneos existente, exigindo `errors[]` no `409` | `409` da constraint sem `errors[]` | qual dos campos vence a corrida |
| Contrato | `OpenApiContratoApiTest` e o teste-guarda dos exemplos | descrições e exemplos fora do padrão | se o texto está claro para quem lê |

**Check humano restante:** confirmar com quem faz a tela que ela lê `errors[].campo` no `409`.

## Decisões em aberto

Nenhuma bloqueante.

Suposições adotadas, que mudam o resultado se estiverem erradas:

- Os separadores `.`, `/` e `-` são ignorados em qualquer posição; a máscara não é conferida.
- O formato alfanumérico segue a IN RFB 2.229/2024, citada de memória; conferir na fonte antes de ir para produção.
