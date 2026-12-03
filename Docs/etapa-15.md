# Etapa 15 — imagens corrigidas sem VEX ativa e Gemini configurável

## Resultado local

- Imagens finais: **zero HIGH e zero CRITICAL brutos**, sem VEX/ignorefile.
- Chat Gemini integrado ao fluxo de tools do Spring AI; STT e TTS nativos por REST.
- Modo `GEMINI`, migration V5 e WAV/MP3 aprovados expressamente pelo solicitante.
- **361 testes lógicos PASS**: 125 unitários backend, 60 IT PostgreSQL, 89 frontend,
  83 Node de gate/histórico VEX e 4 E2E. Smokes Docker, persistência e restore passaram.
- Nenhuma API real de IA foi chamada. Não houve cobrança nem alteração do `.env`
  ou dos volumes do usuário. Configurar uma chave e ativar GEMINI é opt-in posterior.

## 1. Correção dos artefatos

`frontend/Dockerfile` atualiza os pacotes da base Nginx fixada, na mesma linha Alpine:
BusyBox/busybox-binsh/ssl_client **1.37.0-r32**, libcrypto3/libssl3 **3.5.10-r0** e
libxml2 **2.13.9-r5**. Versões são explícitas; incompatibilidade/indisponibilidade
do repositório falha a build em vez de baixar uma versão arbitrária silenciosamente.

`docker/postgres/Dockerfile` deriva da mesma base PostgreSQL **17.12**, atualiza os
pacotes acima e recompila **somente gosu**, da fonte oficial inalterada no commit
`29b939aa5bd4dc588af765b8248f6e39150d2565`, com `go mod verify`, CGO=0 e Go **1.27.3**.
A imagem builder Go é fixada por digest e `GOTOOLCHAIN=local` impede troca automática
de toolchain. O compilador/git não vão para o runtime. O binário não é apresentado
como release binário do fornecedor; o projeto assume sua manutenção/proveniência.
O entrypoint PostgreSQL e a troca para o usuário postgres permanecem os originais.

Compose nativo e full-stack constroem essa imagem. Testcontainers também constrói
o mesmo Dockerfile; o teste de fundação confere a versão Go reportada pelo helper.
O smoke de upgrade continua iniciando a imagem antiga 17.7 **sem build** e trocando
apenas seu volume descartável para a imagem 17.12 corrigida. Saldo, ledger, auditoria,
collation, histórico Flyway e restauração de backup foram conferidos.

### Scan bruto e retirada da exceção

`tools/image-scan.mjs` usa `evaluateReportsStrict`: qualquer **HIGH ou CRITICAL**,
com ou sem patch conhecido, bloqueia. Não importa/carrega a aprovação VEX.
Os JSONs brutos, inventário, metadados da base CVE, IDs/camadas reais das imagens
e checksum do helper ficam registrados. O chmod de arquivos temporários e o
hardening do scanner foram mantidos; erros continuam falhando fechados.

Scan final local: `.validation/security/1796312371637-f87e9ee7/`.
Plataforma validada: linux/amd64; outras arquiteturas exigem seu próprio scan e regressão.

| Imagem | CRITICAL bruto | HIGH bruto | MEDIUM | LOW | UNKNOWN |
|---|---:|---:|---:|---:|---:|
| Backend | 0 | 0 | 126 | 28 | 0 |
| Frontend | 0 | 0 | 3 | 0 | 0 |
| PostgreSQL | 0 | 0 | 1 | 0 | 1 |

Isso corrige os 52 HIGH e o crítico gosu do inventário anterior; **não significa
zero vulnerabilidades** nem aprovação geral para exposição pública.
LOW/MEDIUM/UNKNOWN continuam visíveis e sujeitos a acompanhamento.

Os documentos, hashes e validadores VEX anteriores permanecem históricos, sem
alteração dos JSONs/evidências/prazo. O vencimento original em 01/01/2027 não é
renovado e **não controla mais o scan ativo**. O avaliador legado é usado somente
nos testes do histórico; o CLI e o produtor atuais usam a política estrita.

## 2. Gemini e segurança das operações

### Configuração

O `.env.example` contém as variáveis consumidas por Compose e backend:

```dotenv
LUMORA_ASSISTANT_MODE=MOCK
GEMINI_API_KEY=
GEMINI_MODEL=gemini-3.5-flash-lite
GEMINI_TRANSCRIPTION_MODEL=gemini-3.5-transcribe
GEMINI_SPEECH_MODEL=gemini-3.8-flash-lite-tts
GEMINI_SPEECH_VOICE=Kore
```

Copie apenas as novas linhas para seu `.env` existente, preencha a chave nele e,
quando decidir enviar dados/cobrar uso, altere a única definição ativa de
`LUMORA_ASSISTANT_MODE` para `GEMINI`. Não duplique essa definição nem sobrescreva
senhas/chaves de banco/JWT já existentes. Nunca envie a chave na conversa ou frontend.

