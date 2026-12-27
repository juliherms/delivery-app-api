# CLAUDE.md — API de Delivery de Pedidos

Este arquivo orienta o Claude (e qualquer pessoa que entrar no projeto) sobre o propósito, as regras de negócio, a arquitetura e as convenções desta API. **Leia antes de gerar ou alterar código.**

---

## 1. Visão geral

API REST de delivery que:

- Lista **restaurantes cadastrados** e seus **produtos agrupados por categoria**, com preço.
- Permite que **clientes cadastrados** façam pedidos.
- Aceita pagamento em **dinheiro na entrega**, **PIX** ou **cartão de crédito** (PIX e cartão são **simulados**, ver seção 6).
- Permite **acompanhar o status** do pedido até a entrega.

### Perfis de usuário

| Perfil | O que faz |
|---|---|
| `CLIENTE` | Cadastra-se, navega no cardápio, faz pedidos, paga e acompanha a entrega |
| `RESTAURANTE` | Mantém categorias e produtos, aceita/recusa e prepara pedidos |
| `ENTREGADOR` | Aceita entregas disponíveis e atualiza o status da entrega |
| `ADMIN` | Aprova/bloqueia restaurantes e entregadores, gerencia a plataforma |

---

## 2. Stack

- **Java 21** (use records, `sealed`, pattern matching e text blocks quando fizer sentido)
- **Quarkus** (versão LTS mais recente)
  - `quarkus-rest` + `quarkus-rest-jackson` — endpoints REST
  - `quarkus-hibernate-orm-panache` — persistência (padrão **Repository**, não Active Record)
  - `quarkus-jdbc-postgresql` — driver
  - `quarkus-flyway` — migrações de banco
  - `quarkus-hibernate-validator` — validação de entrada
  - `quarkus-smallrye-jwt` + `quarkus-smallrye-jwt-build` — autenticação JWT
  - `quarkus-elytron-security-common` — hash de senha (bcrypt)
  - `quarkus-smallrye-openapi` — contrato OpenAPI em `/q/openapi` (todos os perfis) e Swagger UI (só em `dev`/`test`); fatia 8
  - `quarkus-smallrye-health` — health checks
  - `quarkus-scheduler` — confirmação assíncrona dos pagamentos simulados
  - `quarkus-mailer` — envio do código de acesso (MFA e verificação do e-mail) ao cliente; adicionada na fatia 7 porque não há outro canal para entregar o código. Fica atrás de uma interface (como `ProcessadorPagamento`); em `dev`/`test` o Quarkus guarda os e-mails em memória, sem SMTP
- **PostgreSQL 16** (os testes e o modo dev fixam `postgres:16` no Dev Services)
- **Maven** (wrapper `./mvnw`)
- Testes: **JUnit 5**, **RestAssured**, **Quarkus Dev Services** (sobe o PostgreSQL via Testcontainers automaticamente)

---

## 3. Comandos

```bash
./mvnw quarkus:dev                 # roda em modo dev (Dev Services sobe o PostgreSQL)
./mvnw test                        # testes unitários e de integração
./mvnw verify                      # build completo + testes
./mvnw package -Dquarkus.package.jar.type=uber-jar   # gera o jar

# Docker Compose local (fatia 9): API de produção + PostgreSQL + Mailpit
bash docker/gerar-chaves.sh                          # (ou .\docker\gerar-chaves.ps1) uma vez; par JWT só do compose
cp docker/ambiente.env.example docker/ambiente.env   # (ou Copy-Item); NÃO use .env na raiz
docker compose up --build                            # API em :8080; Mailpit em :8025
docker compose --profile dev up --build              # inclui a api-dev (:8081, Swagger UI)
bash docker/teste-fumaca.sh [--rapido] [--dev]       # (ou .\docker\teste-fumaca.ps1 [-Rapido] [-Dev])
```

- Variáveis do compose ficam em `docker/ambiente.env` (via `env_file`), nunca em `.env` na raiz: o Quarkus lê o `.env` do diretório atual e ele sequestraria `./mvnw test` e `quarkus:dev`.
- `ADMIN_EMAIL` e `ADMIN_SENHA_INICIAL` são **obrigatórias** fora de `dev`/`test` (`delivery.admin.email` vazio impede a subida); `MFA_SEGREDO` também, no perfil `prod`.

