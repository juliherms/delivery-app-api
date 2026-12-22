# Teste de fumaca do docker compose local (fatia 9): equivalente PowerShell do teste-fumaca.sh.
#
# Uso (na raiz do projeto, com a pilha de pe: docker compose up --build -d):
#   .\docker\teste-fumaca.ps1           # tudo, inclusive reiniciar a pilha (D7, D8, D10)
#   .\docker\teste-fumaca.ps1 -Rapido   # so os checks que nao reiniciam a pilha
#   .\docker\teste-fumaca.ps1 -Dev      # inclui o api-dev; suba antes com: docker compose --profile dev up --build -d
#
# Termina com codigo 0 so se nada falhou. Check que nao pode rodar aparece como [PULOU] e nao conta como ok.
param([switch]$Rapido, [switch]$Dev)

$ErrorActionPreference = 'Continue'
Set-Location (Split-Path -Parent $PSScriptRoot)
Add-Type -AssemblyName System.Net.Http

$Base = if ($env:BASE_API) { $env:BASE_API } else { 'http://localhost:8080' }
$BaseDev = if ($env:BASE_API_DEV) { $env:BASE_API_DEV } else { 'http://localhost:8081' }
$Mailpit = if ($env:MAILPIT_URL) { $env:MAILPIT_URL } else { 'http://localhost:8025' }
# Com -Dev o compose inclui o perfil dev em todos os comandos do script (ps, down, up, logs).
if ($Dev) { $env:COMPOSE_PROFILES = 'dev' }

$script:Ok = 0; $script:Falhas = 0; $script:Pulos = 0
function Ok($m)     { Write-Host "  [ok]     $m"; $script:Ok++ }
function Falha($m)  { Write-Host "  [FALHA]  $m"; $script:Falhas++ }
function Pulou($m)  { Write-Host "  [PULOU]  $m"; $script:Pulos++ }
function Secao($m)  { Write-Host ''; Write-Host "== $m" }
function Confere($descricao, $esperado, $obtido) {
    if ("$esperado" -eq "$obtido") { Ok "$descricao ($obtido)" } else { Falha "${descricao}: esperado '$esperado', obtido '$obtido'" }
}

# Roda um programa nativo e devolve a saida (stdout e stderr juntos) como texto. O codigo de saida fica em $LASTEXITCODE.
function Dk {
    $linhas = & docker @args 2>&1 | ForEach-Object { "$_" }
    ($linhas -join "`n")
}

# HttpClient nao lanca excecao em 4xx/5xx (o Invoke-WebRequest do PowerShell 5.1 lanca).
$cliente = New-Object System.Net.Http.HttpClient
$cliente.Timeout = [TimeSpan]::FromSeconds(30)
function Http($metodo, $url, $corpo = $null, $cabecalhos = @{}) {
    $req = New-Object System.Net.Http.HttpRequestMessage([System.Net.Http.HttpMethod]::new($metodo), $url)
    if ($null -ne $corpo) { $req.Content = New-Object System.Net.Http.StringContent($corpo, [Text.Encoding]::UTF8, 'application/json') }
    foreach ($k in $cabecalhos.Keys) { $req.Headers.TryAddWithoutValidation($k, $cabecalhos[$k]) | Out-Null }
    try {
        $resp = $cliente.SendAsync($req).GetAwaiter().GetResult()
        $texto = $resp.Content.ReadAsStringAsync().GetAwaiter().GetResult()
        [pscustomobject]@{ Codigo = [int]$resp.StatusCode; Corpo = $texto }
    } catch {
        [pscustomobject]@{ Codigo = 0; Corpo = "$($_.Exception.Message)" }
    }
}

if (-not (Test-Path docker/ambiente.env)) {
    Write-Host 'Falta o arquivo docker/ambiente.env. Rode: Copy-Item docker/ambiente.env.example docker/ambiente.env'
    exit 2
}
$amb = @{}
foreach ($linha in Get-Content docker/ambiente.env) {
    $l = $linha.Trim()
    if ($l -eq '' -or $l.StartsWith('#')) { continue }
    $i = $l.IndexOf('=')
    if ($i -gt 0) { $amb[$l.Substring(0, $i).Trim()] = $l.Substring($i + 1).Trim() }
}

