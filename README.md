# Lumora AI

Assistente web de finanças pessoais por texto e voz, em desenvolvimento.
Nome adotado provisoriamente conforme a especificação; a pasta local continua `FinMind`.

**Raiz local do repositório:** `D:\Estudo_Pedro\java\Projetos\FinMind\FinMind`.
Abra essa pasta no editor e use-a como raiz dos comandos deste guia. Ela contém
`backend/`, `frontend/`, `Docs/` e o repositório Git com remote `origin`.
O `.git` da pasta externa foi preservado, mas não é o repositório deste código.

**Entrega atual: etapa 15 — assistente por texto e voz com Gemini configurável.** Cadastro, login, carteiras,
categorias, receitas, despesas, extrato, transcrição editável e resposta MP3 com confirmação financeira manual disponíveis.
O modo padrão é simulado; há adapters Gemini e OpenAI opt-in, ainda sem teste contra APIs reais.
Nenhuma movimentação de dinheiro real.

Em MOCK, a transcrição e o clipe MP3 são fixos e explicitamente simulados, não ASR/TTS reais.
Estado, limites e validações: [Docs/etapa-5.md](Docs/etapa-5.md).

**Estado de segurança atual:** imagens corrigidas com zero HIGH e CRITICAL no scan
bruto, sem VEX ativa. O gate bloqueia ambas as severidades. Configuração Gemini,
V5, WAV/MP3 e resultados: [Docs/etapa-15.md](Docs/etapa-15.md). As etapas abaixo
registram o histórico; suas contagens/exceções anteriores não são o estado atual.

**Empacotamento entregue na etapa 6:** execução completa com Angular/Nginx, Java e
PostgreSQL em Docker, preservando o desenvolvimento nativo. Guia e limites:
[Docs/etapa-6.md](Docs/etapa-6.md).

**Etapa 7 — qualidade:** E2E Playwright versionado e scan Trivy integrados ao CI.
O primeiro scan encontrou vinte ocorrências críticas. Na **etapa 8**, Nginx,
PostgreSQL 17 e Tomcat foram atualizados e o novo scan reduziu o total para **cinco**.
O gate dessa etapa ficou **FAIL**, sem aprovação de segurança/release. Histórico dessas correções:
[Docs/etapa-8.md](Docs/etapa-8.md); histórico do gate: [Docs/etapa-7.md](Docs/etapa-7.md).

**Etapa 9 — VEX em rascunho:** evidências de não aplicabilidade do caso gosu foram
registradas com escopo exato, validade e validação. O rascunho foi preservado como
`under_investigation`, sem aprovação/assinatura e não é consumido pelo gate.
Guia: [Docs/etapa-9.md](Docs/etapa-9.md).

**Etapa 10 — decisão local sob o alias Verificador:** o scan daquela etapa preservou os **cinco
críticos brutos**, classificou somente o caso exato gosu como não aplicável pela VEX
aprovada e manteve **quatro críticos Spring bloqueando o gate**. Não há assinatura,
identidade pessoal verificada ou aprovação de release. [Detalhes](Docs/etapa-10.md).

**Etapa 11 — migração coordenada e gate local PASS:** Spring Boot 4.1.3, Framework
7.0.11 e Spring AI 2.0.2 substituem a stack anterior. A regressão completa passou;
o scan de 03/12/2026 registrou **1 crítico bruto**, o caso exato gosu classificado
pela VEX já aprovada, e **0 críticos efetivos**. Restam findings HIGH; não é aprovação
para produção nem execução nova do CI remoto. [Evidências e limites](Docs/etapa-11.md).

**Etapa 12 — triagem e review:** os 52 HIGH foram classificados sem exclusões;
dois findings do review do SDK foram corrigidos e a regressão passou com **309 testes**.
O novo scan local mantém 0 críticos efetivos e os mesmos 52 HIGH. VEX usa arquivos
locais gratuitos, não uma assinatura comercial. [Entrega](Docs/etapa-12.md),
[triagem](Docs/security/triagem-high-2026-12-03.md) e
[review](Docs/security/review-migracao-2026-12-03.md).

**Etapa 13 — correção do smoke remoto:** uma queda PostgreSQL encapsulada por JPA
retornava 500 em vez do 503 contratado. O mapeamento foi corrigido, incluindo a
falha de rollback que perde o SQLSTATE; **113 unitários + 57 IT** passaram localmente,
sem flexibilizar a expectativa do teste. [Diagnóstico e validação](Docs/etapa-13.md).

**Etapa 14 — scanner no Linux:** os arquivos de imagem exportados recebem permissão
de leitura explícita antes do Trivy, mantendo mount somente leitura e capabilities
removidas. Scan local PASS sem mudanças na VEX/gate. [Detalhes](Docs/etapa-14.md).

## O que já existe

