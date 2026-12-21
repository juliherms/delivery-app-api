# Fatia 7 — MFA por e-mail e verificação do e-mail do cliente

**Status: PRONTO PARA IMPLEMENTAÇÃO.** As decisões bloqueantes foram resolvidas no alinhamento. Os padrões assumidos estão na seção final e não bloqueiam.

Depende da fatia 1 (cadastro e login). Altera o contrato de `POST /auth/login` para o perfil `CLIENTE`.

## Problema e resultado

Hoje `POST /clientes` cria o usuário já ativo, sem provar que o e-mail é dele, e `POST /auth/login` entrega o JWT só com a senha. Ao fim desta fatia: o cliente novo nasce com o e-mail **não verificado**; todo login de cliente passa por uma segunda etapa, com um **código de acesso** de 6 dígitos enviado ao e-mail dele; e o primeiro código aceito também **verifica o e-mail**. Restaurante, entregador e Admin continuam entrando só com senha.

Fora desta fatia: recuperação de senha, troca de e-mail, "lembrar este dispositivo", TOTP/SMS, rate limit global de login, MFA para outros perfis, front-end.

## User stories

1. **US-1** — Como cliente, depois de informar a senha correta, recebo um código no meu e-mail e um `desafio` para concluir o login.
2. **US-2** — Como cliente, informo o código e recebo o JWT; no primeiro uso, meu e-mail passa a verificado.
3. **US-3** — Como cliente, peço um novo código quando o primeiro não chegou ou expirou.
4. **US-4** — Como plataforma, limito tentativas, validade e frequência de reenvio do código, e o guardo só como hash.
5. **US-5** — Como plataforma, recuso o login quando o e-mail não puder ser enviado, sem deixar desafio órfão.
6. **US-6** — Como restaurante, entregador ou Admin, continuo entrando só com a senha.
7. **US-7** — Como operador, os clientes já cadastrados continuam entrando (e-mail migrado como verificado, agora com MFA).

## Decisões e escopo

**Quem:** só `CLIENTE` passa pela MFA. Para os demais perfis nada muda no contrato nem no comportamento.

**Contrato** (base `/api/v1`, todos `@PermitAll`, corpo `@NotNull @Valid`):

| Endpoint | Entrada | Saída |
|---|---|---|
| `POST /auth/login` (cliente) | `{ email, senha }` | `200 { desafio, expiraEm }`; código enviado ao e-mail |
| `POST /auth/login` (não-cliente) | igual | `200 { token, expiresIn }` (como hoje) |
| `POST /auth/mfa/verificar` | `{ desafio, codigo }` | `200 { token, expiresIn }` |
| `POST /auth/mfa/reenviar` | `{ desafio }` | `200 { desafio, expiraEm }` com novo código enviado |

- `desafio` é UUID. `codigo` são exatamente 6 dígitos (`400` se o formato estiver errado).
- A resposta do primeiro passo é idêntica para e-mail verificado ou não: ela não revela o estado da verificação.
- `POST /clientes` continua `201`, **não** envia código e **não** devolve token. O `Usuario` nasce com `emailVerificado = false`.

**Regras do código de acesso** (propriedades `delivery.mfa.*`):
- 6 dígitos gerados com `SecureRandom`, uso único.
- Validade de 10 min (`validade`). Reenvio no mínimo a cada 60 s (`intervalo-reenvio`); antes disso, `429`.
- 5 erros (`tentativas-maximas`) invalidam o desafio; o cliente refaz o login.
- O novo código (reenvio) invalida o anterior e renova `expiraEm`.
- Guardado só como HMAC-SHA256 com segredo `delivery.mfa.segredo` (obrigatório em produção; valor fixo no perfil `test`). Nunca em texto puro, em log ou em resposta.

**Erros**
- Senha errada, usuário inexistente ou inativo no passo 1: `401`, mensagem atual ("Credenciais inválidas.").
- Código errado, código expirado, desafio inexistente, esgotado ou já concluído, ou usuário inativado entre os passos: `401` com **uma única** mensagem ("Código inválido ou expirado."), sem distinguir o motivo.
- Falha ao enviar o e-mail (login ou reenvio): `503` Problem Details. **Nenhum desafio é criado**; no reenvio, o código anterior continua válido.
- `429` Problem Details no reenvio antes do intervalo mínimo.