- Swagger UI: `http://localhost:8080/q/swagger-ui` (só em `dev`/`test`)
- Contrato OpenAPI: `http://localhost:8080/q/openapi` (JSON com `?format=json`; existe em todos os perfis)
- Health: `http://localhost:8080/q/health`

---

## 4. Arquitetura

**Monólito modular** organizado por domínio (não por camada técnica). Cada módulo tem suas próprias camadas internas:

```
src/main/java/br/com/juliherms/
├── cliente/          # cadastro e endereços do cliente
├── restaurante/      # restaurantes, categorias, produtos (cardápio)
├── pedido/           # carrinho → pedido, itens, máquina de estados
├── pagamento/        # pagamento (dinheiro, PIX e cartão simulados)
├── entrega/          # entregadores e acompanhamento da entrega
├── auth/             # login, emissão de JWT, papéis
└── shared/           # exceções, tratamento de erros, utilitários de dinheiro

Dentro de cada módulo:
├── api/              # Resources (JAX-RS) + DTOs de request/response (records)
├── domain/           # entidades, enums, regras de negócio
├── application/      # services / casos de uso (@ApplicationScoped, @Transactional)
└── infra/            # repositories (PanacheRepository), integrações
```

### Regras de arquitetura

- **Resources não contêm regra de negócio**: só recebem, validam e delegam ao service.
- **Nunca exponha entidades JPA na API**: use DTOs (`record`) de entrada e saída.
- Um módulo **não acessa o repository de outro módulo**; chama o service dele.
- `@Transactional` fica na camada `application`, nunca no Resource.
- A comunicação entre módulos para eventos (ex.: "pagamento aprovado") usa **CDI Events** (`Event<T>` / `@Observes`), para manter o baixo acoplamento.

---

## 5. Modelo de domínio

### Entidades principais

- **Usuario**: id, nome, email (único), senhaHash, perfil (`CLIENTE` | `RESTAURANTE` | `ENTREGADOR` | `ADMIN`), ativo, criadoEm
- **Cliente**: usuario, cpf (único), telefone, enderecos (1..N)
- **Endereco**: logradouro, numero, complemento, bairro, cidade, uf, cep
- **Restaurante**: usuario (dono), nome, cnpj (único), endereco, taxaEntrega, status (`PENDENTE_APROVACAO` | `ATIVO` | `BLOQUEADO`), aberto
- **Categoria**: restaurante, nome, ordemExibicao
- **Produto**: categoria, nome, descricao, preco, disponivel
- **Entregador**: usuario, cpf, veiculo, status (`PENDENTE_APROVACAO` | `ATIVO` | `BLOQUEADO`), disponivel
- **Pedido**: cliente, restaurante, entregador (opcional), reservadoEm (instante do aceite da entrega), enderecoEntrega (cópia), itens, subtotal, taxaEntrega, total, formaPagamento, status, criadoEm
- **ItemPedido**: produto, nomeProduto (cópia), precoUnitario (cópia), quantidade, observacao, subtotal
- **Pagamento**: codigo (UUID), pedido, forma (`DINHEIRO` | `PIX` | `CARTAO_CREDITO`), status, valor, trocoPara (só dinheiro), codigoPix (simulado), expiraEm (PIX), ultimos4DigitosCartao, bandeira, transacaoId
- **HistoricoStatusPedido**: pedido, statusAnterior, statusNovo, alteradoPor, alteradoEm

### Regras de negócio

**Cardápio**
- A listagem pública mostra apenas restaurantes `ATIVO` (**inclusive os fechados**, com o campo `aberto`) e, no cardápio, apenas produtos `disponivel = true`.
- O cardápio de um restaurante que não está `ATIVO` retorna `404`.
- Produtos são retornados **agrupados por categoria**, na ordem de `ordemExibicao` (empate por nome). `ordemExibicao` é inteiro ≥ 0, opcional, e empates são aceitos.
- Busca em `GET /restaurantes`: `nome` e `cidade` por "contém", sem diferenciar maiúsculas nem acentos, ordenada por nome.
- Só o dono do restaurante altera o cardápio dele (o `ADMIN` não edita cardápio nesta fase).
- Dono `PENDENTE_APROVACAO` pode montar o cardápio, mas **não pode abrir** o restaurante (`aberto = true` só com `ATIVO`, senão `422`).
- Produto: preço > 0 e ≤ 99999999.99; nome único dentro da categoria (`409`); descrição até 500 caracteres. Produto é apagado de vez; categoria só pode ser apagada se estiver vazia (`422`).
- O `ADMIN` faz `PENDENTE_APROVACAO → ATIVO | BLOQUEADO` e `ATIVO ↔ BLOQUEADO`, nunca volta a pendente. **Bloquear fecha o restaurante** (`aberto = false`) e não cancela pedidos em andamento; só impede pedidos novos.
- Recursos são identificados na URL pelo `codigo` (UUID), nunca pelo id numérico.
- **CNPJ alfanumérico** (fatia 10): as 12 primeiras posições aceitam letras `A-Z` e dígitos, e os 2 dígitos verificadores são numéricos (cada caractere vale o código ASCII menos 48, com os mesmos pesos); CNPJ só numérico continua válido. A entrada é **estrita**: letras maiúsculas ou minúsculas e dígitos, com ou sem máscara (`.`, `/`, `-`) e espaços nas pontas; qualquer outro caractere é `400` no campo `cnpj`. Grava em maiúsculas e sem máscara, e a resposta devolve assim. O CPF não muda.

