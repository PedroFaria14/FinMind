# Etapa 5 — voz, transcrição editável e resposta MP3

## Estado

Backend `0.5.0-SNAPSHOT`; frontend `0.5.0`. Fluxo de voz integrado ao Angular e
validado em MOCK com PostgreSQL e Chrome, incluindo captura/conversão reais do
navegador com dispositivo de microfone sintético e reprodução do MP3.

O adapter OpenAI usa codecs reais do Spring AI contra fixtures HTTP locais nos testes.
Isso não comprova ASR/TTS junto à API real: chamada paga permanece uma validação
separada, não executada nem necessária para a demonstração MOCK.

Não houve nova migration, commit, push ou chamada paga à OpenAI.

## Fluxos disponíveis na API

### Transcrição

`POST /api/assistant/transcriptions`, Bearer `USER`, `multipart/form-data`:

- Parte `audio`: RIFF/WAVE PCM formato 1, mono, 16000 Hz, 16 bits, de **1 a 60 segundos**.
- Arquivo de até **2.000.000 bytes**; validação de assinatura, chunks, duração por amostras
  e consistência do cabeçalho. Nome e MIME enviados não comprovam o formato.
- `providerConsent`: `false` por padrão; deve ser explicitamente `true` em OPENAI.
- Retorno: `{transcript, mode, simulated}`, `Cache-Control: no-store`.
- Texto de 1 a 2000 caracteres, editável pelo cliente; a operação **não chama chat,
  não cria comando e não confirma nada**.

O parser multipart real limita cada arquivo a 2.000.000 bytes e a requisição a
2.100.000 bytes, com threshold de memória igual ao limite da requisição, evitando
spool de uploads aceitos em disco. Multipart inválido/parte ausente retorna `400`
com detalhe por campo; excesso de arquivo ou requisição retorna `413` catalogado.

### Fala

`POST /api/assistant/speech`, Bearer `USER`, JSON:

```json
{"commandId":"<UUID da própria resposta>","providerConsent":false}
```

- Não aceita texto arbitrário nem campos extras.
- Usa somente a **mensagem localizada de template do backend**, não prompt, prosa
  externa ou detalhes completos do cartão financeiro.
- Chat e confirmação retornam `speechAvailable`. O UUID do comando é a referência
  de fala; histórico consulta a disponibilidade, mas não cria nem renova fontes.
- Fonte deve pertencer ao usuário, estar no cache e corresponder ao estado atual
  do comando. Proposta expirada ou alterada durante TTS não retorna áudio obsoleto.
- Retorna `audio/mpeg`, `Cache-Control: no-store`, `X-Assistant-Mode` e
  `X-Audio-Simulated`. O cliente deve oferecer controles, sem autoplay.
- Falha de áudio **não desfaz confirmação anterior nem repete escrita financeira**.
  As mensagens de indisponibilidade foram ajustadas para preservar essa distinção.

Contrato completo: [audio.openapi.yaml](audio.openapi.yaml), integrado ao principal.
`history.audio` informa capacidades de transcrição/fala e se são simuladas.

## MOCK e OPENAI

MOCK permanece padrão, sem credencial e sem rede externa:

- Transcrição fixa: `Gastei 45 reais com Alimentação hoje`.
- MP3 fixo em inglês, que declara ser uma demonstração e não o conteúdo dinâmico
  do comando. **Não é ASR nem síntese real da resposta.**
- `audio-demo.mp3.base64` é um recurso estático gerado por
  `node backend/tools/generate_demo_audio.mjs` com FFmpeg/flite de desenvolvimento.
  A aplicação não executa FFmpeg, shell nem decodificador externo em runtime.

OPENAI é opt-in conforme a etapa 4. Além de `OPENAI_API_KEY` e `OPENAI_MODEL`,
exporte no terminal do backend somente as capacidades desejadas:

| Variável | Efeito |
|---|---|
| `OPENAI_TRANSCRIPTION_MODEL` | Modelo STT com saída `text`; ausência desativa transcrição |
| `OPENAI_SPEECH_MODEL` | Modelo TTS com saída MP3 |
| `OPENAI_SPEECH_VOICE` | Voz compatível; fala requer modelo e voz |

Ausência dessas variáveis não impede inicialização do chat textual. Nenhum modelo
ou voz real foi validado junto ao provedor nesta entrega. A JVM não carrega `.env`
automaticamente. Consentimento de chat não substitui o de transcrição ou fala.