**Concorrência e uso único:** o desafio tem `@Version`. Dois `verificar` simultâneos com o código certo emitem **um** JWT; o outro recebe `401`. Contar tentativa e concluir o desafio são atômicos.

**Um desafio por usuário:** um novo login do mesmo cliente remove o desafio anterior, então a tabela não acumula linhas.

**Interface de envio** (padrão do `ProcessadorPagamento`): `EnviadorCodigoAcesso` em `auth/application`, adapter `quarkus-mailer` em `auth/infra`. O relógio entra por `Clock` injetável, para os testes controlarem validade e intervalo.

**Banco** (migration Flyway `V6__mfa_email_cliente.sql`):
- `usuario.email_verificado BOOLEAN NOT NULL`: usuários existentes gravados como `TRUE`; padrão novo `FALSE`.
- Tabela `desafio_mfa`: `id` identity, `codigo` UUID único (exposto), `usuario_id` FK com índice, `codigo_hash`, `criado_em`, `expira_em`, `ultimo_envio_em`, `tentativas`, `version`.

**Configuração e dependência nova:** `quarkus-mailer` (justificada no CLAUDE.md, seção 2). `quarkus.mailer.from`, `quarkus.mailer.host`/credenciais por variável de ambiente em produção; mock em memória em `dev` e `test`. Em `dev`, o e-mail também pode ser visto no `MockMailbox`/log do mailer em modo mock.

**Erros novos em `shared`:** `NegocioException` ganha fábricas para `503` e `429` (hoje só existem `409`, `400`, `422`, `401`, `404`).

**Logs:** `codigo` do usuário e do desafio; nunca o código de acesso, o e-mail completo, a senha nem o token.

**Impacto nos testes existentes:** `Api.tokenDe` e `cadastrarClienteELogar` passam a completar a MFA para clientes (lendo o código no `MockMailbox`). Os testes que logam restaurante, entregador e Admin não mudam.

## Exemplos de aceitação

| # | Ação | Resultado |
|---|---|---|
| M1 | `POST /clientes` válido | `201`; nenhum e-mail enviado; usuário com `emailVerificado = false` |
| M2 | Login de cliente com senha certa | `200 { desafio, expiraEm }`, sem `token`; um e-mail chega com código de 6 dígitos |
| M3 | `POST /auth/mfa/verificar` com o código certo | `200 { token, expiresIn }`; JWT com `sub`, `groups`, `email`; `emailVerificado = true` |
| M4 | Novo login do mesmo cliente (já verificado) | de novo `200 { desafio, expiraEm }`, mesma forma de M2 |
| M5 | Login com senha errada / e-mail inexistente / cliente inativo | `401` "Credenciais inválidas.", corpo idêntico entre os três; nenhum e-mail enviado |
| M6 | `verificar` com código errado | `401` "Código inválido ou expirado."; tentativas = 1 |
| M7 | 5 códigos errados e depois o certo | os 5 dão `401`; o certo também dá `401` (desafio invalidado) |
| M8 | `verificar` depois de 10 min | `401` mesma mensagem |
| M9 | `reenviar` antes de 60 s | `429`; o código anterior segue válido |
| M10 | `reenviar` depois de 60 s | `200`; e-mail novo; o código **antigo** passa a dar `401`, o novo funciona |
| M11 | E-mail não pode ser enviado no login | `503`; nenhum desafio na tabela |
| M12 | E-mail não pode ser enviado no reenvio | `503`; o código anterior ainda funciona |
| M13 | Login de `ENTREGADOR`, `RESTAURANTE` e `ADMIN` | `200 { token, expiresIn }` direto, como na fatia 1 |
| M14 | Cliente existente antes da migration | após a V6 tem `emailVerificado = true`; cai em M2 e M3 normalmente |
| M15 | `verificar` com `codigo` de 5 dígitos ou com letras; `desafio` não-UUID | `400` Problem Details com `errors[]` |
| M16 | `GET /clientes/me` com o JWT obtido em M3 | funciona como hoje |