**Cadastro de cliente**
- Pedido só pode ser feito por usuário autenticado com perfil `CLIENTE`.
- Email e CPF são únicos; o CPF deve ser validado (dígitos verificadores).
- **Duplicidade nos cadastros** (cliente, restaurante e entregador; fatia 10): o `409` traz `errors[]` com `campo` (`email`, `cpf` ou `cnpj`) e `mensagem`. Se e-mail e documento já existem, a mesma resposta traz os dois e o `detail` junta as mensagens; em cadastros simultâneos (corrida) pode vir só um.
- Senha: mínimo de 8 caracteres e armazenada **somente** como hash bcrypt.

**MFA do cliente (verificação do e-mail e código de acesso)** — fatia 7
- Só o perfil `CLIENTE` passa pela MFA; restaurante, entregador e `ADMIN` continuam com login só por senha (o `ADMIN` inicial não fica trancado fora).
- `Usuario` ganha `emailVerificado`. Cliente novo nasce **não verificado** e o cadastro **não** envia código nem devolve token. A migration marca os clientes existentes como verificados.
- Login do cliente em dois passos: senha correta → `200 { desafio, expiraEm }` e envio do **código de acesso** ao e-mail; depois `POST /auth/mfa/verificar { desafio, codigo }` devolve `{ token, expiresIn }`. A resposta do primeiro passo é a mesma para e-mail verificado ou não, e o primeiro código aceito também marca o e-mail como verificado.
- Senha errada, usuário inexistente ou inativo continuam em `401` com a mesma mensagem de hoje. Código errado, expirado ou desafio inexistente/esgotado: `401` genérico, sem dizer qual.
- Código: 6 dígitos, uso único, válido por 10 min; 5 erros invalidam o desafio (o cliente refaz o login); reenvio em `POST /auth/mfa/reenviar { desafio }` no mínimo a cada 60 s (antes disso `429`); o novo código invalida o anterior. Valores em `delivery.mfa.*`.
- O código é guardado **somente** como HMAC-SHA256 com segredo de configuração; nunca em texto puro, nem em log, nem na resposta da API. O `desafio` é um UUID guardado no banco.
- Se o envio do e-mail falhar, o login (ou o reenvio) devolve `503` (Problem Details), **nenhum desafio é criado** e, no reenvio, o código anterior continua valendo.
- Fora do escopo: recuperação de senha, troca de e-mail, "lembrar dispositivo", TOTP/SMS e rate limit global de login.

