# Lumora AI — Frontend

Aplicação Angular da etapa 5 (`0.5.0`). Consulte o [README principal](../README.md)
para configuração do PostgreSQL, backend, proxy, testes e limitações.

## Execução

Nesta pasta, com Node 24.15+ da linha 24 e npm 11:

```powershell
npm ci
npm start
```

Abra `http://localhost:4200`. A interface não presume que a API esteja disponível;
use **Verificar conexão** para consultar a readiness real do backend.

## Validação

```powershell
npm test -- --watch=false
npm run build
npm audit --audit-level=high
```

E2E versionado contra containers isolados (Node 24 e Docker disponíveis):

```powershell
npm ci
npx --no-install playwright install chromium
npm run test:e2e
```

No Linux/CI use `playwright install --with-deps chromium`. Playwright 1.65.2 é uma
devDependency, não entra no bundle do aplicativo. O runner sobe produção em Docker,
força MOCK e remove somente o projeto criado por ele; não utiliza seu banco local.
Relatórios HTML e screenshots de falha ficam em `playwright-report/` e `test-results/`,
ignorados pelo Git. Traces/vídeo estão desativados para não capturar JWTs de rede.
Veja [Docs/etapa-7.md](../Docs/etapa-7.md), incluindo o gate de imagens atualmente FAIL.

O build fica em `dist/lumora-web/browser/`. O proxy em `proxy.conf.json`
é exclusivo do servidor de desenvolvimento. O Dockerfile multi-stage serve o build
com Nginx não-root; `nginx/` configura rotas SPA, API, health e streaming de upload.
Na raiz, `docker compose -f compose.app.yaml up --build -d --wait` inicia o stack,
com os secrets exigidos conforme [Docs/etapa-6.md](../Docs/etapa-6.md).
O build servido foi validado em Chrome com microfone sintético e playback MP3,
sem depender do servidor Angular de desenvolvimento.

## Organização

- `src/app/core/api`: integração HTTP e validação das respostas.
- `src/app/core/auth`: sessão somente em memória, interceptor, guard e contratos validados.
- `src/app/features/home`: página inicial e estados da conexão.
- `src/app/features/auth`: cadastro e login com formulários reativos.
- `src/app/features/account`: consulta autenticada do próprio perfil.
- `src/app/features/wallets` e `features/categories`: catálogos financeiros privados.
- `src/app/features/transactions`: lançamentos manuais e extrato com filtros.
- `src/app/core/finance`: contratos validados e valores monetários mantidos como strings.
- `src/app/shared/resource-picker` e `page-controls`: seletores e navegação paginada reutilizáveis.
- `src/app/features/assistant` e `core/assistant`: chat, cartões, confirmação e histórico com respostas validadas.
- `core/assistant/voice-recorder.ts` e `audio-models.ts`: captura local limitada, normalização PCM WAV e contratos de áudio.
- `features/assistant/voice-input.ts` e `speech-player.ts`: revisão antes do chat, consentimentos e playback MP3 autenticado sem autoplay.
- `src/app/shared`: reservado para apresentação reutilizável, sem abstrações prematuras.
- `src/app/app.routes.ts`: carregamento da página inicial sob demanda.
- `src/styles.scss`: tema Material e estilos globais acessíveis.

O backend exige `DB_PASSWORD` e `JWT_SECRET_BASE64`, conforme o README principal.
A sessão dura até 15 minutos e não sobrevive ao reload; o logout é local, sem revogação do JWT.
O controle financeiro usa somente registros inseridos pelo usuário, sem saldos de demonstração inventados.
O header `Idempotency-Key` é reutilizado ao reenviar o mesmo lançamento após erro, mas não sobrevive
à destruição da tela. Após timeout, confira o extrato antes de editar dados ou sair.
Em `/assistant`, MOCK é identificado como simulação de exemplos, mas confirmações persistem no banco local.
OPENAI é opt-in no servidor e exige consentimento antes de enviar a mensagem ao provedor externo.
O frontend nunca recebe a chave OpenAI, não confirma por texto e não envia o histórico local como memória ao modelo.
Não há integração bancária. Validação paga com a API real não foi executada.

## Fluxo de voz

1. Em `/assistant`, grave de 1 a 60 segundos e pare, ou envie WAV PCM16 mono a 16000 Hz, até 2.000.000 bytes.
2. A gravação é convertida localmente para WAV. O microfone é liberado ao parar; nada é enviado antes de **Transcrever áudio**.
3. Em OPENAI, autorize separadamente o envio desse áudio. Chat e síntese de voz também exigem seus próprios consentimentos.
4. Revise/edite **Transcrição editável**, clique em **Usar transcrição na mensagem** e só então em **Enviar comando**.
5. Propostas continuam dependendo de **Confirmar lançamento**. Transcrever/copiar texto ou gerar áudio não confirma nada.
6. No cartão, **Gerar áudio da resposta** baixa um Blob autenticado e oferece controles nativos. Nunca inicia playback automaticamente.

MOCK mostra uma transcrição fixa e um MP3 fixo de demonstração em inglês, **não** reconhecimento real nem leitura dinâmica dos valores.
OPENAI lê a mensagem controlada do backend, não o cartão financeiro completo.
Falha de mídia mantém o texto e não desfaz ou repete uma confirmação anterior.
Quando a fonte expira/é removida, o texto permanece utilizável; não há retry automático.

`MediaRecorder`, `getUserMedia`, `AudioContext` e `OfflineAudioContext` dependem do navegador;
microfone exige contexto seguro (HTTPS ou localhost) e permissão do usuário. Sem suporte/permissão,
use upload WAV ou texto. O gravador encerra automaticamente após aproximadamente 60 segundos;
a normalização limita a saída a 60 segundos (tolera até 1 segundo de atraso do evento de parada).
Cancelamento, navegação e logout cancelam requests e liberam tracks, timers, contextos de áudio
e object URLs. Áudio não é gravado em localStorage, sessionStorage ou IndexedDB.

Testes unitários usam fixtures de mídia e doubles nas APIs do navegador. Inspeção adicional em Chrome
com dispositivo de microfone sintético e PostgreSQL real está registrada em [Docs/etapa-5.md](../Docs/etapa-5.md).