- Backend Java com Spring Boot, JPA, PostgreSQL e Flyway.
- Health checks de liveness e readiness, sem exposição de detalhes de componentes.
- Erros MVC em `ProblemDetail`, mensagens em português/inglês e logs JSON.
- Identificador `X-Correlation-ID` propagado aos logs e à resposta.
- Frontend Angular com Material, página inicial e verificação real da conexão.
- Cadastro e login com Spring Security, BCrypt e JWT de curta duração.
- Área autenticada com consulta do próprio perfil e logout local.
- Sessão somente em memória; tokens não são gravados em armazenamento persistente do navegador.
- Rate limiting local para login/cadastro e catálogo estável de erros.
- Carteiras BRL com saldo zero inicial, categorias próprias e lançamentos imutáveis.
- Saldo e lançamento gravados atomicamente, proteção contra despesas concorrentes e retries idempotentes.
- Extrato com paginação, filtros de carteira, categoria, tipo e período.
- Assistente textual com saldo, listagem, resumo exato de despesas e propostas de receita/despesa.
- Propostas com validade de 10 minutos, confirmação idempotente e auditoria mínima atômica.
- Gravação/upload WAV, normalização local, transcrição editável e MP3 autenticado sem autoplay.
- Consentimentos separados para áudio/chat/fala externa; mídia não confirma operações financeiras.
- Testes MVC, testes PostgreSQL com Testcontainers e testes de componentes/HTTP.
- CI para backend, frontend, OpenAPI e configuração Compose.

## Stack e pré-requisitos

| Ferramenta | Versão selecionada |
|---|---|
| JDK | 21 |
| Spring Boot | 4.1.3 |
| Spring Framework | 7.0.11 — gerenciado pelo BOM do Boot |
| Tomcat embarcado | 11.0.27 — gerenciado pelo BOM do Boot |
| Spring AI | 2.0.2 — ChatClient, tool calling e SDK oficial OpenAI; MOCK padrão |
| Jackson | 3.1.8 na API; Jackson 2.21.8 transitivo do SDK OpenAI |
| Maven | 3.9.11 pelo Wrapper oficial 3.3.4 |
| Angular / Angular Material | 22.3.0 |
| Node.js | Linha 24, mínimo 24.15.0; validado com 24.18.0 |
| npm | Linha 11; validado com 11.16.0 |
| PostgreSQL | 17.12 derivado de base fixada; bibliotecas corrigidas e gosu recompilado com Go 1.27.3 |
| Nginx (Docker) | 1.30.8-alpine de base fixada, com patches Alpine explícitos |
| Testcontainers | 2.0.5 — gerenciado pelo BOM do Boot |

Docker Desktop precisa estar aberto com **Linux containers** e Engine disponível.
Não é necessário instalar Maven globalmente. A primeira execução requer internet
para baixar dependências e imagens. Não é necessária chave OpenAI.

Spring Boot 4.1.3 e Spring AI 2.0.2 foram migrados em conjunto, sem forçar módulos
Framework 7 numa aplicação Boot 3. As versões correlatas seguem os BOMs.
O adapter OpenAI foi compilado e testado com HTTP local simulado, incluindo o fluxo real
de tool calling do SDK. Isso **não comprova execução contra um modelo da API real**.

## Executar localmente — Windows PowerShell

### Opção A — aplicação completa em Docker

**Se já existe volume com PostgreSQL 17.7:** faça backup e valide uma cópia antes
do próximo `up`, que passa a usar 17.12. A atualização foi testada com dados
descartáveis, não aplicada ao seu banco. Cuidados em `Docs/etapa-8.md`.

Se ainda não existir `.env`, copie `.env.example` para `.env` e substitua a senha
PostgreSQL por um valor local. Não publique esse arquivo. Gere/exporte a chave JWT
(exemplo usando Node) e execute na raiz:

```powershell
$env:JWT_SECRET_BASE64 = node -e "process.stdout.write(require('node:crypto').randomBytes(32).toString('base64'))"
docker compose -f compose.app.yaml up --build -d --wait
```

Abra **http://localhost:8088**. Sem Node/JDK no host, gere a chave por uma ferramenta
criptográfica de sua confiança e configure `JWT_SECRET_BASE64` no `.env` local.
As toolchains de build ficam nas imagens intermediárias, não precisam estar no host.

Somente o frontend publica porta de loopback. Este modo usa volume próprio,
`lumora-app_app_postgres_data`; **não importa nem apaga o banco do modo nativo**.
`docker compose -f compose.app.yaml down` preserva dados; não adicione `--volumes`
se quiser conservá-los. `.env` é lido pelo Compose, não pela JVM nativa.

### Opção B — desenvolvimento nativo

O Compose de desenvolvimento também aponta para PostgreSQL 17.12; o mesmo cuidado
com backup/cópia se aplica a um volume já existente. Não apague o volume para atualizar.

### 1. Banco de dados

Na raiz:

```powershell
Copy-Item .env.example .env
```