**Pedido**
- Todos os itens de um pedido pertencem a **um único restaurante**.
- O restaurante precisa estar `ATIVO` e `aberto` no momento do pedido.
- **O preço é sempre calculado no servidor** a partir do cadastro do produto; nunca confie em preço enviado pelo cliente.
- Preço, nome do produto e endereço de entrega são **copiados** para o pedido (snapshot), para que alterações futuras no cardápio não mudem pedidos antigos.
- `total = soma(itens) + taxaEntrega`.
- O cliente só pode **cancelar** enquanto o status for `AGUARDANDO_PAGAMENTO` ou `CONFIRMADO` (ou seja, antes de o restaurante aceitar); depois disso, `409`.
- Criação (`POST /pedidos`): de 1 a 30 itens diferentes; `quantidade` de 1 a 20; `observacao` até 200 caracteres; o mesmo produto em duas linhas retorna `400`. Produto inexistente retorna `404`; produto indisponível ou de outro restaurante retorna `422`.
- `enderecoEntrega` é opcional no corpo do pedido (mesmos campos do cadastro); se omitido, usa o primeiro endereço do cliente. O pedido guarda a cópia do endereço usado.
- Não há idempotência: enviar o mesmo pedido duas vezes cria dois pedidos.
- **Recusa e cancelamento exigem `motivo`**, gravado em `HistoricoStatusPedido` e visível ao cliente. O restaurante recusa ou cancela em `CONFIRMADO` e em `EM_PREPARO`; o Admin cancela qualquer pedido que não esteja `ENTREGUE` nem `CANCELADO`. Transição inválida retorna `409`.
- Recurso de outro cliente ou restaurante retorna `404`. Listagens de pedidos são paginadas, do mais novo para o mais antigo.
- `ItemPedido.produto` é chave anulável (`ON DELETE SET NULL`): apagar um produto já vendido não quebra o histórico, porque o item guarda cópia de nome e preço.

**Dinheiro**
- Use `BigDecimal` com escala 2 e `RoundingMode.HALF_EVEN`. **Nunca `double`/`float`.**
- No banco: `NUMERIC(10,2)`.

### Máquina de estados do pedido

```
AGUARDANDO_PAGAMENTO ──► CONFIRMADO ──► EM_PREPARO ──► PRONTO_PARA_RETIRADA ──► ENTREGADOR_ATRIBUIDO ──► SAIU_PARA_ENTREGA ──► ENTREGUE
        │                    │              │
        └──► CANCELADO ◄─────┴──────────────┘ (restaurante pode recusar até EM_PREPARO)
```

| Transição | Quem pode fazer |
|---|---|
| `AGUARDANDO_PAGAMENTO → CONFIRMADO` | Sistema (pagamento aprovado) |
| `CONFIRMADO → EM_PREPARO` | Restaurante |
| `EM_PREPARO → PRONTO_PARA_RETIRADA` | Restaurante |
| `PRONTO_PARA_RETIRADA → ENTREGADOR_ATRIBUIDO` | Entregador (ao aceitar a entrega; reserva o pedido, com lock otimista contra aceite duplo) |
| `ENTREGADOR_ATRIBUIDO → SAIU_PARA_ENTREGA` | Entregador (ao retirar no restaurante) |
| `SAIU_PARA_ENTREGA → ENTREGUE` | Entregador (o pagamento em dinheiro `PENDENTE` vira `PAGO`) |
| `ENTREGADOR_ATRIBUIDO → PRONTO_PARA_RETIRADA` | Entregador (desistir, motivo opcional) ou Sistema (reserva sem retirada há 15 min, motivo "reserva expirada"); limpa o entregador do pedido |
| `* → CANCELADO` (exige `motivo`, gravado no histórico) | Cliente (até `CONFIRMADO`), Restaurante (até `EM_PREPARO`), Sistema (pagamento recusado/expirado), Admin |

- A máquina de estados fica **no domínio** (ex.: método `pedido.avancarPara(novoStatus, ator)`), que lança exceção em transição inválida.
- **Toda** transição grava um registro em `HistoricoStatusPedido`.
- Pedido em **dinheiro** nasce direto como `CONFIRMADO` (pagamento `PENDENTE` até a entrega; vira `PAGO` quando o pedido chega a `ENTREGUE`; PIX e cartão continuam `APROVADO`). Se o pedido for cancelado antes, o pagamento em dinheiro vira `CANCELADO`. `trocoPara` menor que o total retorna `422`.

---

## 6. Pagamentos (simulados)

Este projeto **não integra gateway real**. Os pagamentos PIX e cartão são simulados, mas a implementação deve ficar atrás de uma interface, para facilitar uma troca futura:

```java
public interface ProcessadorPagamento {
    boolean suporta(FormaPagamento forma);
    ResultadoPagamento processar(Pagamento pagamento);
}
```