function Estado-Servico($servico) {
    $id = (Dk compose ps -q $servico).Trim()
    if (-not $id) { return $null }
    (Dk inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' $id).Trim()
}

function Esperar-Saudavel($servico) { # ate 3 minutos
    for ($n = 0; $n -lt 90; $n++) {
        if ((Estado-Servico $servico) -eq 'healthy') { return $true }
        Start-Sleep -Seconds 2
    }
    $false
}

function Gerar-Cpf { # CPF valido aleatorio, so digitos
    do { $d = 1..9 | ForEach-Object { Get-Random -Minimum 0 -Maximum 10 } } while ($d[0] -eq $d[1])
    $s = 0; for ($i = 0; $i -lt 9; $i++) { $s += $d[$i] * (10 - $i) }
    $d1 = ($s * 10) % 11; if ($d1 -ge 10) { $d1 = 0 }
    $s = 0; for ($i = 0; $i -lt 9; $i++) { $s += $d[$i] * (11 - $i) }
    $s += $d1 * 2
    $d2 = ($s * 10) % 11; if ($d2 -ge 10) { $d2 = 0 }
    (($d -join '') + $d1 + $d2)
}

function Cadastrar-Cliente($email, $cpf, $url = $Base) { # -> codigo HTTP
    $json = '{"nome":"Maria Teste","email":"' + $email + '","senha":"senhaSegura123","cpf":"' + $cpf + '","telefone":"(11) 90000-0000","endereco":{"logradouro":"Rua A","numero":"1","bairro":"Centro","cidade":"Sao Paulo","uf":"SP","cep":"01001-000"}}'
    (Http POST "$url/api/v1/clientes" $json).Codigo
}

function Login-Cliente($email, $url = $Base) {
    Http POST "$url/api/v1/auth/login" ('{"email":"' + $email + '","senha":"senhaSegura123"}')
}

function Total-Emails { # total de mensagens no Mailpit
    try { [int](Invoke-RestMethod "$Mailpit/api/v1/messages").total } catch { 0 }
}

function Esperar-Emails($quantidade) { # espera ate 15 s e devolve o total
    $total = 0
    for ($n = 0; $n -lt 15; $n++) {
        $total = Total-Emails
        if ($total -ge $quantidade) { break }
        Start-Sleep -Seconds 1
    }
    $total
}

function Codigo-Do-Ultimo-Email { # primeiro numero de 6 digitos do texto do e-mail mais recente
    try {
        $lista = Invoke-RestMethod "$Mailpit/api/v1/messages"
        if (-not $lista.messages -or $lista.messages.Count -eq 0) { return $null }
        $msg = Invoke-RestMethod "$Mailpit/api/v1/message/$($lista.messages[0].ID)"
        $m = [regex]::Match($msg.Text, '\d{6}')
        if ($m.Success) { $m.Value } else { $null }
    } catch { $null }
}

function Desafios-No-Banco {
    $s = Dk compose exec -T postgres psql -U $amb['POSTGRES_USER'] -d delivery -tAc 'select count(*) from desafio_mfa'
    $s.Trim()
}

function Token-Admin {
    $r = Http POST "$Base/api/v1/auth/login" ('{"email":"' + $amb['ADMIN_EMAIL'] + '","senha":"' + $amb['ADMIN_SENHA_INICIAL'] + '"}')
    $m = [regex]::Match($r.Corpo, '"token":"([^"]*)"')
    if ($m.Success) { $m.Groups[1].Value } else { '' }
}

# Verifica a assinatura RS256 de um JWT com uma chave publica PEM. Devolve "ok" ou "invalida".
function Assinatura($token, $chavePublica) {
    $partes = $token.Split('.')
    $sig = $partes[2].Replace('_', '/').Replace('-', '+')
    while ($sig.Length % 4 -ne 0) { $sig += '=' }
    $tmp = Join-Path ([IO.Path]::GetTempPath()) ("jwt" + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory $tmp | Out-Null
    try {
        [IO.File]::WriteAllBytes("$tmp\sig.bin", [Convert]::FromBase64String($sig))
        [IO.File]::WriteAllText("$tmp\dados.txt", "$($partes[0]).$($partes[1])", (New-Object Text.UTF8Encoding($false)))
        $r = (& $script:Openssl dgst -sha256 -verify $chavePublica -signature "$tmp\sig.bin" "$tmp\dados.txt" 2>&1 | ForEach-Object { "$_" }) -join "`n"
        if ($r -match 'Verified OK') { 'ok' } else { 'invalida' }
    } finally { Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue }
}

function Contar-Ocorrencias($texto, $padrao) { ([regex]::Matches($texto, $padrao)).Count }

# Fluxo da MFA de ponta a ponta numa API: cadastro, login, e-mail no Mailpit, verificacao e codigo fora dos logs.
function Fluxo-Mfa($url, $servico) {
    $email = "mfa$(Get-Random)$(Get-Random)@exemplo.com"; $cpf = Gerar-Cpf
    try { Invoke-RestMethod -Method Delete "$Mailpit/api/v1/messages" | Out-Null } catch { }
    Confere "[$servico] cadastro do cliente" 201 (Cadastrar-Cliente $email $cpf $url)
    $login = Login-Cliente $email $url
    Confere "[$servico] login do cliente (primeiro passo)" 200 $login.Codigo
    $mDesafio = [regex]::Match($login.Corpo, '"desafio":"([^"]*)"')
    $desafio = if ($mDesafio.Success) { $mDesafio.Groups[1].Value } else { '' }
    if ($desafio -and $login.Corpo -match '"expiraEm"') { Ok "[$servico] resposta traz desafio e expiraEm" } else { Falha "[$servico] resposta sem desafio/expiraEm: $($login.Corpo)" }
    Confere "[$servico] e-mails na caixa do Mailpit" 1 (Esperar-Emails 1)
    $codigo = Codigo-Do-Ultimo-Email
    if ($codigo -match '^\d{6}$') { Ok "[$servico] o e-mail traz um codigo de 6 digitos" } else { Falha "[$servico] codigo nao encontrado no e-mail (obtido: '$codigo')" }
    $verif = Http POST "$url/api/v1/auth/mfa/verificar" ('{"desafio":"' + $desafio + '","codigo":"' + $codigo + '"}')
    Confere "[$servico] POST /auth/mfa/verificar com o codigo do e-mail" 200 $verif.Codigo
    if ($verif.Corpo -match '"token"') { Ok "[$servico] a verificacao devolveu o token" } else { Falha "[$servico] verificacao sem token" }
    if ($codigo) {
        $logs = Dk compose logs $servico
        Confere "[$servico] ocorrencias do codigo nos logs (nunca logar codigo de acesso)" 0 (Contar-Ocorrencias $logs "\b$codigo\b")
    }
}

$script:Openssl = (Get-Command openssl -ErrorAction SilentlyContinue | Select-Object -First 1).Source
if (-not $script:Openssl) {
    $candidato = Join-Path $env:ProgramFiles 'Git\usr\bin\openssl.exe'
    if (Test-Path $candidato) { $script:Openssl = $candidato }
}

try {
    # -----------------------------------------------------------------------------------------
    Secao 'D1: a pilha sobe e a API responde'
    $servicos = @('postgres', 'mailpit', 'api'); if ($Dev) { $servicos += 'api-dev' }
    foreach ($svc in $servicos) {
        $estado = Estado-Servico $svc
        if (-not $estado) { Falha "servico $svc nao esta de pe (rode: docker compose up --build -d)" }
        else { Confere "servico $svc saudavel" 'healthy' $estado }
    }
    Confere 'GET /q/openapi' 200 (Http GET "$Base/q/openapi").Codigo

    Secao 'D2: sem Swagger UI e sem a simulacao do PIX em producao'
    Confere 'GET /q/swagger-ui' 404 (Http GET "$Base/q/swagger-ui").Codigo
    Confere 'GET /q/swagger-ui/' 404 (Http GET "$Base/q/swagger-ui/").Codigo
    Confere 'POST simular-confirmacao' 404 (Http POST "$Base/api/v1/pagamentos/3f2b8c1e-5a4d-4e8b-9c3a-1d2e3f4a5b6c/simular-confirmacao").Codigo

    Secao 'D3: o contrato de producao nao cita simular-confirmacao'
    Confere 'ocorrencias em /q/openapi' 0 (Contar-Ocorrencias (Http GET "$Base/q/openapi?format=json").Corpo 'simular-confirmacao')

    Secao 'D5: login do ADMIN (sem MFA)'
    $token = Token-Admin
    if ($token) { Ok 'login do ADMIN devolveu token' } else { Falha 'login do ADMIN sem token' }

    Secao 'D4: cliente faz login com MFA e o codigo chega a caixa do Mailpit'
    Fluxo-Mfa $Base 'api'

    if ($Dev) {
        Secao 'D6: api-dev (perfil dev) com Swagger UI, simulacao do PIX e e-mail no Mailpit'
        Confere 'GET /q/swagger-ui/ na api-dev' 200 (Http GET "$BaseDev/q/swagger-ui/").Codigo
        Confere 'simular-confirmacao no contrato da api-dev' 1 (Contar-Ocorrencias (Http GET "$BaseDev/q/openapi?format=json").Corpo 'simular-confirmacao')
        Confere 'POST simular-confirmacao sem token (a rota existe)' 401 (Http POST "$BaseDev/api/v1/pagamentos/3f2b8c1e-5a4d-4e8b-9c3a-1d2e3f4a5b6c/simular-confirmacao").Codigo
        Fluxo-Mfa $BaseDev 'api-dev'
    } else {
        Secao 'Sem o perfil dev o api-dev nao existe'
        $ids = Dk ps -aq --filter label=com.docker.compose.project=delivery --filter label=com.docker.compose.service=api-dev
        Confere 'conteineres do api-dev' 0 (@($ids -split "`n" | Where-Object { $_.Trim() }).Count)
    }

    Secao 'D9: a chave de dev nao esta na imagem; so a chave do compose assina'
    $idApi = (Dk compose ps -q api).Trim()
    $img = if ($idApi) { (Dk inspect -f '{{.Image}}' $idApi).Trim() } else { '' }
    if (-not $img) {
        Falha 'imagem da api nao encontrada'
    } else {
        Confere 'arquivos *.pem em /app' 0 (Dk run --rm --entrypoint sh $img -c "find /app -name '*.pem' | wc -l").Trim()
        Confere 'chave privada em texto em /app' 0 (Dk run --rm --entrypoint sh $img -c "grep -rlaE 'BEGIN (RSA )?PRIVATE KEY' /app 2>/dev/null | wc -l").Trim()
        Confere '*.pem dentro do jar da aplicacao' 0 (Dk run --rm --entrypoint sh $img -c "cat /app/app/*.jar | grep -c -a -E '(private|public)Key\.pem'").Trim()
    }
    if (-not $script:Openssl) {
        Pulou 'assinatura do token (openssl nao encontrado)'
    } elseif (-not $token) {
        Falha 'assinatura do token: sem token'
    } else {
        Confere 'token assinado com a chave do compose' 'ok' (Assinatura $token 'docker/chaves/publicKey.pem')
        if (Test-Path src/main/resources/publicKey.pem) {
            Confere 'token NAO valida com a chave de dev' 'invalida' (Assinatura $token 'src/main/resources/publicKey.pem')
        } else {
            Pulou 'chave de dev (src/main/resources/publicKey.pem) nao existe neste clone'
        }
    }

    # -----------------------------------------------------------------------------------------
    if ($Rapido) {
        Secao 'D7, D8 e D10 ignorados (-Rapido)'
        Pulou 'D7 persistencia, D8 chaves ausentes, D10 sem MFA_SEGREDO'
    } else {
        Secao 'D7: os dados sobrevivem a down; down -v zera'
        $email = "fumaca$(Get-Random)$(Get-Random)@exemplo.com"; $cpf = Gerar-Cpf
        Confere 'cadastro novo' 201 (Cadastrar-Cliente $email $cpf)
        Dk compose down | Out-Null
        Dk compose up -d --wait | Out-Null
        if ($LASTEXITCODE -ne 0) { Falha 'a pilha nao voltou depois do down' }
        Confere 'mesmo cadastro depois de down/up (dado persistiu)' 409 (Cadastrar-Cliente $email $cpf)
        Dk compose down -v | Out-Null
        Dk compose up -d --wait | Out-Null
        if ($LASTEXITCODE -ne 0) { Falha 'a pilha nao voltou depois do down -v' }
        Confere 'mesmo cadastro depois de down -v (banco zerado)' 201 (Cadastrar-Cliente $email $cpf)

        Secao 'MFA: com o Mailpit parado o login do cliente devolve 503 e nenhum desafio e criado'
        $email503 = "mfa503$(Get-Random)$(Get-Random)@exemplo.com"; $cpf503 = Gerar-Cpf
        Confere 'cadastro do cliente' 201 (Cadastrar-Cliente $email503 $cpf503)
        $antes = Desafios-No-Banco
        Dk compose stop mailpit | Out-Null
        Confere 'login com o Mailpit parado' 503 (Login-Cliente $email503).Codigo
        $depois = Desafios-No-Banco
        if ($antes -match '^\d+$' -and $depois -match '^\d+$') {
            Confere 'desafios criados pelo login que falhou' 0 ([int]$depois - [int]$antes)
        } else {
            Falha "nao consegui contar os desafios no banco (antes='$antes', depois='$depois')"
        }
        Dk compose start mailpit | Out-Null
        if (Esperar-Saudavel mailpit) { Ok 'mailpit de volta' } else { Falha 'mailpit nao voltou' }

        Secao 'D8: sem as chaves o compose falha com instrucao e nao gera chave'
        Dk compose down | Out-Null
        Move-Item docker/chaves docker/chaves.bak
        Dk compose up -d | Out-Null
        $rc = $LASTEXITCODE
        $logs = Dk compose logs verificar-chaves
        if ($rc -ne 0) { Ok "docker compose up falhou (codigo $rc)" } else { Falha 'docker compose up deveria falhar sem as chaves' }
        if ($logs -match 'gerar-chaves') { Ok 'a mensagem cita docker/gerar-chaves' } else { Falha "mensagem sem docker/gerar-chaves: $logs" }
        if ((Test-Path docker/chaves/privateKey.pem) -or (Test-Path docker/chaves/publicKey.pem)) { Falha 'o compose gerou chave sozinho' } else { Ok 'nenhuma chave foi gerada em silencio' }
        Dk compose down | Out-Null
        if (Test-Path docker/chaves.bak) {
            if (Test-Path docker/chaves) { Remove-Item docker/chaves -Recurse -Force }
            Move-Item docker/chaves.bak docker/chaves
        }
        if ((Test-Path docker/chaves/privateKey.pem) -and ((Get-Item docker/chaves/privateKey.pem).Length -gt 0)) { Ok 'chaves restauradas' } else { Falha 'nao consegui restaurar docker/chaves' }

        Secao 'D10: sem MFA_SEGREDO a api nao sobe e o log cita o segredo'
        $saida = Dk compose run --rm --no-deps -e MFA_SEGREDO= api
        $rc = $LASTEXITCODE
        if ($rc -ne 0) { Ok "api falhou sem MFA_SEGREDO (codigo $rc)" } else { Falha 'api subiu sem MFA_SEGREDO' }
        if ($saida -match 'delivery\.mfa\.segredo') { Ok 'o log cita a propriedade delivery.mfa.segredo (MFA_SEGREDO)' } else { Falha 'o log nao cita delivery.mfa.segredo' }

        Secao 'Deixando a pilha de pe'
        Dk compose up -d --wait | Out-Null
        if ($LASTEXITCODE -eq 0) { Ok 'pilha de volta' } else { Falha 'a pilha nao voltou ao final' }
    }
} finally {
    # Se o script for interrompido no meio do D8, devolve as chaves ao lugar.
    if (Test-Path docker/chaves.bak) {
        if (Test-Path docker/chaves) { Remove-Item docker/chaves -Recurse -Force -ErrorAction SilentlyContinue }
        if (-not (Test-Path docker/chaves)) { Move-Item docker/chaves.bak docker/chaves }
    }
    $cliente.Dispose()
}

Write-Host ''
Write-Host "Resumo: $script:Ok ok, $script:Falhas falha(s), $script:Pulos pulado(s)"
if ($script:Falhas -ne 0) { exit 1 }