Edite `.env` e substitua `POSTGRES_PASSWORD` por uma senha **exclusivamente local**.
Não publique esse arquivo.

```powershell
docker info
docker compose up --build -d --wait postgres
```

O arquivo `compose.yaml` continua subindo **somente PostgreSQL**, em `127.0.0.1:5432`.
Neste modo, backend e frontend são executados em terminais separados. Não combine
os dois arquivos Compose; `compose.app.yaml` é a alternativa independente full-stack.

### 2. Backend

Abra um terminal na pasta `backend/`:

```powershell
$env:DB_PASSWORD = '<mesma senha configurada no .env>'
# Cria uma chave aleatória na memória deste terminal, sem imprimi-la ou gravá-la em arquivo.
$env:JWT_SECRET_BASE64 = node -e "process.stdout.write(require('node:crypto').randomBytes(32).toString('base64'))"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

A JVM **não carrega o `.env` da raiz automaticamente**. O valor exportado em
`DB_PASSWORD` deve coincidir com o `POSTGRES_PASSWORD` usado pelo Compose.
`JWT_SECRET_BASE64` também é obrigatório: ao gerar uma nova chave e reiniciar o backend,
tokens assinados com a chave anterior deixam de funcionar. Para reutilizá-la em desenvolvimento,
guarde-a de forma segura fora do Git; não use o placeholder do exemplo como chave.

O backend inicia em `http://127.0.0.1:8080`. Flyway aplica V1–V5 conforme o histórico existente;
se o banco não estiver acessível, a aplicação falha na inicialização em vez de
simular persistência ou trocar silenciosamente para H2.

### 3. Frontend

Em outro terminal, na pasta `frontend/`:

```powershell
npm ci
npm start
```

Abra **http://localhost:4200**, crie uma conta e faça login. A área pessoal fica em `/account`.
Use `/wallets` para criar uma carteira, `/categories` para criar categorias e
`/transactions` para registrar receitas/despesas e consultar o extrato.
Em `/assistant`, envie um comando textual, revise a proposta e confirme somente se os dados estiverem corretos.
Para voz, grave ou envie um WAV, clique em **Transcrever áudio**, revise/edite e use na mensagem.
Nada é enviado ao chat automaticamente. A resposta MP3 fica nos cartões, com controles sem autoplay.
O botão **Verificar conexão** permanece disponível na página inicial.
O proxy de desenvolvimento encaminha `/api/**` e `/actuator/health/**` ao backend,
sem exigir CORS permissivo. A interface funciona com o backend desligado,
mostrando a indisponibilidade após a verificação.

### Linux/macOS

Use os mesmos diretórios e comandos npm/Compose. No backend:

```bash
export DB_PASSWORD='<mesma senha configurada no .env>'
export JWT_SECRET_BASE64="$(node -e 'process.stdout.write(require("node:crypto").randomBytes(32).toString("base64"))')"
sh ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

O Wrapper exige `curl` ou `wget` no primeiro download. O CI utiliza Linux;
a execução local desta entrega foi validada em Windows.

## Endpoints disponíveis

| Método | Rota | Comportamento |
|---|---|---|
| POST | `/api/auth/register` | Cria usuário `USER`, retorna `201`, sem emitir token |
| POST | `/api/auth/login` | Retorna access token Bearer, validade de 900 segundos e perfil |
| GET | `/api/users/me` | Consulta o próprio perfil, exige JWT válido |
| GET/POST | `/api/wallets` | Lista paginada ou criação de carteira com saldo zero |
| GET | `/api/wallets/{id}` | Consulta carteira própria e saldo atual |
| GET/POST | `/api/categories` | Lista paginada ou criação de categoria própria |
| POST | `/api/transactions` | Registra receita/despesa, exige `Idempotency-Key` |
| GET | `/api/transactions` | Extrato paginado com filtros |
| GET | `/api/transactions/{id}` | Consulta lançamento próprio |
| POST | `/api/assistant/chat` | Consulta ou cria proposta, nunca registra lançamento |
| POST | `/api/assistant/commands/{id}/confirm` | Confirma proposta própria, com replay idempotente |
| GET | `/api/assistant/history` | Histórico mínimo próprio, paginação, modo e requisito de consentimento |
| POST | `/api/assistant/transcriptions` | WAV validado para texto editável; não envia chat nem confirma lançamento |
| POST | `/api/assistant/speech` | MP3 da mensagem controlada de uma resposta própria, disponível por tempo limitado |
| GET | `/actuator/health` | Saúde agregada, incluindo banco; retorna nomes dos grupos |
| GET | `/actuator/health/liveness` | Saúde do processo, independente do banco |
| GET | `/actuator/health/readiness` | Disponibilidade para atender, incluindo conexão ao PostgreSQL |

Saudável: `200`. Indisponível/não pronto: `503`.
Os health checks mantêm o formato nativo do Actuator, não `ProblemDetail`.
Somente `health` é exposto no Actuator; `/actuator/env` e a descoberta `/actuator` não são publicados.
Esses caminhos não permitidos agora são bloqueados pela segurança antes do MVC, em vez de retornar o `404` da etapa 1.

```powershell
Invoke-RestMethod http://127.0.0.1:8080/actuator/health/readiness
```

Contrato: [Docs/openapi.yaml](Docs/openapi.yaml). Não há Swagger UI nesta etapa.
O contrato principal referencia [Docs/finance.openapi.yaml](Docs/finance.openapi.yaml) e
[Docs/assistant.openapi.yaml](Docs/assistant.openapi.yaml) e [Docs/audio.openapi.yaml](Docs/audio.openapi.yaml);
mantenha os quatro juntos ao distribuir o contrato.
Erros: [Docs/error-catalog.yaml](Docs/error-catalog.yaml), usando `ProblemDetail` com `code`.
Erros `400` incluem `details: [{field, message}]`, sem reproduzir valores enviados.

### Autenticação e sessão

- E-mail normalizado (remoção de espaços externos e conversão para minúsculas), único no banco.
- Senhas com ao menos 12 caracteres Unicode e até 72 bytes UTF-8. Não são normalizadas,
  removidas de espaços ou truncadas; BCrypt utiliza custo 12 e salt individual.
- JWT HS256: assinatura, emissor, destinatário, UUID do usuário, datas e lista de papéis validados.
  Validade de 15 minutos, tolerância de relógio de até 30 segundos e identificador `jti` aleatório.
- O Angular envia `Authorization: Bearer ...` apenas à API relativa da aplicação,
  nunca a URLs externas, login/cadastro ou health checks.
- Recarregar a página, abrir outra aba ou fechar o navegador exige novo login.
- Logout apaga apenas a sessão local: um token copiado continua válido até expirar.
  Não há refresh token, revogação ou endpoint de logout no servidor nesta etapa.
- Limites padrão por IP de conexão: login **10 solicitações/15 minutos**, cadastro
  **5 solicitações/hora**, incluindo falhas. `429` inclui `Retry-After`.
  O limitador é local, limitado em memória e reinicia com o processo; não serve como
  proteção distribuída. `X-Forwarded-For` não é usado como identidade confiável.

Exemplo de chamada autenticada no PowerShell, usando apenas dados fictícios:

```powershell
$body = @{ email = 'demo@example.com'; password = 'Senha-ficticia-para-demo' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8080/api/auth/register -ContentType 'application/json' -Body $body
$session = Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8080/api/auth/login -ContentType 'application/json' -Body $body
Invoke-RestMethod -Uri http://127.0.0.1:8080/api/users/me -Headers @{ Authorization = "Bearer $($session.accessToken)" }
```

Não publique o conteúdo de `$session` nem use dados reais na demonstração.

### Controle financeiro manual

1. Crie uma carteira: ela sempre começa com **R$ 0,00**.
2. Crie ao menos uma categoria de receita e uma de despesa.
3. Registre uma receita para representar o saldo inicial ou um recebimento.
4. Registre despesas até o saldo disponível; não é permitido saldo negativo.
5. Consulte o extrato e as carteiras. O saldo mostrado vem do backend, sem estimativa local.

Valores monetários trafegam como **strings decimais**, por exemplo `"45.00"`, não como números JSON.
O backend usa `BigDecimal`/`NUMERIC(19,2)` e o frontend formata os valores sem `parseFloat` ou `Number`.
Limite: `99999999999999999.99`; entrada positiva, até duas casas decimais, sem arredondamento silencioso.
A interface aceita vírgula ou ponto no formulário e envia a representação decimal canônica.

Todos os recursos são privados. Proprietário vem do JWT validado, nunca do body ou de `userId`
na query. Carteira, categoria ou lançamento inexistente/de outro usuário retorna o mesmo `404`.
Categorias têm tipo fixo (`INCOME`/`EXPENSE`) e devem corresponder ao lançamento.
Nomes iguais são permitidos; os IDs distinguem recursos.

O header `Idempotency-Key` deve ser um UUID completo. A mesma chave para o mesmo usuário e
payload normalizado retorna o lançamento original com `201` e `Idempotency-Replayed: true`, sem
alterar o saldo novamente. Reutilizar uma chave confirmada com dados diferentes retorna `409`.
Falhas fazem rollback de saldo, lançamento e reserva da chave.

A interface reutiliza a chave ao reenviar os mesmos dados após uma falha, mas mantém essa chave
somente na memória da tela. **Antes de editar os dados ou sair após um timeout, consulte o extrato**:
a operação pode ter sido salva. Não há recuperação automática da chave após navegação/reload.

Listas retornam `{items, pagination: {page, size, totalItems, totalPages}}`:
`page` começa em 0, `size` padrão 20 e máximo 100. O extrato aceita `walletId`, `categoryId`, `type`,
`from` inclusivo e `to` exclusivo, com timestamps ISO 8601 e fuso explícito.
A data é referência do registro, não agendamento: a gravação afeta o saldo imediatamente.
Ainda não há edição, exclusão, estorno, transferência ou ajuste direto de saldo.

Exemplo de receita manual usando a sessão do exemplo anterior:

```powershell
$headers = @{ Authorization = "Bearer $($session.accessToken)" }
$wallet = Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8080/api/wallets -Headers $headers -ContentType 'application/json' -Body '{"name":"Principal"}'
$category = Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8080/api/categories -Headers $headers -ContentType 'application/json' -Body '{"name":"Salário","type":"INCOME"}'
$operationHeaders = @{ Authorization = $headers.Authorization; 'Idempotency-Key' = [guid]::NewGuid().ToString() }
$transactionBody = @{ walletId = $wallet.id; categoryId = $category.id; type = 'INCOME'; amount = '1500.00'; occurredAt = [DateTimeOffset]::UtcNow.ToString('o'); description = 'Receita fictícia' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8080/api/transactions -Headers $operationHeaders -ContentType 'application/json' -Body $transactionBody
```

Em um retry, reutilize **os mesmos** `$operationHeaders` e `$transactionBody`; não gere outra chave para repetir a operação.

### Assistente por texto

Por padrão, `lumora.assistant.mode=MOCK`: um interpretador determinístico de exemplos em português,
**sem LLM e sem envio à OpenAI**. As consultas e confirmações usam o PostgreSQL real; confirmar
uma proposta no modo simulado também cria um registro no banco local, não um resultado fictício.

1. Abra `/assistant`; a interface carrega modo e histórico antes de permitir o envio.
2. Selecione uma carteira para consultar saldo ou criar propostas. Categoria é opcional se o nome no texto for exato e único.
3. Envie um exemplo: `Qual meu saldo?`, `Quanto gastei neste mês?`, `Liste minhas últimas despesas`,
   `Gastei 45 reais com Alimentação hoje` ou `Recebi 1500 reais de Salário hoje`.
4. Para uma escrita, confira **tipo, carteira, categoria, valor, data e fuso** e clique em **Confirmar lançamento**.
   Enviar `sim`, pedir para ignorar regras ou reenviar texto não confirma nada.
5. Se perder a resposta, use **Atualizar histórico** antes de reenviar: o chat não tem deduplicação de mensagens
   e pode criar outra proposta. A confirmação é idempotente por comando, não entre comandos diferentes.

Comandos são independentes, sem memória de conversa no modelo. Informe um valor numérico explícito,
sem separador de milhares e com até duas casas decimais. Datas usam o fuso informado pelo dispositivo;
o horário de referência é o início desse dia, não um horário real inferido pela IA. As propostas expiram em 600 segundos.
O backend pode pedir esclarecimento; revise sempre a interpretação, que não é uma garantia de entendimento perfeito.

Consultas exibem cartões com dados calculados no backend. Totais de despesas são agregados no banco,
não somados pela IA nem limitados à primeira página. A listagem do assistente mostra até 20 registros e informa o total.
O histórico guarda apenas intenção, estado, proposta e vínculo ao lançamento; não guarda o texto original,
a prosa do provedor ou snapshots dos valores de consultas. As últimas 20 respostas locais ficam apenas na tela atual.

#### OpenAI opcional — ativação explícita e possível cobrança

Para Gemini, opção nova para chat/transcrição/fala, veja [configuração da etapa 15](Docs/etapa-15.md#configuração).
O `.env.example` já inclui `GEMINI_API_KEY`, `GEMINI_MODEL`,
`GEMINI_TRANSCRIPTION_MODEL`, `GEMINI_SPEECH_MODEL` e `GEMINI_SPEECH_VOICE`.
Preencha somente seu `.env`, depois altere `LUMORA_ASSISTANT_MODE=MOCK` para
`GEMINI`. Compose o carrega; execução nativa exige exportar essas variáveis no
terminal/IDE. Não haverá chamada real enquanto permanecer em MOCK.

No terminal do backend, além de `DB_PASSWORD` e `JWT_SECRET_BASE64`:

```powershell
$env:LUMORA_ASSISTANT_MODE = 'OPENAI'
$env:OPENAI_API_KEY = '<sua chave privada>'
$env:OPENAI_MODEL = '<modelo compatível com Chat Completions, tools e opções configuradas>'
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

No Linux/macOS, exporte as mesmas três variáveis antes de `sh ./mvnw ...`.
Não use os placeholders literalmente e não publique as variáveis. A JVM não carrega o `.env` da raiz automaticamente.
No modo OPENAI, a interface avisa sobre envio externo/cobrança e exige consentimento por mensagem;
o backend exige `providerConsent=true` antes de interpretar o texto.

O provedor recebe somente a mensagem e as definições das ferramentas, sem consultas financeiras do banco,
IDs confiáveis de proprietário, credenciais JWT ou histórico. A mensagem digitada ainda pode conter dados
financeiros pessoais. A opção `store:false` é solicitada, mas não constitui garantia sobre a retenção do provedor.
Não cole senhas, tokens ou chaves no texto: o conteúdo digitado é enviado conforme autorizado.

Limites padrão: 2000 caracteres, 10 solicitações por usuário/minuto, 2 execuções paralelas, deadline de 15 segundos,
512 tokens máximos de saída e uma ferramenta por mensagem. Não há retry automático ao provedor.
Os limites são locais a um processo, não um controle de custo distribuído ou mensal.

#### Voz — gravação, transcrição e resposta MP3

A captura exige permissão de microfone e contexto seguro (HTTPS ou localhost).
Sem suporte/permissão, use upload WAV ou digite. O microfone é liberado ao parar;
o áudio é normalizado localmente e só é enviado após **Transcrever áudio**.
Revise **Transcrição editável**, use na mensagem e envie o comando explicitamente.
Limites: WAV PCM16 mono 16000 Hz, 1–60 segundos, até 2.000.000 bytes.

No cartão, **Gerar áudio da resposta** oferece playback manual, sem autoplay.
MOCK utiliza transcrição fixa e clipe fixo em inglês, não reconhecimento/síntese reais.
OPENAI gera voz apenas da mensagem controlada do backend, não de todo o cartão financeiro.
Há consentimentos próprios para transcrição, mensagem de chat e geração de fala.
Falha de áudio não desfaz nem repete confirmação financeira; o texto continua disponível.

Para habilitar as capacidades reais, exporte também `OPENAI_TRANSCRIPTION_MODEL`,
`OPENAI_SPEECH_MODEL` e `OPENAI_SPEECH_VOICE`, escolhendo valores compatíveis com o SDK.
Sem essas opções, apenas as respectivas funções de áudio ficam indisponíveis, sem bloquear texto.
Quotas de áudio: 6 solicitações por usuário/minuto para cada operação; cache de mensagem
de fala com TTL de 5 minutos. Não há retenção de áudio em banco/disco ou retry automático.
Mais detalhes e evidências em [Docs/etapa-5.md](Docs/etapa-5.md).

**Os testes desta entrega não chamaram a API real nem geraram cobrança.** Um teste real requer chave/modelo válidos,
autorização e dados fictícios, e permanece pendente. A confirmação de uma proposta já criada não chama a IA.
Não reative logging de conteúdo de `org.springframework.ai` ou `com.openai`: foi desabilitado porque o SDK pode registrar o prompt
em certos erros. Os logs próprios registram somente modo, intenção/status, duração, código e correlação.

## Testes e build

Na pasta `backend/`:

```powershell
# Testes MVC e empacotamento; não exige Docker.
.\mvnw.cmd -B verify

# Verificação completa: inclui banco PostgreSQL descartável e migrations.
.\mvnw.cmd -B -Pintegration verify
```

O segundo comando **exige Docker Engine**. Testcontainers utiliza banco próprio,
credenciais de teste e porta dinâmica; não depende do `.env` nem altera o banco local.
As chaves JWT dos testes são aleatórias e exclusivas do processo; não é preciso exportar a chave de desenvolvimento.
Os testes de integração não são silenciosamente ignorados se Docker estiver indisponível.
Relatórios em `backend/target/surefire-reports/` e `backend/target/failsafe-reports/`.

Na pasta `frontend/`:

```powershell
npm test -- --watch=false
npm run build
npm audit --audit-level=high
```

Na raiz, para validar o contrato:

```powershell
npx --yes @redocly/cli@2.12.0 lint Docs/openapi.yaml
docker compose config --quiet
```

O último comando depende do `POSTGRES_PASSWORD` no `.env` ou no ambiente.
O workflow está em `.github/workflows/ci.yml`: não faz deploy e não requer secrets de IA.
Sua execução no GitHub depende da publicação do projeto em um repositório.

Smoke reproduzível de containers, sem chamadas pagas e sem usar seu volume de dados:

```powershell
node tools/container-smoke.mjs
```

O job `containers` no CI executa esse smoke após testes/contratos. Ele constrói as
imagens, sobe um projeto aleatório, verifica finanças/voz/isolamento/recriação e
remove somente seus próprios containers/volume. A build Docker empacota a aplicação;
os testes JUnit/Vitest são executados separadamente, não embutidos nas imagens.

E2E versionado, na pasta `frontend/` (Docker disponível; dados e secrets efêmeros):

```powershell
npm ci
npx --no-install playwright install chromium
npm run test:e2e
```

Scan das imagens e teste do gate, na raiz:

```powershell
node --test tools/image-scan-gate.test.mjs
node tools/image-scan.mjs
```

O scanner não usa login Scout nem monta Docker socket. Precisa de internet/espaço
para bases CVE/Java; relatórios ficam em `.validation/security/`. **O scan atual
retornou PASS com zero HIGH e CRITICAL brutos, sem VEX ativa**. LOW/MEDIUM/UNKNOWN
permanecem visíveis. O gate atual bloqueia qualquer HIGH/CRITICAL, mesmo sem patch.

Smoke específico da atualização do banco e restauração de backup, somente com dados
descartáveis, na raiz:

```powershell
node tools/postgres-upgrade-smoke.mjs
```

Validação do histórico VEX, preservado para auditoria (não utilizado pelo scan ativo):

```powershell
node tools/validate-vex.mjs
node --test tools/validate-vex.test.mjs tools/image-scan-gate.test.mjs
```

`VALID_DRAFT` significa consistência documental, com `gateEligible=false`.
O rascunho continua recusando `--for-gate`. Para a decisão local aprovada e sua política:

```powershell
node tools/vex-policy.mjs
node --test tools/validate-vex.test.mjs tools/image-scan-gate.test.mjs tools/vex-policy.test.mjs
```

O scan histórico da etapa 11 tinha um crítico bruto e uma decisão não aplicável.
A validade original dessa decisão não foi renovada, e sua expiração não controla
mais a pipeline atual. Detalhes em [Docs/security/vex/README.md](Docs/security/vex/README.md).

## Variáveis de ambiente

| Variável | Consumidor | Padrão / finalidade |
|---|---|---|
| `POSTGRES_PASSWORD` | Compose | Obrigatória; senha local |
| `POSTGRES_DB` | Compose | `lumora` |
| `POSTGRES_USER` | Compose | `lumora` |
| `POSTGRES_PORT` | Compose | `5432`, publicado apenas no loopback |
| `WEB_PORT` | Compose full-stack | `8088`, frontend publicado somente no loopback |
| `DB_PASSWORD` | Backend | Obrigatória, sem valor padrão |
| `DB_URL` | Backend | `jdbc:postgresql://localhost:5432/lumora` |
| `DB_USERNAME` | Backend | `lumora` |
| `JWT_SECRET_BASE64` | Backend | Obrigatória; Base64 de pelo menos 32 bytes aleatórios, sem valor padrão |
| `LUMORA_ASSISTANT_MODE` | Backend | `MOCK` por padrão; `GEMINI` ou `OPENAI` habilitam explicitamente o provedor |
| `GEMINI_API_KEY` | Backend | Obrigatória somente em GEMINI; preencha apenas seu `.env`/ambiente privado |
| `GEMINI_MODEL` | Backend | `gemini-3.5-flash-lite`; chat com tools |
| `GEMINI_TRANSCRIPTION_MODEL` | Backend | `gemini-3.5-transcribe`; vazio desativa STT |
| `GEMINI_SPEECH_MODEL` | Backend | `gemini-3.8-flash-lite-tts`; vazio desativa TTS |
| `GEMINI_SPEECH_VOICE` | Backend | `Kore`; vazio desativa TTS |
| `OPENAI_API_KEY` | Backend | Obrigatória somente em OPENAI, nunca no frontend |
| `OPENAI_MODEL` | Backend | Obrigatória somente em OPENAI; escolher modelo compatível com as opções do adapter |
| `OPENAI_TRANSCRIPTION_MODEL` | Backend | Opcional; modelo STT com saída `text`; ausência desativa transcrição |
| `OPENAI_SPEECH_MODEL` | Backend | Opcional; modelo TTS com saída MP3 |
| `OPENAI_SPEECH_VOICE` | Backend | Opcional; fala requer modelo e voz compatíveis |
| `SERVER_PORT` | Backend | `8080`; atualizar proxy se mudar |
| `SERVER_ADDRESS` | Backend | `127.0.0.1`; não expor esta fundação publicamente |

Limites configuráveis em `application.yaml`, ou pelas variáveis equivalentes do Spring:
`LUMORA_SECURITY_RATELIMIT_LOGINATTEMPTS`, `LUMORA_SECURITY_RATELIMIT_LOGINWINDOWSECONDS`,
`LUMORA_SECURITY_RATELIMIT_REGISTERATTEMPTS`, `LUMORA_SECURITY_RATELIMIT_REGISTERWINDOWSECONDS`
e `LUMORA_SECURITY_RATELIMIT_MAXENTRIES`. A capacidade máxima é limitada a 10.000 IPs por rota;
ao esgotar a capacidade com janelas ativas, novas chaves também recebem `429`, sem descartar clientes ativos.

Se alterar porta, nome ou usuário do PostgreSQL, ajuste também `DB_URL` e
`DB_USERNAME` na JVM. Credenciais de inicialização do PostgreSQL só são aplicadas
em volumes vazios; mudar `.env` não altera a senha de um volume já inicializado.

## Estrutura

```text
backend/
  src/main/java/com/lumora/
    domain/                    Identidade e regras financeiras, sem Spring/JPA
    application/               Casos de uso de autenticação/finanças e portas
    adapters/in/rest/          Controllers, validação e ProblemDetail
    adapters/out/persistence/  JPA de usuários e SQL parametrizado das finanças
    infrastructure/           Segurança, JWT, BCrypt, rate limiting, locale e correlação
  src/main/resources/db/migration/
  src/test/
frontend/
  src/app/{core,shared,features}/
Docs/
  Lumora-AI-Projeto.md          Especificação do produto completo, não status de implementação
  openapi.yaml                 Contrato de autenticação e operações
  finance.openapi.yaml         Contrato financeiro referenciado pelo principal
  assistant.openapi.yaml       Chat, confirmação e histórico do assistente
  audio.openapi.yaml           Transcrição WAV e resposta MP3/WAV autenticadas
  error-catalog.yaml           Códigos HTTP e chaves de mensagens de erro
  etapa-1.md                   Histórico da fundação técnica
  etapa-2.md                   Segurança, fluxos e validações da autenticação
  etapa-3.md                   Regras financeiras, atomicidade e idempotência
  etapa-4.md                   Ferramentas, privacidade e confirmação do assistente
  etapa-5.md                   Captura, transcrição, playback, limites e testes de voz
  etapa-6.md                   Containers, proxy, health, persistência e validação do empacotamento
  etapa-7.md                   E2E versionado, scan e bloqueio crítico com plano de remediação
  etapa-8.md                   Correções compatíveis, upgrade/restore PostgreSQL e cinco críticos restantes
  etapa-9.md                   VEX em rascunho, evidências, validade e validação sem exceção ativa
  etapa-10.md                  Decisão VEX sob Verificador, finding bruto preservado e quatro bloqueios Spring
  etapa-11.md                  Migração Boot/AI/Jackson, regressão completa e gate crítico local PASS
  etapa-12.md                  Triagem dos HIGH, correções do review e preparação da publicação
  etapa-13.md                  Correção do 500/503 em falhas JPA de conexão PostgreSQL
  etapa-14.md                  Permissão de leitura dos arquivos temporários do scanner restrito
  etapa-15.md                  Imagens sem HIGH/CRITICAL/VEX ativa e Gemini, V5 e WAV/MP3
.github/workflows/ci.yml
compose.yaml
compose.app.yaml
tools/container-smoke.mjs
tools/e2e.mjs
tools/image-scan.mjs
tools/postgres-upgrade-smoke.mjs
```

## Cuidados e limites

- Etapa local/educacional, com autenticação básica; **não considerar pronta para produção**.
- Sem confirmação de e-mail, recuperação de senha, MFA, refresh token ou revogação.
- O `409` de e-mail duplicado revela a existência do cadastro; essa escolha está documentada
  para a demonstração local. Antes de uso público, revisar cadastro com verificação de e-mail,
  controles de abuso distribuídos, TLS, gestão/rotação de chaves e auditoria de segurança.
- Sem integrações bancárias ou movimentação real; chamadas de IA somente em GEMINI/OPENAI ativados explicitamente.
- Transferências, estornos, ajustes, orçamentos, relatórios avançados e exclusão de histórico estão fora desta entrega.
- Voz é simulada por padrão; ASR/TTS real opt-in não foi validado contra o provedor. O assistente não fornece aconselhamento financeiro profissional.
- `.env` não é versionado. Nunca enviar tokens, senhas ou áudio pessoal aos logs.
- Flyway controla o schema; Hibernate usa `validate`, não cria/altera tabelas.
- Banco local persistido no volume `lumora_postgres_data`. Use `docker compose stop`
  para pausar ou `docker compose down` para remover containers preservando o volume.
  Não use `down --volumes` se quiser preservar os dados.
- O proxy Angular só existe durante `npm start`; `compose.app.yaml` utiliza o proxy Nginx incluído.
- O full-stack fixa o histórico Flyway em `public` para sobreviver ao schema criado por V1;
  veja o diagnóstico e os cuidados com bancos existentes em `Docs/etapa-6.md`.
- Hardening e imagens corrigidas foram validados. Na etapa 15, Trivy registra zero
  HIGH/CRITICAL brutos, sem VEX ativa. Outros findings permanecem visíveis; esse PASS
  não substitui revisão de segurança/TLS/configuração antes de exposição pública.
- Licença do projeto ainda pendente de decisão. Não foi atribuída uma licença por suposição.

## Referências

Inspirado no [módulo Spring AI da DIO](https://github.com/digitalinnovationone/dio-spring-boot-learning-track/blob/main/05-spring-ai/README.md).
Esta entrega foi estruturada independentemente, com Maven e Angular; não reproduz nem
declara executado o projeto Gradle original.

- [Spring AI — início e compatibilidade](https://docs.spring.io/spring-ai/reference/getting-started.html)
- [Compatibilidade Angular / Node / TypeScript](https://angular.dev/reference/versions)