| Forma | Comportamento simulado |
|---|---|
| `DINHEIRO` | Sem processamento. Se `trocoPara` for informado, deve ser ≥ total. |
| `PIX` | Pedido nasce `AGUARDANDO_PAGAMENTO`; gera um `codigoPix` fake (copia-e-cola) e o pagamento fica `PENDENTE`. Um job do `quarkus-scheduler` aprova após ~10s (`APROVADO` → pedido `CONFIRMADO` pelo Sistema). Expira em 15 min → pagamento `EXPIRADO` e pedido `CANCELADO` pelo Sistema (motivo "pagamento expirado"). Tempos configuráveis por propriedade (`delivery.pix.*`); no perfil `test` o scheduler fica desligado e os testes chamam o serviço direto; em produção a aprovação automática segue **ligada por escolha** (não há gateway real), e `delivery.pix.aprovacao-automatica=false` deixa só a expiração rodar. Também existe o endpoint `POST /pagamentos/{codigo}/simular-confirmacao` (somente no perfil `dev`/`test`). |
| `CARTAO_CREDITO` | Aprovação síncrona: o pedido já nasce `CONFIRMADO` e o pagamento `APROVADO`. **Regra de teste:** um cartão terminado em `0000` é **recusado**: `POST /pedidos` devolve `201` com o pedido já `CANCELADO` pelo Sistema (motivo "pagamento recusado") e o pagamento `RECUSADO`. O corpo traz número (13 a 19 dígitos), validade `MM/AAAA` não vencida, CVV (3 ou 4 dígitos) e titular; **sem validação de Luhn**; a bandeira é derivada do prefixo. |

**Nunca persista** o número completo do cartão nem o CVV, nem mesmo na simulação. Guarde só os 4 últimos dígitos e a bandeira.

Status de pagamento: `PENDENTE` → `APROVADO` | `RECUSADO` | `EXPIRADO`; dinheiro: `PENDENTE` → `PAGO` (na entrega) | `CANCELADO` (pedido cancelado); `APROVADO` → `ESTORNADO` (simulado, imediato) quando o pedido é cancelado. PIX cancelado pelo cliente com o pagamento ainda `PENDENTE` vira `CANCELADO` (como no dinheiro; `EXPIRADO` é só por tempo). Um pagamento aprovado dispara um CDI Event que confirma o pedido. `trocoPara` só vale para dinheiro (`422` nas outras formas). Pedido `AGUARDANDO_PAGAMENTO` não aparece para o restaurante (some da listagem e o detalhe retorna `404`) até virar `CONFIRMADO`.

---

## 7. Endpoints (contrato inicial)

Base: `/api/v1`. JSON em `camelCase`. Datas em ISO-8601 com fuso (`OffsetDateTime`).

**Públicos**
- `POST /restaurantes` → cadastro de restaurante com dono (nasce `PENDENTE_APROVACAO`; o primeiro `ADMIN` vem de seed/variável de ambiente)
- `POST /auth/login` → JWT direto para `RESTAURANTE`/`ENTREGADOR`/`ADMIN`; para `CLIENTE`, `200 { desafio, expiraEm }` e código enviado por e-mail (MFA)
- `POST /auth/mfa/verificar` → `{ desafio, codigo }` devolve o JWT (cliente)
- `POST /auth/mfa/reenviar` → `{ desafio }` gera e envia novo código (cliente)
- `POST /clientes` → cadastro de cliente
- `GET /restaurantes?cidade=&nome=&page=&size=`
- `GET /restaurantes/{id}/cardapio` → categorias com produtos e preços

**Cliente** (`CLIENTE`)
- `GET|PUT /clientes/me`, `POST /clientes/me/enderecos`
- `POST /pedidos` → cria pedido + pagamento
- `GET /pedidos` (meus pedidos), `GET /pedidos/{id}`
- `GET /pedidos/{id}/status` → status atual + histórico
- `GET /pedidos/{codigo}/acompanhamento` → **SSE** (`text/event-stream`, fatia 6): só o cliente dono (outro cliente ou pedido inexistente: `404`; sem token: `401`), autenticado só por `Authorization: Bearer` (nunca `?token=`). Ao conectar envia o estado atual; depois, um evento por transição com `statusAnterior`, `statusNovo`, `alteradoPor`, `motivo`, `alteradoEm` e, a partir da atribuição, `entregador` (nome e veículo). O servidor fecha o stream em `ENTREGUE`/`CANCELADO` (pedido já finalizado: envia o estado e fecha). Os eventos vêm de um CDI Event disparado **depois do commit**; o stream é em memória por instância (limitação conhecida) e o `GET /pedidos/{id}/status` continua sendo a fonte de verdade.
- `POST /pedidos/{id}/cancelar`
- `POST /pagamentos/{codigo}/simular-confirmacao` → aprova um PIX pendente na hora (**só nos perfis `dev`/`test`**; dono do pedido ou `ADMIN`)