O Compose carrega `.env`. A JVM nativa **não**: nesse caso exporte as mesmas
variáveis no terminal/IDE. Modo GEMINI sem chave/modelo válido falha ao configurar,
sem fallback silencioso. Models/voice vazios podem desabilitar áudio independentemente
do texto. MOCK continua padrão sem chave e sem rede de IA.

### Implementação

- `GeminiHttpClient`: host oficial HTTPS fixo (HTTP somente para fixtures em
  127.0.0.1), chave em header, sem redirects/replay, deadline real e limite de
  JSON que considera base64 e mantém limite de áudio decodificado de 2.000.000 bytes.
  Falhas não expõem corpo, chave ou prompt. Sem nova dependência de SDK.
- `GeminiChatModel`: adapter nativo `ChatModel` para o Spring AI existente.
  Usa o engine de captura compartilhado de `OpenAiAssistantInterpreter`, cujo
  nome foi preservado por compatibilidade, e `RestrictedToolCallingManager`.
  Verifica envelope/candidate/parts antes do mapeamento. Zero tools permite
  esclarecimento; exatamente uma function permitida captura intenção. Números
  monetários JSON, owner extra, múltiplas tools e partes inesperadas são recusados.
  `returnDirect` impede segunda chamada ao modelo com resultados das tools.
- `GeminiAudioProvider`: requisições independentes via Interactions API, `store:false`
  solicitado. STT inline, pt-BR, **verbatim**, sem Files API/voice editing, só devolve
  texto revisável. TTS recebe somente template controlado e solicita WAV PCM16 mono
  24 kHz. Não fornece dados do ledger ao modelo nem usa Live API para autorizar operações.
- AudioService valida o binário e rejeita fala de comandos de outro provider. Histórico
  continua distinguindo a origem dos registros antigos; consentimento não migra entre providers.

As opções de retenção solicitadas não constituem garantia sobre a política do
fornecedor. Quotas/deadlines locais não são teto financeiro mensal distribuído.

### Banco, contratos e interface

V5 altera somente a constraint de `assistant_commands.mode` para aceitar
`MOCK`, `OPENAI`, `GEMINI`. GEMINI cabe no VARCHAR(6) existente. V1–V4 não mudaram;
registros antigos não foram convertidos. GeminiMigrationIT prepara V4 populada,
aplica V5 e verifica comandos e checksums anteriores, além de rejeitar modo inválido.

OpenAPI acrescenta GEMINI e `audio/wav`, mantendo rotas, MP3 e códigos do catálogo.
Na UI, Gemini é identificado explicitamente. Chat, transcrição e fala exigem seus
consentimentos; troca de provider os limpa/cancela requests. WAV é validado antes
da URL de playback. Mantidos ausência de autoplay e cleanup de microfone/URLs/requests.
Dinheiro continua BigDecimal/NUMERIC e strings; confirmação explícita/idempotente e
ownership foram exercitados em GEMINI com provider stub, não removidos.

## 3. Validação e limitações

- Backend limpo com perfil integration: **125 unitários + 60 IT**, PostgreSQL real
  na imagem corrigida; nenhum skip/falha. GeminiProviderTest usa rede só loopback;
  GeminiHttpIT stuba todas as operações externas. Não comprova conta/modelo real.
- Frontend: **89 testes**, build de produção e npm audit sem vulnerabilidades
  reportadas. Há casos de consentimento Google, WAV, troca de provider e cleanup.
- **83 testes Node**: política ativa HIGH/CRITICAL mais histórico de decisões VEX.
- Smokes full-stack/recriação/indisponibilidade, upgrade/restore e **4 E2E**: PASS.
- OpenAPI válido (2 warnings antigos: licença e localhost), actionlint: PASS.
- Scan final bruto: PASS, sem suppressões. Builds/testes/scan não iniciaram os
  projetos/volumes reais do usuário. Nenhum deploy ou push de imagem faz parte da entrega.

Teste com Gemini real exige chave/modelos disponíveis e autorização de orçamento,
com dados fictícios primeiro. **Não foi feito neste incremento.** Preços/quotas e
política do free tier devem ser conferidos na conta; menor preço não significa
menor quantidade de tokens, e tokens de áudio não são diretamente comparáveis
entre fornecedores. Uma conta gratuita pode permitir uso do conteúdo para melhorar
produtos; não adotá-la automaticamente para dados financeiros reais.

Fontes: [preços Gemini](https://ai.google.dev/gemini-api/docs/pricing),
[transcrição](https://ai.google.dev/gemini-api/docs/transcribe),
[fala e formatos](https://ai.google.dev/gemini-api/docs/speech-generation),
[fonte gosu](https://github.com/tianon/gosu/tree/29b939aa5bd4dc588af765b8248f6e39150d2565).
