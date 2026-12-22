# Roteiro de fechamento do #38: fatia 9 (Docker Compose local)

Spec `docs/specs/09-docker-compose-local.md`. O #38 é o pai da fatia; fecha quando as US-1 a US-6 estiverem atendidas **com evidência** e as três decisões em aberto da spec estiverem respondidas.
Tempo estimado: 15 minutos, **depois** que o #42 tiver sido conferido (roteiro `09-roteiro-verificacao-t4.md`, PR #48). Este roteiro não repete aquela conferência: ele junta as evidências e fecha o pai.

---

## 0. Pré-requisitos

| Item | Como conferir | Esperado |
|---|---|---|
| #39, #40, #41 fechados | `gh issue view 39 --json state` (e 40, 41) | `CLOSED` (já estão; PRs #44, #46, #47) |
| PR #49 (T4, `Closes #42`) mergeado | `gh pr view 49 --json state` | `MERGED` |
| PR #48 (roteiro do T4) mergeado | `gh pr view 48 --json state` | `MERGED` (é só documentação; pode ir antes) |
| #42 conferido por uma pessoa | comentário no #42 com a evidência do roteiro do T4 | presente |
| `main` atualizada | `git checkout main; git pull --ff-only` | sem conflito |

Se o #42 ainda não foi conferido no PC, **pare aqui**: as US-1 a US-6 só valem de verdade depois dele (os T1 a T3 foram provados com Git Bash; o PowerShell e o navegador são o T4).

## 1. Matriz das histórias

Marque cada linha só com a evidência em mãos (link do PR, comentário ou saída do script).

| História | Evidência | Onde | OK |
|---|---|---|---|
| **US-1** sobe com `docker compose up --build`, sem Java nem Maven | `postgres`, `mailpit`, `api` `healthy`; `GET :8080/q/openapi` `200` (D1); clone limpo seguindo só o README | T1 (#44), T4 (passo 3 do roteiro) | [ ] |
| **US-2** produção sem Swagger UI nem simulação | D2 e D3 no `teste-fumaca` (`404`, 0 ocorrências no contrato) | T1, saída do `.ps1` no #42 | [ ] |
| **US-3** MFA do cliente com o código no Mailpit | D4 e o `503` com o Mailpit parado; conferência visual em `:8025` | T2 (#46), passo 6 do roteiro do T4 | [ ] |
| **US-4** `--profile dev` com Swagger UI e simulação do PIX | D6 (`teste-fumaca -Dev`: 48 ok) e Swagger UI autenticado depois do F5 | T3 (#47), passo 5 do roteiro do T4 | [ ] |
| **US-5** chaves geradas por um passo documentado, fora do git | D8 (sem chaves, o compose falha e cita `gerar-chaves`); D9; `git status` sem `*.pem`; README e `gerar-chaves.ps1` | T1, T4 | [ ] |
| **US-6** dados sobrevivem a `down`, `down -v` zera | D7 (`409` e depois `201`) | T1, T4 (passo 7) | [ ] |

Os exemplos D1 a D10 da spec são todos cobertos por `teste-fumaca` (`.sh` e `.ps1`). Para conferir de uma vez, na raiz:

```powershell
docker compose --profile dev up --build -d --wait
.\docker\teste-fumaca.ps1 -Dev        # esperado: 48 ok, 0 falha(s), 0 pulado(s)
```

`D9` mais `./mvnw test` (671 testes) provam que o compose não mudou a aplicação.

## 2. Decisões em aberto da spec

A spec as deixa com um padrão assumido. Escolha uma opção por linha; o que não for mudado vira decisão registrada.

| # | Pergunta | Padrão (recomendado) | Alternativa | Custo de mudar |
|---|---|---|---|---|
| 1 | Publicar a porta `5432` no host? | **Não.** Evita conflito com um PostgreSQL local; use `docker compose exec postgres psql -U delivery -d delivery` (já no README) | Sim: `ports: "5432:5432"` no `postgres` | Pequeno: uma linha no compose, README e um ticket novo |
| 2 | Rodar o `teste-fumaca` no `mvn verify`? | **Não.** Exige Docker e leva minutos; fica manual ou de CI futuro | Sim, via plugin Maven | Médio: acopla o build ao Docker e o `verify` deixa de rodar sem ele |
| 3 | O `api-dev` aprova o PIX sozinho? | **Sim.** A propriedade `delivery.pix.aprovacao-automatica` vale em todos os perfis, e em produção é **escolha** (CLAUDE.md, seção 6); `simular-confirmacao` é conveniência extra | Não: desligar só no `api-dev` com `DELIVERY_PIX_APROVACAO_AUTOMATICA=false` no `environment` | Pequeno: uma variável no compose |

Para a decisão 3, se quiser ver o comportamento antes de decidir: na `api-dev`, crie um pedido em PIX pelo Swagger UI e consulte `GET /pedidos/{id}/status`: ele passa de `AGUARDANDO_PAGAMENTO` para `CONFIRMADO` em cerca de 10 segundos sem ninguém chamar `simular-confirmacao`.

Se alguma resposta **não** for o padrão, **não feche o #38**: abra um ticket para a mudança e fecha-se o pai quando ele estiver pronto (ou registre que a mudança fica fora da fatia).

## 3. Registrar e fechar (código e tracker)

1. Branch a partir da `main` atualizada:
   ```powershell
   git checkout main; git pull --ff-only
   git checkout -b docs/fechar-fatia-9
   ```
2. Em `docs/specs/09-docker-compose-local.md`, trocar a seção **"Decisões em aberto"** por **"Decisões tomadas"**, com a data e a resposta de cada uma (as três linhas da tabela do passo 2). A seção "Padrões assumidos" pode ficar como está.
3. No CLAUDE.md, a seção 13 ("Fora do escopo") não muda. Confirmar apenas que a seção 3 já traz os comandos do compose (entrou no T4).
4. Commit, push e PR **sem** `Closes #38` (o fechamento é pelo `gh`, depois do merge, para ficar claro que foi decisão de uma pessoa):
   ```powershell
   gh pr create --base main --title "docs: decisões da fatia 9 (docker compose local)" --body-file <arquivo> # com "Refs #38"
   ```
5. Depois do merge, marcar os quatro itens do #38 e fechá-lo, com um comentário de resumo:
   ```powershell
   gh issue edit 38 --body-file <corpo com os 4 itens marcados e as 3 decisões respondidas>
   gh issue close 38 --comment "Fatia 9 concluída: US-1 a US-6 atendidas (ver o comentário do #42 para a evidência) e decisões registradas na spec."
   ```
   Lembre que `gh issue view --json body --jq .body` devolve o corpo como texto único; para editar, leia, troque `- [ ]` por `- [x]` e grave por `--body-file`.

## 4. O que fica fora (não bloqueia o fechamento)

- **T6 da fatia 8 (#27)**, que é humano e segue aberto, e o **pai da fatia 8 (#21)**: independentes desta fatia.
- **T6 da fatia 7 (#19)**: SMTP real e `MFA_SEGREDO` de verdade. O compose usa o Mailpit; um SMTP real é outra conferência.
- Linux e macOS: os scripts Bash foram exercitados só no Git Bash do Windows.
- CI que rode o compose: não existe; seria um ticket novo se a decisão 2 mudar.

## Evidência a devolver

| Item | Onde |
|---|---|
| Matriz do passo 1 preenchida, com links | comentário no #38 |
| Respostas às três decisões | comentário no #38 e na spec |
| PR de registro das decisões (se houver) | #38 |
| Confirmação de que o #38 foi fechado | `gh issue view 38 --json state` |