## Limites e retenção

- Quota padrão: **6 solicitações por usuário/minuto por operação de áudio**,
  independente da quota textual. `429` inclui `Retry-After`.
- Execução de áudio separada do chat: 2 workers, fila zero, timeout de 20 segundos,
  sem retry automático; saturação recusa trabalho, não cria threads ilimitadas.
- Respostas externas limitadas a 2.000.000 bytes antes de o SDK alocá-las inteiras;
  transcrição e frames MP3 são validados antes do retorno.
- Cache de templates: até 20 fontes por usuário/256 globais, validade lógica de
  300 segundos. Leituras não renovam validade; limpeza periódica a cada 30 segundos
  remove entradas expiradas da estrutura em memória.
- Bytes enviados e MP3 gerados não são persistidos em banco/disco ou cache.
  Reinício/evicção elimina fontes. São dados transitórios no processo, não uma
  garantia de apagamento seguro imediato da memória gerenciada da JVM.
- Limites/cache são locais ao processo; implantação multi-instância requer desenho
  próprio de consistência, quotas e roteamento, fora deste incremento.
- Logs próprios sem áudio/texto/chaves, com correlação existente. SDK continua OFF.

## Interface Angular

1. Grave com **Gravar áudio** e **Parar gravação** ou selecione **Enviar arquivo WAV**.
   Gravação usa `MediaRecorder`; `AudioContext` decodifica e `OfflineAudioContext`
   faz downmix/resampling para PCM16 mono 16000 Hz, antes de qualquer envio.
2. Após parar, tracks e timer são liberados. A parada automática é agendada para
   60 segundos; até 1 segundo de atraso de evento é tolerado, limitando os samples
   de saída a 60 segundos. Arquivo enviado é validado localmente e novamente na API.
3. Clique em **Transcrever áudio**; em OPENAI, marque a autorização específica.
4. Edite **Transcrição editável**, clique em **Usar transcrição na mensagem**,
   revise a mensagem e clique em **Enviar comando**. Não há chat ou confirmação implícitos.
5. Confirme a proposta somente pelo botão já existente. Consultas não têm confirmação.
6. **Gerar áudio da resposta** faz POST autenticado pelo HttpClient e cria uma
   object URL local. Valida tipo/tamanho, modo e indicador de simulação do retorno.
   Controles nativos permitem playback manual; não há autoplay.

Consentimentos de transcrição, chat e TTS não são compartilhados e são limpos
após a tentativa. Modo simulado é identificado junto aos controles de voz e fala.
Multipart ou problemas de mídia não desabilitam o caminho textual.
Erros binários `ProblemDetail` são decodificados sem expor detail externo arbitrário.
Nenhuma chave de provedor é recebida pelo frontend.

Cancelamento, navegação, logout e mudança de estado/confirmando descartam trabalho
de mídia obsoleto, cancelam requests e revogam URLs. Até uma permissão de microfone
concedida tardiamente libera suas tracks se a tela já tiver sido cancelada.
Não há áudio em armazenamento persistente do navegador. Conversão offline já
iniciada pode terminar internamente, mas seu resultado é descartado após cancelamento.

Microfone requer navegador compatível, contexto seguro (HTTPS/localhost) e permissão.
Sem suporte/permissão, upload WAV e texto permanecem como alternativas.

Erros novos, definidos no catálogo: `ASSISTANT_AUDIO_TOO_LARGE` (413),
`ASSISTANT_AUDIO_UNSUPPORTED` (415), `ASSISTANT_SPEECH_NOT_FOUND` (404).
WAV malformado usa `VALIDATION_ERROR` (400), com `details[].field=audio`.
Dependência ausente/falha: `ASSISTANT_PROVIDER_UNAVAILABLE` (503); saída inválida:
`ASSISTANT_INVALID_RESPONSE` (502). Mensagens pt-BR/en, sem conteúdo externo bruto.

## Verificação automatizada

```powershell
# Na pasta backend, com Docker disponível:
.\mvnw.cmd -B -Pintegration clean verify
```

Cobertura adicionada:

- WAV nos limites, truncamento, assinatura, formato, overflow e chunks duplicados.
- MP3 de demonstração válido, frames truncados, falso ID3 e tamanho excessivo.
- Cache por proprietário, estado, TTL e evicção limitada.
- Consentimento antes de chamada externa, transcrição limitada e sem chat implícito.
- Quotas independentes, timeout, interrupção e saturação sem fila.
- SDK Spring AI real contra HTTP **in-process**, incluindo multipart STT, MP3 TTS,
  resposta externa excessiva e erros sanitizados; nenhuma solicitação à nuvem.
- PostgreSQL real: isolamento, autenticação, ausência de escrita na transcrição,
  fonte expirada, histórico sem reconstrução e falha de TTS após confirmação.
- Servidor HTTP real: JWT, parser multipart, limites de arquivo/requisição e
  configurações que mantêm partes aceitas em memória, sem spool em disco.

Além da cobertura backend, testes frontend cobrem contratos de transcrição/capacidades,
WAV exato, dados inválidos, consentimentos separados, edição inclusive para texto vazio,
cancelamento de HTTP, timeout de captura, permissão recusada/tardia, cleanup de tracks,
URLs e troca de estado do comando.

Validação final, sem falhas ou skips:

| Verificação | Resultado |
|---|---|
| Backend: unitários, MVC e codecs SDK com HTTP local | 76 testes passaram |
| Integração PostgreSQL e servidor HTTP real | 55 testes passaram |
| Angular: componentes, contratos, HTTP e lifecycle de mídia | 81 testes passaram |
| **Total automatizado** | **212 testes passaram** |
| Build limpo backend e build de produção frontend | Passaram |
| `npm ci` e `npm audit --audit-level=high` | Instalação pelo lockfile; 0 vulnerabilidades reportadas |
| OpenAPI | Válido, com avisos conhecidos de licença ausente e localhost |
| Compose e actionlint | Passaram |

São 59 testes a mais que os 153 da etapa 4. A inspeção Chrome abaixo é adicional,
não é contada artificialmente como teste de suíte/CI. `npm ci` exibiu avisos de
scripts nativos ainda não cobertos por allowScripts (`@parcel/watcher`, `esbuild`,
`lmdb`, `msgpackr-extract`); não houve aprovação automática nem alteração dessa
política. O build e os testes funcionaram com a configuração existente.

## Inspeção no navegador

Chrome headless, API MOCK e PostgreSQL real, em projeto Compose exclusivo removido
ao final. Sem navegação a hosts externos ou chamadas pagas:

- Captura por microfone sintético, parada manual e validação do multipart recebido
  como RIFF/WAVE PCM16 mono 16000 Hz.
- Edição da transcrição fixa de R$ 45 para R$ 12 antes de enviar chat: nenhum comando
  ou lançamento antes dos cliques explícitos.
- Proposta preserva saldo R$ 100; confirmação manual grava uma despesa e deixa
  R$ 88. Replay mantém o mesmo ID; extrato tem somente receita inicial e despesa.
- MP3 decodificado e efetivamente reproduzido antes/depois da confirmação;
  inicia pausado, com controles, e a URL antiga é revogada ao confirmar.
- Erro TTS 503 interceptado após confirmação não repete confirmação nem altera saldo.
- Upload WAV seguido de consulta por voz (transcrição editada para pergunta de saldo)
  retorna R$ 88 sem escrita. WAV falso é rejeitado sem chamada ao backend.
- Tracks encerradas e URLs liberadas ao navegar ou fazer logout durante gravação.
- Consentimentos visuais OPENAI exercitados com **fixtures HTTP interceptadas no
  navegador**: nenhum request de mídia antes da autorização; autorizações separadas
  e limpas após tentativa. Não são evidência de operação junto à OpenAI.
- Layouts 1440/390/320 px e texto a 200%, sem overflow horizontal; nenhum pageerror.
- Logs inspecionados sem chaves, tokens, e-mail, senha ou comando usado no teste.

Artefatos locais ignorados pelo Git: `.playwright-cli/phase5-result.json`,
`phase5-desktop.png`, `phase5-mobile-200.png` e harness `phase5-smoke.mjs`.

## Limitações e próximos passos

ASR/TTS real depende de modelos/voz compatíveis, chave e consentimento; teste pago
continua opcional e exige autorização própria. Microfone físico, Safari/Firefox,
leitores de tela e dispositivos móveis reais não foram certificados nesta entrega.
Não há transferências, orçamento, integração bancária ou deploy público.
Cache/quotas permanecem locais ao processo, como documentado acima.