**Casos em que implementações plausíveis divergem**
- **M17 (uso único e corrida):** duas requisições `verificar` simultâneas com o código certo. Esperado: exatamente um `200` com token; a outra `401`. Uma implementação sem `@Version` ou lock emitiria dois tokens.
- **M18 (código reaproveitado):** concluído o desafio, o mesmo `desafio`+`codigo` de novo → `401`. Uma implementação que só checa o hash aceitaria de novo.
- **M19 (cruzamento):** o código do cliente A com o `desafio` do cliente B → `401`, e a tentativa conta contra o desafio de B.
- **M20 (não revelar estado):** a resposta do passo 1 de um cliente verificado e a de um não verificado têm o mesmo corpo e o mesmo `200`. Uma implementação que devolve `emailNaoVerificado: true` vazaria o estado.
- **M21 (inativado no meio):** o cliente é inativado depois do passo 1 e antes do passo 2 → `401`, sem token.
- **M22 (vazamento do código):** o código nunca aparece no log, na resposta HTTP nem no banco em texto puro (varredura do banco e do log capturado).
- **M23 (hash comparado em tempo constante):** a comparação do hash não usa `equals` comum (`MessageDigest.isEqual`).

## Verificação

| Comportamento | Interface pública | O que o check pega | O que deixa passar |
|---|---|---|---|
| Fluxo M1 a M5, M13, M15, M16 | `@QuarkusTest` + RestAssured + `MockMailbox` (lê o código do e-mail) | contrato, `401` idênticos, e-mail enviado ou não, fluxo até o JWT | entrega por SMTP real |
| Códigos, validade, intervalo M6 a M10 | `@QuarkusTest` com `Clock` controlável (como o PIX usa o relógio) | tentativas, expiração, reenvio, invalidação do código anterior | — |
| Falha de envio M11, M12 | `@QuarkusTest` com adapter de envio que falha (troca por `@Alternative` de teste) | `503` e ausência de desafio órfão | falha real do SMTP |
| Concorrência M17 | `@QuarkusTest` com duas threads e latch | dois tokens emitidos | — |
| Reuso, cruzamento, inativado M18, M19, M21 | `@QuarkusTest` + RestAssured | desafio reaproveitado ou cruzado | — |
| Privacidade M22, M23 | varredura do banco (`desafio_mfa.codigo_hash` ≠ código) e do log; teste unitário do componente do código | texto puro e log | — |
| Migration M14 | teste da `V6` sobre dados semeados antes dela (Flyway `target=5`, insere cliente, migra) ou, se inviável, revisão da SQL | usuário existente ficar não verificado | — |
| Domínio do desafio (validade, tentativas, intervalo) | teste unitário puro, sem Quarkus | regras de estado | integração com a persistência |

**Checks humanos ou de runtime restantes:**
- Em `dev`, com SMTP real (ex.: MailHog ou conta de teste), fazer a jornada completa: cadastrar, logar, receber o e-mail, verificar, conferir o corpo do e-mail e os logs sem o código.
- Conferir `quarkus.mailer.*` em produção por variável de ambiente e o `delivery.mfa.segredo` obrigatório.

## Padrões assumidos (não bloqueiam)

- **`429` no reenvio rápido** e **uma única mensagem de erro** para qualquer código inválido: escolhi por segurança e por consistência com o login (`401` genérico). Se preferir outro status, é uma linha na spec.
- **Perfis que não são `CLIENTE`** gravam `email_verificado = true` (a coluna só tem sentido para cliente).
- **Um desafio por usuário:** novo login apaga o anterior; sem job de limpeza.
- **E-mail** em texto simples, com assunto e o código; sem link e sem HTML.
- **Comparação do código** em tempo constante; segredo do HMAC separado da chave do JWT.
- **Bloqueio por tentativas** vale por desafio, não por usuário; um atacante com a senha pode pedir desafios novos. O rate limit global de login está fora desta fatia.
- `Location`, paginação e demais convenções da API não se aplicam: os endpoints novos não criam recurso nem listam nada.