**Restaurante** (`RESTAURANTE`)
- CRUD `/restaurantes/me/categorias` e `/restaurantes/me/produtos`
- `PATCH /restaurantes/me/abertura` (abrir/fechar)
- `GET /restaurantes/me/pedidos?status=`
- `POST /restaurantes/me/pedidos/{id}/aceitar|pronto|recusar` (`recusar` exige `motivo`; aceitar vale para todas as formas de pagamento)

**Entregador** (`ENTREGADOR`)
- `POST /entregadores` (cadastro), `PATCH /entregadores/me/disponibilidade`
- `GET /entregas/disponiveis`
- `GET /entregas/minhas?status=` (acrescentado: as entregas do próprio entregador, inclusive as canceladas depois do aceite)
- `POST /entregas/{codigo}/aceitar|retirar|entregue|desistir` (`{codigo}` é o `codigo` UUID do pedido)
- Regras: só entregador `ATIVO` e disponível lista e aceita (`422`); pode ter **várias entregas ativas ao mesmo tempo**; só o entregador atribuído retira, entrega e desiste (outro recebe `404`; fora do estado certo, `409`). A lista de disponíveis mostra só restaurante (nome e endereço), bairro e cidade da entrega, taxa e forma de pagamento; endereço completo, nome e telefone do cliente e o troco aparecem **depois do aceite**. O cliente (e o restaurante) veem nome e veículo do entregador a partir de `ENTREGADOR_ATRIBUIDO`, sem CPF, email nem telefone.
- Bloquear um entregador desliga a disponibilidade e impede aceites novos, sem cancelar as entregas em andamento (ele ainda pode retirar e entregar as que reservou). Tempo da reserva em `delivery.reserva.*`; o job fica desligado no perfil `test`.

**Admin** (`ADMIN`)
- `PATCH /admin/restaurantes/{codigo}/status`, `PATCH /admin/entregadores/{codigo}/status` (o de restaurante na fatia 2; o de entregador na fatia 5; mesmas regras de transição)
- `GET /admin/pedidos?status=`, `POST /admin/pedidos/{codigo}/cancelar` (exige `motivo`)

### Convenções de API

- Listagens são **paginadas** (`page`, `size`, padrão 20, máximo 100) e retornam `{ content, page, size, totalElements }`.
- Erros seguem o **RFC 7807 (Problem Details)**: `type`, `title`, `status`, `detail`, `errors[]` (para validação e para o `409` de e-mail, CPF ou CNPJ já cadastrado; os demais `409` não o trazem).
  Isso vale para **todo** erro de entrada: JSON malformado, tipo errado, enum inválido (`400`, título "Corpo da requisição inválido", sem expor classes internas) e corpo ausente (`400`, `errors[].campo = "corpo"`). Todo parâmetro de corpo de um Resource é `@NotNull @Valid`.
- `401` (sem token ou token inválido) e `403` (perfil sem permissão) vêm da camada de segurança do Quarkus e saem **sem corpo**; o contrato OpenAPI os documenta assim. O `401` do login e da MFA é de negócio e sai com Problem Details.
- Códigos: `201` + header `Location` na criação, `204` sem corpo, `400` validação, `401` sem token, `403` sem permissão, `404` não encontrado, `409` conflito/transição inválida, `422` regra de negócio violada.
- Use `@RolesAllowed` em todos os endpoints protegidos e **verifique a posse do recurso** (o cliente só vê os próprios pedidos; o restaurante só vê os pedidos dele).

---

## 8. Banco de dados

- Toda alteração de schema é feita **apenas via Flyway** (`src/main/resources/db/migration/V{n}__descricao.sql`). Nunca use `hibernate-orm.database.generation=update`.
- Tabelas e colunas em `snake_case`, nomes no singular (`pedido`, `item_pedido`).
- PKs `BIGINT GENERATED ALWAYS AS IDENTITY`; IDs expostos na API podem ser `UUID` (coluna `codigo`) para não vazar sequência.
- Crie índices para FKs e para os filtros mais comuns (`pedido.status`, `pedido.cliente_id`, `pedido.restaurante_id`).
- Use `@Version` em `Pedido` e `Pagamento` (lock otimista) para evitar transições concorrentes.
- Seeds de desenvolvimento ficam em `src/main/resources/import-dev.sql` (somente no perfil `dev`).

---

## 9. Segurança

- JWT assinado (RS256), com expiração de 1h; claims: `sub` (`codigo` UUID do usuário, não o id numérico, para não vazar a sequência), `groups` (perfil), `email`.
- Os testes usam um par de chaves próprio em `src/test/resources/jwt-test-*.pem` (versionado, só para teste); o par de dev em `src/main/resources/` fica fora do git.
- Erros de persistência só viram `409` quando forem violação de UNIQUE (SQLState `23505`); qualquer outra falha segue como erro real.
- Chaves nunca são versionadas; em dev, gere-as em `src/main/resources/` e coloque-as no `.gitignore`.
- Nunca logue senha, token, código de acesso, dados de cartão ou CPF completo (mascarar: `***.456.789-**`).
- Valide toda entrada com Bean Validation nos DTOs (`@NotBlank`, `@Positive`, `@Email`, `@Size` etc.).

---

## 10. Testes

- Todo caso de uso novo precisa de teste.
- **Domínio** (máquina de estados, cálculo de total, regras de pagamento): testes unitários puros, sem Quarkus.
- **API**: `@QuarkusTest` + RestAssured, contra o PostgreSQL do Dev Services (não use H2).
- Cenários obrigatórios do pedido: fluxo feliz até `PRONTO_PARA_RETIRADA` (fatia 3) e até `ENTREGUE` (fatia 5), cartão recusado (`0000`), PIX expirado, transição inválida (`409`), cliente acessando pedido de outro (`403`/`404`), restaurante fechado (`422`).
- Cenários obrigatórios da MFA (fatia 7): login do cliente em dois passos até o JWT, código errado, código expirado, 5 erros que invalidam o desafio, reenvio antes de 60 s (`429`), falha no envio do e-mail (`503` sem desafio criado) e login de não-cliente sem MFA. Os testes leem o código no `MockMailbox` do `quarkus-mailer`.
- Nomeie os testes descrevendo o comportamento: `deveCancelarPedidoQuandoPixExpirar()`.

---

## 11. Convenções de código

- Código, nomes de classes, métodos e tabelas em **português** (domínio de negócio); termos técnicos consagrados ficam em inglês (`Resource`, `Repository`, `Service`, `DTO`).
- DTOs como `record` com sufixo `Request`/`Response` (ex.: `CriarPedidoRequest`, `PedidoResponse`).
- Injeção por construtor (sem `@Inject` em campo).
- Exceções de negócio estendem `NegocioException` e são convertidas para Problem Details por um `ExceptionMapper` em `shared`.
- Sem Lombok.
- Logs estruturados (JSON em produção) e com o `codigo` do pedido nos logs de pedido/pagamento.

---

## 12. Como o Claude deve trabalhar neste projeto

1. Antes de implementar, confira se a mudança respeita a **máquina de estados** (seção 5) e as **regras de pagamento** (seção 6).
2. Ao criar uma entidade nova, crie junto a **migration Flyway**, o **DTO** e os **testes**.
3. Rode `./mvnw test` antes de dar uma tarefa por concluída.
4. Não adicione dependências fora da seção 2 sem justificar.
5. Se uma regra de negócio estiver ambígua, **pergunte** em vez de assumir, e atualize este arquivo com a decisão tomada.
6. **Idioma:** todos os agentes (inclusive subagentes e skills como `/align`, `/setup` e `/triage`) devem fazer **perguntas ao usuário em português (pt-BR)**.
7. **Documentação OpenAPI:** todo endpoint novo nasce com `@Operation(summary)` em português, `@Tag` e os erros de regra (`409`/`422`/`429`/`503`) que ele devolve; o `400`, o `401`/`403` e o `404` saem do `ErrosPadraoOASFilter` pela estrutura do endpoint. O teste `OpenApiContratoApiTest` (teste-guarda) falha dizendo qual `método + caminho` está fora do padrão.

---

## 13. Fora do escopo (por enquanto)

- Integração com gateway de pagamento real
- Cálculo de frete por distância (a taxa de entrega é fixa por restaurante)
- Rastreamento por GPS do entregador
- Cupons, avaliações e notificações push
- Front-end / app mobile


## Agent skills

### Issue tracker
Issues live in GitHub Issues (via the `gh` CLI). External PRs are not a triage surface. See `docs/agents/issue-tracker.md`.

### Triage labels
Default vocabulary: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs
Single-context: one `CONTEXT.md` and `docs/adr/` at the root. See `docs/agents/domain.md`.
